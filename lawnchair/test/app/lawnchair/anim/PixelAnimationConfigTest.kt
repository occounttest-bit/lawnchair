package app.lawnchair.anim

import com.android.launcher3.icons.TactilePressConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelAnimationConfigTest {

    @Test
    fun defaultPreset_enablesShowLogoAndAllMicroAnimations() {
        val defaultSnap = AnimationPreset.PIXEL_EXPRESSIVE.toSnapshot()
        assertEquals(AnimationPreset.PIXEL_EXPRESSIVE.key, defaultSnap.presetKey)
        assertTrue(defaultSnap.showAppLogoOnOpen)
        assertTrue(defaultSnap.iconPressBounceEnabled)
        assertTrue(defaultSnap.workspaceZoomDimEnabled)
        assertTrue(defaultSnap.folderSpringMorphEnabled)
        assertTrue(defaultSnap.allAppsSpringSettleEnabled)
        assertTrue(defaultSnap.closingGhostCardEnabled)
        assertTrue(defaultSnap.isOpenSpringMode)
        assertTrue(defaultSnap.isCloseSpringMode)
    }

    @Test
    fun presets_areDistinctAndMatchExpectedConstraints() {
        val expressive = AnimationPreset.PIXEL_EXPRESSIVE.toSnapshot()
        val classic = AnimationPreset.PIXEL_CLASSIC.toSnapshot()
        val snappy = AnimationPreset.ULTRA_SNAPPY.toSnapshot()
        val buttery = AnimationPreset.BUTTERY_SMOOTH.toSnapshot()
        val minimal = AnimationPreset.INSTANT_MINIMAL.toSnapshot()

        assertFalse(classic.isOpenSpringMode)
        assertFalse(snappy.closingGhostCardEnabled)
        assertTrue(snappy.openSpatialStiffness > expressive.openSpatialStiffness)
        assertTrue(buttery.openSpatialStiffness < expressive.openSpatialStiffness)
        assertFalse(minimal.showAppLogoOnOpen)
        assertFalse(minimal.iconPressBounceEnabled)
        assertEquals(0f, minimal.openWorkspaceDim, 1e-5f)
        assertNotEquals(expressive, snappy)
    }

    @Test
    fun configHolder_updatesVolatileSnapshotAndTactilePressConfig() {
        val original = PixelAnimationConfigHolder.current
        try {
            val minimal = AnimationPreset.INSTANT_MINIMAL.toSnapshot()
            PixelAnimationConfigHolder.updateSnapshot(minimal)
            assertEquals(minimal, PixelAnimationConfigHolder.current)
            assertFalse(TactilePressConfig.enabled)

            val expressive = AnimationPreset.PIXEL_EXPRESSIVE.toSnapshot()
            PixelAnimationConfigHolder.updateSnapshot(expressive)
            assertEquals(expressive, PixelAnimationConfigHolder.current)
            assertTrue(TactilePressConfig.enabled)
            assertTrue(TactilePressConfig.releaseStiffness in 220f..950f)
        } finally {
            PixelAnimationConfigHolder.updateSnapshot(original)
        }
    }
}
