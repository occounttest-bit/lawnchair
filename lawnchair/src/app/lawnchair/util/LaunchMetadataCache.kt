package app.lawnchair.util

import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.os.Process
import android.os.UserHandle
import com.android.launcher3.LauncherSettings
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import java.util.LinkedHashMap

/**
 * Pure-Kotlin bounded access-order LRU map with zero Android runtime dependencies so capacity
 * eviction and invalidation can be verified deterministically in JVM unit tests.
 */
class BoundedLruMap<K, V>(private val maxEntries: Int) {

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private val map = object : LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxEntries
    }

    @Synchronized
    fun get(key: K): V? = map[key]

    @Synchronized
    fun put(key: K, value: V): V? = map.put(key, value)

    @Synchronized
    fun remove(key: K): V? = map.remove(key)

    @Synchronized
    fun removeIf(predicate: (K, V) -> Boolean) {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (predicate(entry.key, entry.value)) {
                it.remove()
            }
        }
    }

    @Synchronized
    fun trimToSize(targetMaxSize: Int) {
        val limit = targetMaxSize.coerceAtLeast(0)
        val it = map.entries.iterator()
        while (map.size > limit && it.hasNext()) {
            it.next()
            it.remove()
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size
}

/**
 * Strictly bounded in-memory LRU cache holding pre-normalized app & shortcut launch metadata
 * (component, target package, shortcut id, base launch flags) so repeat icon taps avoid
 * repeated IPC/metadata resolution prior to `startActivity()`.
 *
 * Automatically invalidated by [com.android.launcher3.model.ModelLauncherCallbacks] on package
 * changes and trimmed aggressively under `TRIM_MEMORY_UI_HIDDEN` / `RUNNING_LOW`.
 */
object LaunchMetadataCache {

    const val MAX_CACHED_LAUNCHES = 48
    private const val UI_HIDDEN_TRIM_TARGET = 24

    data class Key(
        val component: ComponentName,
        val userHash: Int,
    )

    data class Entry(
        val component: ComponentName,
        val packageName: String,
        val isDeepShortcut: Boolean,
        val deepShortcutId: String?,
        val resolvedFlags: Int,
        val cachedAtMs: Long,
    )

    private val lru = BoundedLruMap<Key, Entry>(MAX_CACHED_LAUNCHES)

    @JvmStatic
    fun getCached(item: ItemInfo?): Entry? {
        val cn = item?.targetComponent ?: return null
        val userHash = (item.user ?: Process.myUserHandle()).hashCode()
        return lru.get(Key(cn, userHash))
    }

    @JvmStatic
    fun recordLaunch(item: ItemInfo?, resolvedFlags: Int) {
        val cn = item?.targetComponent ?: return
        val pkg = cn.packageName ?: return
        val userHash = (item.user ?: Process.myUserHandle()).hashCode()
        val isShortcut = item is WorkspaceItemInfo &&
            item.itemType == LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT &&
            !item.isPromise
        val shortcutId = if (isShortcut) item.deepShortcutId else null
        lru.put(
            Key(cn, userHash),
            Entry(
                component = cn,
                packageName = pkg,
                isDeepShortcut = isShortcut,
                deepShortcutId = shortcutId,
                resolvedFlags = resolvedFlags,
                cachedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    @JvmStatic
    fun invalidatePackage(packageName: String?, user: UserHandle?) {
        if (packageName.isNullOrEmpty()) return
        val userHash = user?.hashCode()
        lru.removeIf { key, entry ->
            entry.packageName == packageName && (userHash == null || key.userHash == userHash)
        }
    }

    @JvmStatic
    fun invalidatePackages(packageNames: Array<out String>?, user: UserHandle?) {
        if (packageNames == null) return
        for (pkg in packageNames) {
            invalidatePackage(pkg, user)
        }
    }

    @JvmStatic
    fun trimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> {
                lru.clear()
            }

            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                lru.trimToSize(UI_HIDDEN_TRIM_TARGET)
            }
        }
    }

    @JvmStatic
    fun clear() {
        lru.clear()
    }
}
