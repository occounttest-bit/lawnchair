package app.lawnchair.anim

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import app.lawnchair.anim.math.CubicBezierEvaluator
import app.lawnchair.anim.math.SpringPhysics
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.allapps.AllAppsTransitionController
import com.android.launcher3.states.StateAnimationConfig
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Coordinates Material 3 Expressive spring settle and zero-allocation overscroll feedback for
 * `AllAppsTransitionController` and `SpringRelativeLayout` (targeting API 26–30 where native
 * stretch `EdgeEffect` is absent).
 */
object PixelAllAppsMotionHelper {

    private val DECEL_EFFECTS = DecelerateInterpolator(1.6f)

    @JvmStatic
    fun isSpringSettleEnabled(): Boolean = PixelAnimationConfigHolder.current.allAppsSpringSettleEnabled

    @JvmStatic
    fun shouldApplyWorkspaceDepth(): Boolean = PixelAnimationConfigHolder.current.workspaceZoomDimEnabled

    /**
     * Applies configured spatial spring / cubic Bézier timing to the drawer vertical transition
     * animator when not user-controlled.
     */
    @JvmStatic
    fun configureStateAnimator(
        controller: AllAppsTransitionController,
        anim: Animator,
        toState: LauncherState,
        config: StateAnimationConfig,
    ) {
        val cfg = PixelAnimationConfigHolder.current
        if (!cfg.allAppsSpringSettleEnabled || config.isUserControlled) return

        val isOpeningDrawer = toState == LauncherState.ALL_APPS
        val stiffness = if (isOpeningDrawer) cfg.openSpatialStiffness else cfg.closeSpatialStiffness
        val damping = if (isOpeningDrawer) cfg.openSpatialDamping else cfg.closeSpatialDamping
        val isSpring = if (isOpeningDrawer) cfg.isOpenSpringMode else cfg.isCloseSpringMode

        val durationMs = if (isSpring) {
            SpringPhysics.calculateSettleDurationMs(stiffness, damping).coerceIn(140L, 620L)
        } else {
            (if (isOpeningDrawer) cfg.openBezierDurationMs else cfg.closeBezierDurationMs)
                .toLong()
                .coerceIn(120L, 620L)
        }

        val x1 = if (isOpeningDrawer) cfg.openBezierX1 else cfg.closeBezierX1
        val y1 = if (isOpeningDrawer) cfg.openBezierY1 else cfg.closeBezierY1
        val x2 = if (isOpeningDrawer) cfg.openBezierX2 else cfg.closeBezierX2
        val y2 = if (isOpeningDrawer) cfg.openBezierY2 else cfg.closeBezierY2

        anim.duration = durationMs
        anim.interpolator = TimeInterpolator { input ->
            if (isSpring) {
                SpringPhysics.evaluateAtFraction(input, durationMs, stiffness, damping)
            } else {
                CubicBezierEvaluator.solveY(input, x1, y1, x2, y2)
            }
        }
        if (anim is ValueAnimator) {
            // Re-sync progress cleanly when animation ends cleanly or cancels.
            anim.addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (toState == LauncherState.ALL_APPS && abs(controller.progress) < 0.002f) {
                            controller.progress = 0f
                        }
                    }
                },
            )
        }
    }

    /**
     * Resolves an allocation-free critically-damped effects interpolator for drawer fade/scrim.
     */
    @JvmStatic
    fun createEffectsInterpolator(isOpeningDrawer: Boolean): android.view.animation.Interpolator {
        val cfg = PixelAnimationConfigHolder.current
        val speed = (if (isOpeningDrawer) cfg.openEffectsSpeed else cfg.closeEffectsSpeed)
            .coerceIn(0.4f, 3.0f)
        val stiffness = (if (isOpeningDrawer) cfg.openSpatialStiffness else cfg.closeSpatialStiffness) * speed
        val dur = SpringPhysics.calculateSettleDurationMs(stiffness, 1.0f).coerceIn(80L, 450L)
        return if (cfg.isOpenSpringMode) {
            android.view.animation.Interpolator { input ->
                SpringPhysics.evaluateAtFraction(input, dur, stiffness, 1.0f)
            }
        } else {
            DECEL_EFFECTS
        }
    }

    /**
     * Builds or reuses a spring-back [ValueAnimator] for API < 31 container overscroll release.
     */
    @JvmStatic
    fun createOverscrollSettleAnimator(
        existing: ValueAnimator?,
        currentTranslationY: Float,
        onUpdate: ValueAnimator.AnimatorUpdateListener,
        onEnd: Animator.AnimatorListener,
    ): ValueAnimator {
        val cfg = PixelAnimationConfigHolder.current
        val stiffness = cfg.closeSpatialStiffness.coerceIn(220f, 950f)
        val damping = cfg.closeSpatialDamping.coerceIn(0.55f, 1.15f)
        val durationMs = SpringPhysics.calculateSettleDurationMs(stiffness, damping).coerceIn(140L, 520L)

        val anim = existing ?: ValueAnimator().apply {
            addUpdateListener(onUpdate)
            addListener(onEnd)
        }
        anim.cancel()
        anim.setFloatValues(currentTranslationY, 0f)
        anim.duration = durationMs
        anim.interpolator = TimeInterpolator { fraction ->
            SpringPhysics.evaluateAtFraction(fraction, durationMs, stiffness, damping)
        }
        return anim
    }

    @Suppress("unused")
    @JvmStatic
    fun computeDampedPullOffsetPx(
        accumulatedDistancePx: Float,
        maxOffsetPx: Float,
    ): Float {
        if (maxOffsetPx <= 0f) return 0f
        val ratio = accumulatedDistancePx / (abs(accumulatedDistancePx) + maxOffsetPx)
        return (ratio * maxOffsetPx).coerceIn(-maxOffsetPx, maxOffsetPx)
    }
}
