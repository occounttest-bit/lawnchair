package app.lawnchair.anim.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CubicBezierEvaluatorTest {

    @Test
    fun solveY_clampsEndpointsCorrectly() {
        assertEquals(0f, CubicBezierEvaluator.solveY(-0.2f, 0.05f, 0.7f, 0.1f, 1f), 1e-5f)
        assertEquals(0f, CubicBezierEvaluator.solveY(0f, 0.05f, 0.7f, 0.1f, 1f), 1e-5f)
        assertEquals(1f, CubicBezierEvaluator.solveY(1f, 0.05f, 0.7f, 0.1f, 1f), 1e-5f)
        assertEquals(1f, CubicBezierEvaluator.solveY(1.5f, 0.05f, 0.7f, 0.1f, 1f), 1e-5f)
    }

    @Test
    fun solveY_linearControlPointsMatchesIdentity() {
        for (i in 0..20) {
            val t = i / 20f
            assertEquals(t, CubicBezierEvaluator.solveY(t, 0f, 0f, 1f, 1f), 1e-4f)
        }
    }

    @Test
    fun solveY_emphasizedDecelerateIsStrictlyMonotonic() {
        var prev = -1f
        for (i in 0..40) {
            val t = i / 40f
            val y = CubicBezierEvaluator.solveY(t, 0.05f, 0.70f, 0.10f, 1.00f)
            assertTrue("Expected monotonic curve at t=$t (prev=$prev, y=$y)", y >= prev)
            prev = y
        }
    }

    @Test
    fun solveY_supportsOvershootAndAnticipationControlPoints() {
        val outT = FloatArray(50)
        val outY = FloatArray(50)

        CubicBezierEvaluator.sampleCurve(0.2f, 0.0f, 0.2f, 1.40f, 50, outT, outY)
        assertTrue("Expected y > 1.0 with overshoot y2=1.40", outY.max() > 1.02f)

        CubicBezierEvaluator.sampleCurve(0.4f, -0.35f, 0.2f, 1.00f, 50, outT, outY)
        assertTrue("Expected y < 0.0 with negative y1=-0.35", outY.min() < -0.02f)
    }
}
