package app.lawnchair.anim.math

import android.view.animation.Interpolator
import kotlin.math.abs
import kotlin.math.min

/**
 * Pure-Kotlin allocation-free cubic Bézier easing solver for control points `(0,0)`, `(x1,y1)`,
 * `(x2,y2)`, `(1,1)`. Supports overshoot control points (`y < 0` or `y > 1`).
 */
object CubicBezierEvaluator {

    private const val NEWTON_ITERATIONS = 8
    private const val BISECTION_ITERATIONS = 12
    private const val EPSILON = 1e-6f

    /**
     * Evaluates parametric `B_x(u)` for curve parameter `u in 0..1`.
     */
    fun sampleX(u: Float, x1: Float, x2: Float): Float {
        val cx = 3f * x1
        val bx = 3f * (x2 - x1) - cx
        val ax = 1f - cx - bx
        return ((ax * u + bx) * u + cx) * u
    }

    /**
     * Evaluates parametric `B_y(u)` for curve parameter `u in 0..1`.
     */
    fun sampleY(u: Float, y1: Float, y2: Float): Float {
        val cy = 3f * y1
        val by = 3f * (y2 - y1) - cy
        val ay = 1f - cy - by
        return ((ay * u + by) * u + cy) * u
    }

    /**
     * Evaluates derivative `dB_x(u) / du`.
     */
    private fun sampleDerivativeX(u: Float, x1: Float, x2: Float): Float {
        val cx = 3f * x1
        val bx = 3f * (x2 - x1) - cx
        val ax = 1f - cx - bx
        return (3f * ax * u + 2f * bx) * u + cx
    }

    /**
     * Solves for `B_y(u)` where `B_x(u) = t`, for normalized time `t in 0..1`.
     * Uses Newton-Raphson with bounded bisection fallback to guarantee convergence.
     */
    fun solveY(
        t: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
    ): Float {
        if (t <= 0f) return 0f
        if (t >= 1f) return 1f

        val cx1 = x1.coerceIn(0f, 1f)
        val cx2 = x2.coerceIn(0f, 1f)

        var lo = 0f
        var hi = 1f
        var u = t

        for (i in 0 until NEWTON_ITERATIONS) {
            val x = sampleX(u, cx1, cx2)
            val err = x - t
            if (abs(err) < EPSILON) {
                return sampleY(u, y1, y2)
            }
            if (x < t) {
                lo = u
            } else {
                hi = u
            }
            val dx = sampleDerivativeX(u, cx1, cx2)
            if (abs(dx) < 1e-5f) {
                break
            }
            val nextU = u - err / dx
            u = if (nextU in lo..hi) nextU else 0.5f * (lo + hi)
        }

        for (i in 0 until BISECTION_ITERATIONS) {
            val x = sampleX(u, cx1, cx2)
            if (abs(x - t) < EPSILON) {
                return sampleY(u, y1, y2)
            }
            if (x < t) {
                lo = u
            } else {
                hi = u
            }
            u = 0.5f * (lo + hi)
        }

        return sampleY(u, y1, y2)
    }

    /**
     * Fills caller-allocated arrays with `(t, B_y(t))` pairs across `0f..1f`.
     */
    fun sampleCurve(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        sampleCount: Int,
        outT: FloatArray,
        outY: FloatArray,
    ) {
        val count = min(sampleCount, min(outT.size, outY.size)).coerceAtLeast(2)
        val denom = (count - 1).toFloat()
        for (i in 0 until count) {
            val t = i / denom
            outT[i] = t
            outY[i] = solveY(t, x1, y1, x2, y2)
        }
    }
}

/**
 * Reusable allocation-free Android View [Interpolator] backed by [CubicBezierEvaluator].
 */
class MutableCubicBezierInterpolator(
    @Volatile var x1: Float = 0.05f,
    @Volatile var y1: Float = 0.70f,
    @Volatile var x2: Float = 0.10f,
    @Volatile var y2: Float = 1.00f,
) : Interpolator {

    fun update(x1: Float, y1: Float, x2: Float, y2: Float) {
        this.x1 = x1
        this.y1 = y1
        this.x2 = x2
        this.y2 = y2
    }

    override fun getInterpolation(input: Float): Float = CubicBezierEvaluator.solveY(input, x1, y1, x2, y2)
}
