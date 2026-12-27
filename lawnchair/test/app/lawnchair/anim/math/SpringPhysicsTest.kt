package app.lawnchair.anim.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpringPhysicsTest {

    @Test
    fun evaluateNormalized_underdampedOvershootsAndSettlesAtOne() {
        val stiffness = 380f
        val damping = 0.55f
        val settleMs = SpringPhysics.calculateSettleDurationMs(stiffness, damping)
        val settleSec = settleMs / 1000f

        assertEquals(0f, SpringPhysics.evaluateNormalized(0f, stiffness, damping), 1e-5f)

        var maxPeak = 0f
        for (i in 1..100) {
            val t = settleSec * (i / 100f)
            val v = SpringPhysics.evaluateNormalized(t, stiffness, damping)
            if (v > maxPeak) maxPeak = v
        }
        assertTrue("Expected underdamped overshoot > 1.04f, was $maxPeak", maxPeak > 1.04f)
        assertEquals(1f, SpringPhysics.evaluateNormalized(settleSec, stiffness, damping), 0.01f)
    }

    @Test
    fun evaluateNormalized_criticallyDampedNeverOvershoots() {
        val stiffness = 420f
        val damping = 1.0f
        val settleMs = SpringPhysics.calculateSettleDurationMs(stiffness, damping)
        val settleSec = settleMs / 1000f

        var prev = -1f
        for (i in 0..100) {
            val t = settleSec * (i / 100f)
            val v = SpringPhysics.evaluateNormalized(t, stiffness, damping)
            assertTrue("Critically damped curve must remain <= 1.001f (got $v)", v <= 1.001f)
            assertTrue("Critically damped curve must be monotonic (prev=$prev, cur=$v)", v >= prev - 1e-4f)
            prev = v
        }
        assertEquals(1f, SpringPhysics.evaluateNormalized(settleSec, stiffness, damping), 0.01f)
    }

    @Test
    fun evaluateNormalized_overdampedSettlesSlowerThanCriticalWithoutOvershoot() {
        val stiffness = 420f
        val criticalSettle = SpringPhysics.calculateSettleDurationMs(stiffness, 1.0f)
        val overdampedSettle = SpringPhysics.calculateSettleDurationMs(stiffness, 1.25f)

        assertTrue(
            "Overdamped settle ($overdampedSettle ms) should exceed critical settle ($criticalSettle ms)",
            overdampedSettle >= criticalSettle,
        )

        val settleSec = overdampedSettle / 1000f
        for (i in 0..100) {
            val v = SpringPhysics.evaluateNormalized(settleSec * (i / 100f), stiffness, 1.25f)
            assertTrue("Overdamped curve must stay <= 1.001f (got $v)", v <= 1.001f)
            assertTrue("Overdamped curve must stay >= 0f (got $v)", v >= -1e-4f)
        }
    }

    @Test
    fun sampleCurve_higherStiffnessSettlesFaster() {
        val outT = FloatArray(64)
        val outY = FloatArray(64)
        val slowMs = SpringPhysics.sampleCurve(220f, 0.85f, 64, outT, outY)
        val fastMs = SpringPhysics.sampleCurve(900f, 0.85f, 64, outT, outY)

        assertTrue("Expected higher stiffness to settle faster ($fastMs < $slowMs)", fastMs < slowMs)
        assertEquals(0f, outT.first(), 1e-5f)
        assertEquals(1f, outT.last(), 1e-5f)
        assertEquals(0f, outY.first(), 1e-5f)
        assertEquals(1f, outY.last(), 1e-5f)
    }
}
