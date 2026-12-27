package app.lawnchair.anim.math

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin analytical damped harmonic oscillator solver supporting underdamped,
 * critically damped, and overdamped spring regimes without per-frame heap allocations.
 *
 * Used identically by the Android View animation layer, the Animation Lab Compose
 * `Canvas` curve renderer / preview, and JVM unit tests.
 */
object SpringPhysics {

    private const val CRITICAL_EPSILON = 1e-4f
    private const val MIN_STIFFNESS = 1f
    private const val MIN_DAMPING = 0.05f
    private const val MIN_SETTLE_MS = 50L
    private const val MAX_SETTLE_MS = 2500L

    /**
     * Evaluates normalized spring progress at [timeSec] starting at `0f` and settling at `1f`.
     *
     * Solves `m * x'' + c * x' + k * x = 0` for unit error `y(0) = -1` and [initialVelocity].
     */
    fun evaluateNormalized(
        timeSec: Float,
        stiffness: Float,
        dampingRatio: Float,
        initialVelocity: Float = 0f,
    ): Float {
        if (timeSec <= 0f) return 0f

        val k = stiffness.coerceAtLeast(MIN_STIFFNESS).toDouble()
        val zeta = dampingRatio.coerceAtLeast(MIN_DAMPING).toDouble()
        val omegaN = sqrt(k)
        val t = timeSec.toDouble()
        val v0 = initialVelocity.toDouble()
        val a = -1.0

        val displacementFromRest: Double = when {
            zeta < 1.0 - CRITICAL_EPSILON -> {
                val omegaD = omegaN * sqrt(1.0 - zeta * zeta)
                val b = (zeta * omegaN * a + v0) / omegaD
                val decay = exp(-zeta * omegaN * t)
                decay * (a * cos(omegaD * t) + b * sin(omegaD * t))
            }

            zeta <= 1.0 + CRITICAL_EPSILON -> {
                val b = v0 + omegaN * a
                val decay = exp(-omegaN * t)
                decay * (a + b * t)
            }

            else -> {
                val gamma = omegaN * sqrt(zeta * zeta - 1.0)
                val r1 = -zeta * omegaN + gamma
                val r2 = -zeta * omegaN - gamma
                val c2 = (v0 - r1 * a) / (r2 - r1)
                val c1 = a - c2
                c1 * exp(r1 * t) + c2 * exp(r2 * t)
            }
        }

        return (1.0 + displacementFromRest).toFloat()
    }

    /**
     * Evaluates the spring displacement velocity `dx/dt` (in normalized units per second) at [timeSec].
     */
    fun evaluateVelocity(
        timeSec: Float,
        stiffness: Float,
        dampingRatio: Float,
        initialVelocity: Float = 0f,
    ): Float {
        val k = stiffness.coerceAtLeast(MIN_STIFFNESS).toDouble()
        val zeta = dampingRatio.coerceAtLeast(MIN_DAMPING).toDouble()
        val omegaN = sqrt(k)
        val t = max(0f, timeSec).toDouble()
        val v0 = initialVelocity.toDouble()
        val a = -1.0

        val velocity: Double = when {
            zeta < 1.0 - CRITICAL_EPSILON -> {
                val omegaD = omegaN * sqrt(1.0 - zeta * zeta)
                val b = (zeta * omegaN * a + v0) / omegaD
                val decay = exp(-zeta * omegaN * t)
                val cosTerm = a * cos(omegaD * t) + b * sin(omegaD * t)
                val derivTerm = -a * omegaD * sin(omegaD * t) + b * omegaD * cos(omegaD * t)
                decay * (-zeta * omegaN * cosTerm + derivTerm)
            }

            zeta <= 1.0 + CRITICAL_EPSILON -> {
                val b = v0 + omegaN * a
                val decay = exp(-omegaN * t)
                decay * (b - omegaN * (a + b * t))
            }

            else -> {
                val gamma = omegaN * sqrt(zeta * zeta - 1.0)
                val r1 = -zeta * omegaN + gamma
                val r2 = -zeta * omegaN - gamma
                val c2 = (v0 - r1 * a) / (r2 - r1)
                val c1 = a - c2
                c1 * r1 * exp(r1 * t) + c2 * r2 * exp(r2 * t)
            }
        }

        return velocity.toFloat()
    }

    /**
     * Evaluates an interpolated value from [startValue] to [endValue] at [timeSec].
     */
    fun evaluateValue(
        timeSec: Float,
        startValue: Float,
        endValue: Float,
        stiffness: Float,
        dampingRatio: Float,
        initialVelocity: Float = 0f,
    ): Float {
        val progress = evaluateNormalized(timeSec, stiffness, dampingRatio, initialVelocity)
        return startValue + (endValue - startValue) * progress
    }

    /**
     * Computes settle time in milliseconds after which displacement stays within
     * [displacementThreshold] of equilibrium `1.0` and speed stays within [velocityThreshold].
     */
    fun calculateSettleDurationMs(
        stiffness: Float,
        dampingRatio: Float,
        initialVelocity: Float = 0f,
        displacementThreshold: Float = 0.002f,
        velocityThreshold: Float = 0.01f,
    ): Long {
        val k = stiffness.coerceAtLeast(MIN_STIFFNESS)
        val zeta = dampingRatio.coerceAtLeast(MIN_DAMPING)
        val stepSec = 0.004f
        val maxTimeSec = MAX_SETTLE_MS / 1000f
        var settledStartSec = -1f
        val requiredHoldSec = 0.024f

        var t = stepSec
        while (t <= maxTimeSec) {
            val dispErr = abs(evaluateNormalized(t, k, zeta, initialVelocity) - 1f)
            val velErr = abs(evaluateVelocity(t, k, zeta, initialVelocity))
            if (dispErr <= displacementThreshold && velErr <= velocityThreshold) {
                if (settledStartSec < 0f) {
                    settledStartSec = t
                }
                if (t - settledStartSec >= requiredHoldSec) {
                    val settledMs = (settledStartSec * 1000f).toLong()
                    return settledMs.coerceIn(MIN_SETTLE_MS, MAX_SETTLE_MS)
                }
            } else {
                settledStartSec = -1f
            }
            t += stepSec
        }
        return MAX_SETTLE_MS
    }

    /**
     * Evaluates normalized progress across a fixed [durationMs] fraction in `0f..1f`.
     */
    fun evaluateAtFraction(
        fraction: Float,
        durationMs: Long,
        stiffness: Float,
        dampingRatio: Float,
        initialVelocity: Float = 0f,
    ): Float {
        if (fraction <= 0f) return 0f
        if (fraction >= 1f) return 1f
        val timeSec = fraction * (max(1L, durationMs) / 1000f)
        return evaluateNormalized(timeSec, stiffness, dampingRatio, initialVelocity)
    }

    /**
     * Fills caller-allocated [outFractions] and [outValues] with `(t/T, x(t))` pairs
     * for 60fps zero-allocation `Canvas` plotting and returns the computed settle time in ms.
     */
    fun sampleCurve(
        stiffness: Float,
        dampingRatio: Float,
        sampleCount: Int,
        outFractions: FloatArray,
        outValues: FloatArray,
        initialVelocity: Float = 0f,
    ): Long {
        val count = min(sampleCount, min(outFractions.size, outValues.size)).coerceAtLeast(2)
        val settleMs = calculateSettleDurationMs(stiffness, dampingRatio, initialVelocity)
        val settleSec = settleMs / 1000f
        val denom = (count - 1).toFloat()
        for (i in 0 until count) {
            val fraction = i / denom
            outFractions[i] = fraction
            outValues[i] = if (i == count - 1) {
                1f
            } else {
                evaluateNormalized(fraction * settleSec, stiffness, dampingRatio, initialVelocity)
            }
        }
        return settleMs
    }
}
