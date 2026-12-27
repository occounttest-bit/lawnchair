package app.lawnchair.anim

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.graphics.Color
import android.view.animation.DecelerateInterpolator
import app.lawnchair.anim.math.CubicBezierEvaluator
import app.lawnchair.anim.math.SpringPhysics
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAnimUtils.HOTSEAT_SCALE_PROPERTY_FACTORY
import com.android.launcher3.LauncherAnimUtils.SCALE_INDEX_FOLDER_ANIM
import com.android.launcher3.LauncherAnimUtils.VIEW_BACKGROUND_COLOR
import com.android.launcher3.LauncherAnimUtils.WORKSPACE_SCALE_PROPERTY_FACTORY
import com.android.launcher3.LauncherState
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderScrimAnimationListener
import kotlin.math.roundToLong

/**
 * Enhances [Folder] opening/closing transitions with Material 3 Expressive spatial + effects
 * spring timing and lightweight workspace/hotseat pull-back & dim without invoking API 30+ blurs
 * or wallpaper zoom shaders on low-RAM / API 26–27 devices.
 */
object PixelFolderMotionHelper {

    private val DECELERATE_FALLBACK = DecelerateInterpolator(1.6f)
    private const val MIN_DURATION_MS = 110L
    private const val MAX_DURATION_MS = 750L

    @JvmStatic
    fun enhanceFolderAnimatorSet(
        folder: Folder,
        animatorSet: AnimatorSet,
        isOpening: Boolean,
        baseDurationMs: Int,
        durationDeltaMs: Int,
    ) {
        val cfg = PixelAnimationConfigHolder.current
        if (!cfg.folderSpringMorphEnabled) return

        val stiffness = if (isOpening) cfg.openSpatialStiffness else cfg.closeSpatialStiffness
        val damping = if (isOpening) cfg.openSpatialDamping else cfg.closeSpatialDamping
        val isSpring = if (isOpening) cfg.isOpenSpringMode else cfg.isCloseSpringMode
        val effectsSpeed = (if (isOpening) cfg.openEffectsSpeed else cfg.closeEffectsSpeed)
            .coerceIn(0.4f, 3.0f)

        val rawDurationMs = if (isSpring) {
            SpringPhysics.calculateSettleDurationMs(stiffness, damping)
        } else {
            val bezierDur = if (isOpening) cfg.openBezierDurationMs else cfg.closeBezierDurationMs
            bezierDur.toLong()
        }
        val targetDuration = (rawDurationMs + durationDeltaMs).coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)
        val x1 = if (isOpening) cfg.openBezierX1 else cfg.closeBezierX1
        val y1 = if (isOpening) cfg.openBezierY1 else cfg.closeBezierY1
        val x2 = if (isOpening) cfg.openBezierX2 else cfg.closeBezierX2
        val y2 = if (isOpening) cfg.openBezierY2 else cfg.closeBezierY2

        val spatialInterpolator = TimeInterpolator { input ->
            if (isSpring) {
                SpringPhysics.evaluateAtFraction(input, targetDuration, stiffness, damping)
            } else {
                CubicBezierEvaluator.solveY(input, x1, y1, x2, y2)
            }
        }
        val effectsDuration = (targetDuration / effectsSpeed).roundToLong().coerceIn(80L, targetDuration)
        val effectsInterpolator = TimeInterpolator { input ->
            if (isSpring) {
                SpringPhysics.evaluateAtFraction(
                    fraction = input,
                    durationMs = effectsDuration,
                    stiffness = stiffness * effectsSpeed,
                    dampingRatio = 1.0f,
                )
            } else {
                DECELERATE_FALLBACK.getInterpolation(input)
            }
        }

        val scaleRatio = if (baseDurationMs > 0) {
            targetDuration.toFloat() / baseDurationMs.toFloat()
        } else {
            1f
        }
        val childAnims = animatorSet.childAnimations
        for (i in 0 until childAnims.size) {
            val child = childAnims[i]
            val currentDuration = child.duration.coerceAtLeast(1L)
            child.duration = (currentDuration * scaleRatio).roundToLong().coerceAtLeast(MIN_DURATION_MS)
            if (child.startDelay > 0L) {
                child.startDelay = (child.startDelay * scaleRatio).roundToLong()
            }
            if (child is ObjectAnimator && child.propertyName == "alpha") {
                child.duration = effectsDuration.coerceAtMost(child.duration)
                child.interpolator = effectsInterpolator
            } else if (child is ValueAnimator) {
                child.interpolator = spatialInterpolator
            }
        }

        val launcher = runCatching {
            Launcher.getLauncher(folder.context)
        }.getOrNull() ?: return

        if (!cfg.workspaceZoomDimEnabled || launcher.isInState(LauncherState.ALL_APPS)) {
            return
        }

        val targetZoom = 1f - (if (isOpening) cfg.openWorkspaceZoom else cfg.closeWorkspaceZoom)
            .coerceIn(0f, 0.14f) * 0.65f
        val workspace = launcher.workspace
        val hotseat = launcher.hotseat
        workspace.setPivotToScaleWithSelf(hotseat)
        val wsScaleProp = WORKSPACE_SCALE_PROPERTY_FACTORY[SCALE_INDEX_FOLDER_ANIM]
        val hsScaleProp = HOTSEAT_SCALE_PROPERTY_FACTORY[SCALE_INDEX_FOLDER_ANIM]

        val startScale = wsScaleProp.get(workspace)
        val endScale = if (isOpening) targetZoom else 1f
        animatorSet.play(
            ObjectAnimator.ofFloat(workspace, wsScaleProp, startScale, endScale).apply {
                duration = targetDuration
                interpolator = spatialInterpolator
            },
        )
        animatorSet.play(
            ObjectAnimator.ofFloat(hotseat, hsScaleProp, hsScaleProp.get(hotseat), endScale).apply {
                duration = targetDuration
                interpolator = spatialInterpolator
            },
        )

        val scrimView = launcher.scrimView
        val dimMax = (if (isOpening) cfg.openWorkspaceDim else cfg.closeWorkspaceDim)
            .coerceIn(0f, 0.55f)
        val dimAlpha = (dimMax * 255f).toInt().coerceIn(0, 140)
        val dimColor = Color.argb(dimAlpha, 0, 0, 0)
        val baseScrim: Int = launcher.stateManager.state
            .getWorkspaceScrimColor(launcher)
            .backgroundColor
        val startColor: Int = if (isOpening) baseScrim else dimColor
        val endColor: Int = if (isOpening) dimColor else baseScrim

        animatorSet.play(
            ObjectAnimator.ofArgb(scrimView, VIEW_BACKGROUND_COLOR, startColor, endColor).apply {
                duration = effectsDuration
                interpolator = effectsInterpolator
            },
        )

        animatorSet.addListener(FolderScrimAnimationListener(scrimView, isOpening, launcher))
        if (!isOpening) {
            animatorSet.addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        wsScaleProp.setValue(workspace, 1f)
                        hsScaleProp.setValue(hotseat, 1f)
                    }

                    override fun onAnimationCancel(animation: Animator) {
                        wsScaleProp.setValue(workspace, 1f)
                        hsScaleProp.setValue(hotseat, 1f)
                    }
                },
            )
        }
    }
}
