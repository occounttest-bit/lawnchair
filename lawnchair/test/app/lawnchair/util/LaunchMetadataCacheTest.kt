package app.lawnchair.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LaunchMetadataCacheTest {

    @Test
    fun boundedLruMap_evictsLeastRecentlyUsedWhenOverCapacity() {
        val lru = BoundedLruMap<String, Int>(maxEntries = 3)
        lru.put("pkg.a", 1)
        lru.put("pkg.b", 2)
        lru.put("pkg.c", 3)

        // Touch pkg.a so pkg.b becomes least recently used.
        assertEquals(1, lru.get("pkg.a"))

        lru.put("pkg.d", 4)
        assertEquals(3, lru.size())
        assertNull("Expected pkg.b to be evicted", lru.get("pkg.b"))
        assertEquals(1, lru.get("pkg.a"))
        assertEquals(3, lru.get("pkg.c"))
        assertEquals(4, lru.get("pkg.d"))
    }

    @Test
    fun boundedLruMap_invalidatesTargetedPackagesAndTrimsCleanly() {
        val lru = BoundedLruMap<String, String>(maxEntries = 10)
        lru.put("com.foo/Main", "com.foo")
        lru.put("com.foo/Settings", "com.foo")
        lru.put("com.bar/Main", "com.bar")
        lru.put("com.baz/Main", "com.baz")

        lru.removeIf { _, pkg -> pkg == "com.foo" }
        assertEquals(2, lru.size())
        assertNull(lru.get("com.foo/Main"))
        assertNull(lru.get("com.foo/Settings"))

        lru.trimToSize(1)
        assertEquals(1, lru.size())
        assertNull(lru.get("com.bar/Main"))
        assertEquals("com.baz", lru.get("com.baz/Main"))
    }
}
