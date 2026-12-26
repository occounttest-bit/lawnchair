package app.lawnchair.anim

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.View
import android.view.animation.PathInterpolator
import android.window.SplashScreen
import app.lawnchair.LawnchairLauncher
import app.lawnchair.util.getWindowCornerRadius
import com.android.app.animation.Interpolators.EMPHASIZED
import com.android.app.animation.Interpolators.EMPHASIZED_COMPLEMENT
import com.android.app.animation.Interpolators.LINEAR
import com.android.launcher3.BubbleTextView
import com.android.launcher3.LauncherAnimUtils.HOTSEAT_SCALE_PROPERTY_FACTORY
import com.android.launcher3.LauncherAnimUtils.SCALE_INDEX_REVEAL_ANIM
import com.android.launcher3.LauncherAnimUtils.SCALE_PROPERTY
import com.android.launcher3.LauncherAnimUtils.WORKSPACE_SCALE_PROPERTY_FACTORY
import com.android.launcher3.LauncherState
import com.android.launcher3.RemoveAnimationSettingsTracker
import com.android.launcher3.Utilities
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.util.ActivityOptionsWrapper
import com.android.launcher3.util.MultiPropertyFactory.MULTI_PROPERTY_VALUE
import com.android.launcher3.util.RunnableList
import com.android.launcher3.views.FloatingIconView
import com.android.launcher3.widget.LauncherAppWidgetHostView
import kotlin.math.max

/**
 * Coordinates an Android 16-style app opening and return-to-home animation on installations
 * where Quickstep remote transition control is unavailable.
 */
class StockAppLaunchAnimator(private val activity: LawnchairLauncher) {

    private val handler = Handler(Looper.getMainLooper())
    private var activeAnimator: AnimatorSet? = null
    private var activeFloatingView: FloatingIconView? = null
    private var isCleaningUp = false
    private var pendingReturnSettle = false
    private var stoppedFromLaunchAtMs = 0L

    private val fallbackSettleRunnable = Runnable {
        if (!activity.isDestroyed && activeAnimator != null) {
            playReturnSettle(fromScale = 0.94f, fromDepth = 0.4f)
        }
    }

    fun createLaunchOptions(v: View?): ActivityOptionsWrapper {
        if (v == null || v.measuredWidth <= 0 || v.measuredHeight <= 0) {
            return activity.makeDefaultActivityOptions(
                if (Utilities.ATLEAST_T) SplashScreen.SPLASH_SCREEN_STYLE_ICON else 0,
            )
        }
        var left = 0
        var top = 0
        var width = v.measuredWidth
        var height = v.measuredHeight
        if (v is BubbleTextView) {
            val icon = v.icon
            if (icon != null) {
                val bounds = icon.bounds
                if (!bounds.isEmpty) {
                    left = (width - bounds.width()) / 2
                    top = v.paddingTop
                    width = bounds.width()
                    height = bounds.height()
                }
            }
        } else if (v is FolderIcon) {
            width = v.measuredWidth.coerceAtLeast(1)
            height = v.measuredHeight.coerceAtLeast(1)
        }

        val options = Utilities.allowBGLaunch(
            ActivityOptions.makeClipRevealAnimation(
                v,
                left.coerceAtLeast(0),
                top.coerceAtLeast(0),
                width.coerceAtLeast(1),
                height.coerceAtLeast(1),
            ),
        )
        if (Utilities.ATLEAST_T) {
            options.splashScreenStyle = SplashScreen.SPLASH_SCREEN_STYLE_ICON
        }
        options.launchDisplayId = v.display?.displayId ?: Display.DEFAULT_DISPLAY
        return ActivityOptionsWrapper(options, RunnableList())
    }

    fun onLaunchStarted(v: View?, item: ItemInfo?) {
        if (activity.isDestroyed) return
        if (RemoveAnimationSettingsTracker.INSTANCE[activity].isRemoveAnimationEnabled()) return

        cancelActiveAnimator(restoreTransforms = false)
        pendingReturnSettle = true
        stoppedFromLaunchAtMs = SystemClock.uptimeMillis()

        val animatorSet = AnimatorSet()
        val windowCornerRadius = getWindowCornerRadius(activity)

        // 1) Adaptive FloatingIconView lift + corner morph for shortcut/app icons.
        val canUseFloatingIcon = v != null &&
            v.isAttachedToWindow &&
            v.width > 0 &&
            v.height > 0 &&
            v !is LauncherAppWidgetHostView &&
            v.tag is ItemInfo &&
            (v is BubbleTextView || item != null)

        if (canUseFloatingIcon) {
            val dragLayer = activity.dragLayer
            val dragLayerW = dragLayer.width.toFloat()
            val dragLayerH = dragLayer.height.toFloat()
            if (dragLayerW > 0f && dragLayerH > 0f) {
                val startRect = RectF()
                val floatingView = FloatingIconView.getFloatingIconView(
                    activity,
                    v,
                    null,
                    null,
                    true,
                    startRect,
                    true,
                )
                activeFloatingView = floatingView
                animatorSet.addListener(floatingView)

                val targetW = max(startRect.width() * 3.4f, dragLayerW * 0.68f)
                val targetH = max(startRect.height() * 3.4f, dragLayerH * 0.68f)
                val endCenterX = dragLayerW / 2f
                val endCenterY = dragLayerH / 2f
                val startCenterX = startRect.centerX()
                val startCenterY = startRect.centerY()
                val currentRect = RectF(startRect)

                val iconMorphAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = LAUNCH_ANIM_DURATION_MS
                    addUpdateListener { va ->
                        val raw = va.animatedFraction
                        val xProg = EMPHASIZED_COMPLEMENT.getInterpolation(raw)
                        val sizeProg = A16_SCALE_INTERPOLATOR.getInterpolation(raw)

                        val curW = Utilities.mapRange(sizeProg, startRect.width(), targetW)
                        val curH = Utilities.mapRange(sizeProg, startRect.height(), targetH)
                        val curCx = Utilities.mapRange(xProg, startCenterX, endCenterX)
                        val curCy = Utilities.mapRange(sizeProg, startCenterY, endCenterY)
                        currentRect.set(
                            curCx - curW / 2f,
                            curCy - curH / 2f,
                            curCx + curW / 2f,
                            curCy + curH / 2f,
                        )

                        val alpha = when {
                            raw <= 0.25f -> 1f
                            raw >= 0.70f -> 0f
                            else -> 1f - LINEAR.getInterpolation((raw - 0.25f) / 0.45f)
                        }
                        val corner = windowCornerRadius * sizeProg
                        floatingView.update(
                            alpha,
                            currentRect,
                            sizeProg,
                            0f,
                            corner,
                            true,
                        )
                    }
                }
                animatorSet.play(iconMorphAnim)
            }
        }

        // 2) Android 16 workspace / hotseat / drawer depth scale-back.
        val isInAllApps = activity.isInState(LauncherState.ALL_APPS)
        if (isInAllApps) {
            val appsView = activity.appsView
            appsView.pivotX = appsView.width / 2f
            appsView.pivotY = appsView.height / 2f
            animatorSet.play(
                ObjectAnimator.ofFloat(appsView, SCALE_PROPERTY, appsView.scaleX, LAUNCH_CONTENT_SCALE).apply {
                    duration = LAUNCH_ANIM_DURATION_MS
                    interpolator = A16_SCALE_INTERPOLATOR
                },
            )
            animatorSet.play(
                ObjectAnimator.ofFloat(appsView, View.ALPHA, appsView.alpha, 0.82f).apply {
                    duration = LAUNCH_ANIM_DURATION_MS
                    interpolator = EMPHASIZED
                },
            )
        } else {
            val workspace = activity.workspace
            val hotseat = activity.hotseat
            workspace.setPivotToScaleWithSelf(hotseat)
            val wsScaleProp = WORKSPACE_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM]
            val hsScaleProp = HOTSEAT_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM]

            animatorSet.play(
                ObjectAnimator.ofFloat(workspace, wsScaleProp, wsScaleProp.get(workspace), LAUNCH_CONTENT_SCALE).apply {
                    duration = LAUNCH_ANIM_DURATION_MS
                    interpolator = A16_SCALE_INTERPOLATOR
                },
            )
            animatorSet.play(
                ObjectAnimator.ofFloat(hotseat, hsScaleProp, hsScaleProp.get(hotseat), LAUNCH_CONTENT_SCALE).apply {
                    duration = LAUNCH_ANIM_DURATION_MS
                    interpolator = A16_SCALE_INTERPOLATOR
                },
            )
            animatorSet.play(
                ObjectAnimator.ofFloat(workspace, View.ALPHA, workspace.alpha, 0.86f).apply {
                    duration = LAUNCH_ANIM_DURATION_MS
                    interpolator = EMPHASIZED
                },
            )
            animatorSet.play(
                ObjectAnimator.ofFloat(hotseat, View.ALPHA, hotseat.alpha, 0.86f).apply {
                    duration = LAUNCH_ANIM_DURATION_MS
                    interpolator = EMPHASIZED
                },
            )

            Folder.getOpen(activity)?.let { openFolder ->
                openFolder.pivotX = openFolder.width / 2f
                openFolder.pivotY = openFolder.height / 2f
                animatorSet.play(
                    ObjectAnimator.ofFloat(openFolder, SCALE_PROPERTY, openFolder.scaleX, LAUNCH_CONTENT_SCALE).apply {
                        duration = LAUNCH_ANIM_DURATION_MS
                        interpolator = A16_SCALE_INTERPOLATOR
                    },
                )
                animatorSet.play(
                    ObjectAnimator.ofFloat(openFolder, View.ALPHA, openFolder.alpha, 0.82f).apply {
                        duration = LAUNCH_ANIM_DURATION_MS
                        interpolator = EMPHASIZED
                    },
                )
            }
        }

        // 3) Wallpaper zoom depth animation.
        val depthProp = activity.depthController?.stateDepth
        if (depthProp != null && (activity.isInState(LauncherState.NORMAL) || isInAllApps)) {
            animatorSet.play(
                ObjectAnimator.ofFloat(depthProp, MULTI_PROPERTY_VALUE, depthProp.value, 0.55f).apply {
                    duration = LAUNCH_ANIM_DURATION_MS
                    interpolator = A16_SCALE_INTERPOLATOR
                },
            )
        }

        animatorSet.addListener(
            object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (activeAnimator === animatorSet) {
                        activeAnimator = null
                    }
                    finishFloatingView()
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (activeAnimator === animatorSet) {
                        activeAnimator = null
                    }
                    finishFloatingView()
                }
            },
        )

        activeAnimator = animatorSet
        animatorSet.start()

        // Guard against translucent/dialog/chooser activities that never trigger onStop().
        handler.removeCallbacks(fallbackSettleRunnable)
        handler.postDelayed(fallbackSettleRunnable, 750L)
    }

    fun onLauncherStop() {
        handler.removeCallbacks(fallbackSettleRunnable)
        cancelActiveAnimator(restoreTransforms = true)
        if (pendingReturnSettle) {
            stoppedFromLaunchAtMs = SystemClock.uptimeMillis()
        }
    }

    fun onLauncherResume() {
        handler.removeCallbacks(fallbackSettleRunnable)
        if (activity.isDestroyed) return

        val recentlyLaunched = pendingReturnSettle &&
            (SystemClock.uptimeMillis() - stoppedFromLaunchAtMs) < 10 * 60 * 1000L
        pendingReturnSettle = false

        if (!recentlyLaunched || RemoveAnimationSettingsTracker.INSTANCE[activity].isRemoveAnimationEnabled()) {
            cancelActiveAnimator(restoreTransforms = true)
            return
        }

        playReturnSettle(fromScale = RETURN_START_SCALE, fromDepth = 0.35f)
    }

    fun onDestroy() {
        handler.removeCallbacks(fallbackSettleRunnable)
        pendingReturnSettle = false
        cancelActiveAnimator(restoreTransforms = true)
    }

    private fun playReturnSettle(fromScale: Float, fromDepth: Float) {
        if (activity.isDestroyed) return

        cancelActiveAnimator(restoreTransforms = false)
        val settleSet = AnimatorSet()
        val isInAllApps = activity.isInState(LauncherState.ALL_APPS)

        if (isInAllApps) {
            val appsView = activity.appsView
            appsView.pivotX = appsView.width / 2f
            appsView.pivotY = appsView.height / 2f
            appsView.scaleX = fromScale
            appsView.scaleY = fromScale
            settleSet.play(
                ObjectAnimator.ofFloat(appsView, SCALE_PROPERTY, fromScale, 1f).apply {
                    duration = RETURN_ANIM_DURATION_MS
                    interpolator = A16_SCALE_INTERPOLATOR
                },
            )
            settleSet.play(
                ObjectAnimator.ofFloat(appsView, View.ALPHA, appsView.alpha.coerceAtLeast(0.85f), 1f).apply {
                    duration = RETURN_ALPHA_DURATION_MS
                    interpolator = EMPHASIZED
                },
            )
        } else {
            val workspace = activity.workspace
            val hotseat = activity.hotseat
            workspace.setPivotToScaleWithSelf(hotseat)
            val wsScaleProp = WORKSPACE_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM]
            val hsScaleProp = HOTSEAT_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM]
            wsScaleProp.setValue(workspace, fromScale)
            hsScaleProp.setValue(hotseat, fromScale)

            settleSet.play(
                ObjectAnimator.ofFloat(workspace, wsScaleProp, fromScale, 1f).apply {
                    duration = RETURN_ANIM_DURATION_MS
                    interpolator = A16_SCALE_INTERPOLATOR
                },
            )
            settleSet.play(
                ObjectAnimator.ofFloat(hotseat, hsScaleProp, fromScale, 1f).apply {
                    duration = RETURN_ANIM_DURATION_MS
                    interpolator = A16_SCALE_INTERPOLATOR
                },
            )
            settleSet.play(
                ObjectAnimator.ofFloat(workspace, View.ALPHA, workspace.alpha.coerceAtLeast(0.9f), 1f).apply {
                    duration = RETURN_ALPHA_DURATION_MS
                    interpolator = EMPHASIZED
                },
            )
            settleSet.play(
                ObjectAnimator.ofFloat(hotseat, View.ALPHA, hotseat.alpha.coerceAtLeast(0.9f), 1f).apply {
                    duration = RETURN_ALPHA_DURATION_MS
                    interpolator = EMPHASIZED
                },
            )
        }

        val depthProp = activity.depthController?.stateDepth
        if (depthProp != null && (activity.isInState(LauncherState.NORMAL) || isInAllApps)) {
            val targetDepth = activity.stateManager.state.getDepth(activity)
            depthProp.value = max(targetDepth, fromDepth)
            settleSet.play(
                ObjectAnimator.ofFloat(depthProp, MULTI_PROPERTY_VALUE, depthProp.value, targetDepth).apply {
                    duration = RETURN_ANIM_DURATION_MS
                    interpolator = A16_SCALE_INTERPOLATOR
                },
            )
        }

        settleSet.addListener(
            object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (activeAnimator === settleSet) {
                        activeAnimator = null
                    }
                    restoreLauncherTransforms()
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (activeAnimator === settleSet) {
                        activeAnimator = null
                    }
                    restoreLauncherTransforms()
                }
            },
        )

        activeAnimator = settleSet
        settleSet.start()
    }

    private fun cancelActiveAnimator(restoreTransforms: Boolean) {
        if (isCleaningUp) return
        isCleaningUp = true
        try {
            activeAnimator?.cancel()
            activeAnimator = null
            finishFloatingView()
            if (restoreTransforms) {
                restoreLauncherTransforms()
            }
        } finally {
            isCleaningUp = false
        }
    }

    private fun finishFloatingView() {
        val floating = activeFloatingView ?: return
        activeFloatingView = null
        floating.fastFinish()
    }

    private fun restoreLauncherTransforms() {
        if (activity.isDestroyed) return

        val workspace = activity.workspace
        val hotseat = activity.hotseat
        WORKSPACE_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM].setValue(workspace, 1f)
        HOTSEAT_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM].setValue(hotseat, 1f)
        workspace.alpha = 1f
        hotseat.alpha = 1f

        val appsView = activity.appsView
        appsView.scaleX = 1f
        appsView.scaleY = 1f
        appsView.alpha = 1f

        Folder.getOpen(activity)?.let { openFolder ->
            openFolder.scaleX = 1f
            openFolder.scaleY = 1f
            openFolder.alpha = 1f
        }

        activity.depthController?.stateDepth?.let { depthProp ->
            depthProp.value = activity.stateManager.state.getDepth(activity)
        }
    }

    companion object {
        private const val LAUNCH_ANIM_DURATION_MS = 380L
        private const val RETURN_ANIM_DURATION_MS = 280L
        private const val RETURN_ALPHA_DURATION_MS = 160L
        private const val LAUNCH_CONTENT_SCALE = 0.935f
        private const val RETURN_START_SCALE = 0.955f

        /**
         * Matches AOSP Android 16 ScalingWorkspaceRevealAnim.SCALE_INTERPOLATOR curve.
         */
        private val A16_SCALE_INTERPOLATOR = PathInterpolator(
            Path().apply {
                moveTo(0f, 0f)
                cubicTo(0.045f, 0.0356f, 0.0975f, 0.2055f, 0.15f, 0.3952f)
                cubicTo(0.235f, 0.6855f, 0.235f, 1f, 1f, 1f)
            },
        )
    }
}
