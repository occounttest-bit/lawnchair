package app.lawnchair.anim

import com.android.launcher3.icons.TactilePressConfig

enum class PhysicsMode(val id: Int) {
    SPRING(0),
    CUBIC_BEZIER(1),
    ;

    companion object {
        fun fromId(id: Int): PhysicsMode = entries.firstOrNull { it.id == id } ?: SPRING
    }
}

enum class AnimationPreset(val key: String) {
    PIXEL_EXPRESSIVE("pixel_expressive"),
    PIXEL_CLASSIC("pixel_classic"),
    ULTRA_SNAPPY("ultra_snappy_2gb"),
    BUTTERY_SMOOTH("buttery_smooth"),
    INSTANT_MINIMAL("instant_minimal"),
    CUSTOM("custom"),
    ;

    fun toSnapshot(): PixelAnimationSnapshot = when (this) {
        PIXEL_EXPRESSIVE, CUSTOM -> PixelAnimationSnapshot(
            presetKey = PIXEL_EXPRESSIVE.key,
            showAppLogoOnOpen = true,
            iconPressBounceEnabled = true,
            workspaceZoomDimEnabled = true,
            folderSpringMorphEnabled = true,
            allAppsSpringSettleEnabled = true,
            closingGhostCardEnabled = true,
            openPhysicsMode = PhysicsMode.SPRING.id,
            openSpatialStiffness = 420f,
            openSpatialDamping = 0.78f,
            openEffectsSpeed = 1.15f,
            openScaleFactor = 1.00f,
            openWorkspaceZoom = 0.065f,
            openWorkspaceDim = 0.24f,
            openBezierDurationMs = 360,
            openBezierX1 = 0.05f,
            openBezierY1 = 0.70f,
            openBezierX2 = 0.10f,
            openBezierY2 = 1.00f,
            closePhysicsMode = PhysicsMode.SPRING.id,
            closeSpatialStiffness = 380f,
            closeSpatialDamping = 0.82f,
            closeEffectsSpeed = 1.20f,
            closeScaleFactor = 0.94f,
            closeWorkspaceZoom = 0.050f,
            closeWorkspaceDim = 0.20f,
            closeBezierDurationMs = 300,
            closeBezierX1 = 0.05f,
            closeBezierY1 = 0.70f,
            closeBezierX2 = 0.10f,
            closeBezierY2 = 1.00f,
        )

        PIXEL_CLASSIC -> PixelAnimationSnapshot(
            presetKey = key,
            showAppLogoOnOpen = true,
            iconPressBounceEnabled = true,
            workspaceZoomDimEnabled = true,
            folderSpringMorphEnabled = true,
            allAppsSpringSettleEnabled = true,
            closingGhostCardEnabled = true,
            openPhysicsMode = PhysicsMode.CUBIC_BEZIER.id,
            openSpatialStiffness = 460f,
            openSpatialDamping = 0.88f,
            openEffectsSpeed = 1.10f,
            openScaleFactor = 0.96f,
            openWorkspaceZoom = 0.050f,
            openWorkspaceDim = 0.18f,
            openBezierDurationMs = 380,
            openBezierX1 = 0.05f,
            openBezierY1 = 0.70f,
            openBezierX2 = 0.10f,
            openBezierY2 = 1.00f,
            closePhysicsMode = PhysicsMode.CUBIC_BEZIER.id,
            closeSpatialStiffness = 480f,
            closeSpatialDamping = 0.90f,
            closeEffectsSpeed = 1.20f,
            closeScaleFactor = 0.95f,
            closeWorkspaceZoom = 0.045f,
            closeWorkspaceDim = 0.16f,
            closeBezierDurationMs = 300,
            closeBezierX1 = 0.05f,
            closeBezierY1 = 0.70f,
            closeBezierX2 = 0.10f,
            closeBezierY2 = 1.00f,
        )

        ULTRA_SNAPPY -> PixelAnimationSnapshot(
            presetKey = key,
            showAppLogoOnOpen = true,
            iconPressBounceEnabled = true,
            workspaceZoomDimEnabled = true,
            folderSpringMorphEnabled = true,
            allAppsSpringSettleEnabled = true,
            closingGhostCardEnabled = false,
            openPhysicsMode = PhysicsMode.SPRING.id,
            openSpatialStiffness = 820f,
            openSpatialDamping = 0.96f,
            openEffectsSpeed = 1.80f,
            openScaleFactor = 0.96f,
            openWorkspaceZoom = 0.035f,
            openWorkspaceDim = 0.12f,
            openBezierDurationMs = 200,
            openBezierX1 = 0.10f,
            openBezierY1 = 0.85f,
            openBezierX2 = 0.20f,
            openBezierY2 = 1.00f,
            closePhysicsMode = PhysicsMode.SPRING.id,
            closeSpatialStiffness = 880f,
            closeSpatialDamping = 1.00f,
            closeEffectsSpeed = 2.00f,
            closeScaleFactor = 0.95f,
            closeWorkspaceZoom = 0.025f,
            closeWorkspaceDim = 0.10f,
            closeBezierDurationMs = 170,
            closeBezierX1 = 0.10f,
            closeBezierY1 = 0.85f,
            closeBezierX2 = 0.20f,
            closeBezierY2 = 1.00f,
        )

        BUTTERY_SMOOTH -> PixelAnimationSnapshot(
            presetKey = key,
            showAppLogoOnOpen = true,
            iconPressBounceEnabled = true,
            workspaceZoomDimEnabled = true,
            folderSpringMorphEnabled = true,
            allAppsSpringSettleEnabled = true,
            closingGhostCardEnabled = true,
            openPhysicsMode = PhysicsMode.SPRING.id,
            openSpatialStiffness = 260f,
            openSpatialDamping = 0.74f,
            openEffectsSpeed = 0.90f,
            openScaleFactor = 1.05f,
            openWorkspaceZoom = 0.080f,
            openWorkspaceDim = 0.28f,
            openBezierDurationMs = 460,
            openBezierX1 = 0.04f,
            openBezierY1 = 0.82f,
            openBezierX2 = 0.16f,
            openBezierY2 = 1.04f,
            closePhysicsMode = PhysicsMode.SPRING.id,
            closeSpatialStiffness = 240f,
            closeSpatialDamping = 0.78f,
            closeEffectsSpeed = 0.95f,
            closeScaleFactor = 0.92f,
            closeWorkspaceZoom = 0.065f,
            closeWorkspaceDim = 0.24f,
            closeBezierDurationMs = 390,
            closeBezierX1 = 0.04f,
            closeBezierY1 = 0.80f,
            closeBezierX2 = 0.18f,
            closeBezierY2 = 1.02f,
        )

        INSTANT_MINIMAL -> PixelAnimationSnapshot(
            presetKey = key,
            showAppLogoOnOpen = false,
            iconPressBounceEnabled = false,
            workspaceZoomDimEnabled = false,
            folderSpringMorphEnabled = false,
            allAppsSpringSettleEnabled = false,
            closingGhostCardEnabled = false,
            openPhysicsMode = PhysicsMode.CUBIC_BEZIER.id,
            openSpatialStiffness = 1200f,
            openSpatialDamping = 1.00f,
            openEffectsSpeed = 2.50f,
            openScaleFactor = 0.98f,
            openWorkspaceZoom = 0.00f,
            openWorkspaceDim = 0.00f,
            openBezierDurationMs = 120,
            openBezierX1 = 0.00f,
            openBezierY1 = 0.00f,
            openBezierX2 = 0.20f,
            openBezierY2 = 1.00f,
            closePhysicsMode = PhysicsMode.CUBIC_BEZIER.id,
            closeSpatialStiffness = 1200f,
            closeSpatialDamping = 1.00f,
            closeEffectsSpeed = 2.50f,
            closeScaleFactor = 0.98f,
            closeWorkspaceZoom = 0.00f,
            closeWorkspaceDim = 0.00f,
            closeBezierDurationMs = 120,
            closeBezierX1 = 0.00f,
            closeBezierY1 = 0.00f,
            closeBezierX2 = 0.20f,
            closeBezierY2 = 1.00f,
        )
    }

    companion object {
        fun fromKey(key: String): AnimationPreset = entries.firstOrNull { it.key == key } ?: CUSTOM
    }
}

/**
 * Immutable primitive-only snapshot read lock-free during icon tap, scroll, and animation frames.
 * Never performs disk, DataStore, or SharedPreferences lookups on the hot path.
 */
data class PixelAnimationSnapshot(
    val presetKey: String,
    val showAppLogoOnOpen: Boolean,
    val iconPressBounceEnabled: Boolean,
    val workspaceZoomDimEnabled: Boolean,
    val folderSpringMorphEnabled: Boolean,
    val allAppsSpringSettleEnabled: Boolean,
    val closingGhostCardEnabled: Boolean,
    val openPhysicsMode: Int,
    val openSpatialStiffness: Float,
    val openSpatialDamping: Float,
    val openEffectsSpeed: Float,
    val openScaleFactor: Float,
    val openWorkspaceZoom: Float,
    val openWorkspaceDim: Float,
    val openBezierDurationMs: Int,
    val openBezierX1: Float,
    val openBezierY1: Float,
    val openBezierX2: Float,
    val openBezierY2: Float,
    val closePhysicsMode: Int,
    val closeSpatialStiffness: Float,
    val closeSpatialDamping: Float,
    val closeEffectsSpeed: Float,
    val closeScaleFactor: Float,
    val closeWorkspaceZoom: Float,
    val closeWorkspaceDim: Float,
    val closeBezierDurationMs: Int,
    val closeBezierX1: Float,
    val closeBezierY1: Float,
    val closeBezierX2: Float,
    val closeBezierY2: Float,
) {
    val isOpenSpringMode: Boolean get() = openPhysicsMode == PhysicsMode.SPRING.id
    val isCloseSpringMode: Boolean get() = closePhysicsMode == PhysicsMode.SPRING.id
}

/**
 * Thread-safe singleton snapshot holder synchronized whenever preferences change.
 */
object PixelAnimationConfigHolder {

    @Volatile
    @JvmField
    var current: PixelAnimationSnapshot = AnimationPreset.PIXEL_EXPRESSIVE.toSnapshot()

    init {
        syncDrawableConfig(current)
    }

    fun updateSnapshot(snapshot: PixelAnimationSnapshot) {
        current = snapshot
        syncDrawableConfig(snapshot)
    }

    private fun syncDrawableConfig(snapshot: PixelAnimationSnapshot) {
        TactilePressConfig.enabled = snapshot.iconPressBounceEnabled
        TactilePressConfig.pressScale = 0.91f
        TactilePressConfig.releaseStiffness = snapshot.openSpatialStiffness.coerceIn(220f, 950f)
        TactilePressConfig.releaseDamping = (snapshot.openSpatialDamping * 0.85f).coerceIn(0.45f, 1.0f)
    }
}
