package app.lawnchair.anim

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.View
import android.view.animation.DecelerateInterpolator
import app.lawnchair.LawnchairLauncher
import app.lawnchair.anim.math.CubicBezierEvaluator
import app.lawnchair.anim.math.MutableCubicBezierInterpolator
import app.lawnchair.anim.math.SpringPhysics
import app.lawnchair.util.getWindowCornerRadius
import com.android.app.animation.Interpolators.LINEAR
import com.android.launcher3.BubbleTextView
import com.android.launcher3.LauncherAnimUtils.HOTSEAT_SCALE_PROPERTY_FACTORY
import com.android.launcher3.LauncherAnimUtils.SCALE_INDEX_REVEAL_ANIM
import com.android.launcher3.LauncherAnimUtils.WORKSPACE_SCALE_PROPERTY_FACTORY
import com.android.launcher3.LauncherState
import com.android.launcher3.RemoveAnimationSettingsTracker
import com.android.launcher3.Utilities
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.util.ActivityOptionsWrapper
import com.android.launcher3.util.RunnableList
import com.android.launcher3.widget.LauncherAppWidgetHostView
import java.lang.ref.WeakReference
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Coordinates ultra-low-RAM, zero-allocation Pixel-style app opening and return-to-home
 * animations strictly within the Android View system for non-Quickstep / API 26–27 devices.
 *
 * Reads all configuration synchronously from the volatile [PixelAnimationConfigHolder.current]
 * primitive snapshot without touching disk, SharedPreferences, or DataStore during launches.
 */
class StockAppLaunchAnimator(private val activity: LawnchairLauncher) {

    private val handler = Handler(Looper.getMainLooper())
    private val overlayHost = PixelOverlayHost(activity)

    // Pre-allocated geometry and interpolator objects reused across every animation frame.
    private val startRectF = RectF()
    private val targetRectF = RectF()
    private val tempRect = Rect()
    private val openBezierInterpolator = MutableCubicBezierInterpolator()
    private val closeBezierInterpolator = MutableCubicBezierInterpolator()
    private val effectsDecelInterpolator = DecelerateInterpolator(1.6f)

    private var activeAnimator: ValueAnimator? = null
    private var isCleaningUp = false
    private var pendingReturnSettle = false
    private var stoppedFromLaunchAtMs = 0L

    // Cached target metadata captured on launch for return-to-home card shrinking.
    private val cachedIconBoundsDragLayer = RectF()
    private var hasCachedLaunchBounds = false
    private var cachedComponentName: ComponentName? = null
    private var cachedIconBitmapRef: WeakReference<Bitmap>? = null
    private var cachedIconBgColor: Int = 0
    private var cachedIconCornerRadius: Float = 0f
    private var cachedIsInAllApps: Boolean = false
    private var sourceViewRef: WeakReference<View>? = null
    private var hiddenSourceViewRef: WeakReference<View>? = null

    private val fallbackSettleRunnable = Runnable {
        if (!activity.isDestroyed && pendingReturnSettle) {
            playReturnToHomeAnimation()
        }
    }

    fun refreshTheme() {
        overlayHost.refreshThemeSurfaceColor()
    }

    fun createLaunchOptions(v: View?): ActivityOptionsWrapper {
        val cfg = PixelAnimationConfigHolder.current
        if (v == null || v.measuredWidth <= 0 || v.measuredHeight <= 0) {
            val splashStyle = if (cfg.showAppLogoOnOpen) {
                SplashScreenCompat.getIconSplashStyle()
            } else {
                SplashScreenCompat.getSolidColorSplashStyle()
            }
            return activity.makeDefaultActivityOptions(splashStyle)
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
        SplashScreenCompat.setSplashScreenStyle(options, cfg.showAppLogoOnOpen)
        options.launchDisplayId = v.display?.displayId ?: Display.DEFAULT_DISPLAY
        return ActivityOptionsWrapper(options, RunnableList())
    }

    fun onLaunchStarted(v: View?, item: ItemInfo?) {
        if (activity.isDestroyed) return
        if (RemoveAnimationSettingsTracker.INSTANCE[activity].isRemoveAnimationEnabled()) return

        cancelActiveAnimator(restoreTransforms = false)
        pendingReturnSettle = true
        stoppedFromLaunchAtMs = SystemClock.uptimeMillis()

        val cfg = PixelAnimationConfigHolder.current
        val isInAllApps = activity.isInState(LauncherState.ALL_APPS)
        cachedIsInAllApps = isInAllApps

        val dragLayer = activity.dragLayer
        val dragLayerW = dragLayer.width.toFloat()
        val dragLayerH = dragLayer.height.toFloat()
        if (dragLayerW <= 0f || dragLayerH <= 0f) return

        // Capture originating icon bounds and already-cached BitmapInfo without bitmap decoding.
        val hasBounds = captureOriginIconState(v, item)
        val hasOverlay = if (hasBounds) {
            overlayHost.prepare(
                dragLayerW = dragLayer.width,
                dragLayerH = dragLayer.height,
                initialRect = startRectF,
                initialCornerRadius = cachedIconCornerRadius,
                iconBitmap = cachedIconBitmapRef?.get(),
                iconColor = cachedIconBgColor,
                showLogo = cfg.showAppLogoOnOpen,
                initialDimAlpha = 0f,
                initialCardAlpha = 1f,
            )
        } else {
            false
        }

        if (hasOverlay && v != null && v is BubbleTextView) {
            v.visibility = View.INVISIBLE
            hiddenSourceViewRef = WeakReference(v)
        }

        val isSpring = cfg.isOpenSpringMode
        val spatialDurationMs = if (isSpring) {
            SpringPhysics.calculateSettleDurationMs(
                stiffness = cfg.openSpatialStiffness,
                dampingRatio = cfg.openSpatialDamping,
            )
        } else {
            cfg.openBezierDurationMs.toLong().coerceIn(80L, 900L)
        }
        val effectsSpeed = cfg.openEffectsSpeed.coerceIn(0.4f, 3.0f)
        val effectsDurationMs = (spatialDurationMs / effectsSpeed).roundToLong().coerceIn(60L, 900L)
        val effectsStiffness = (cfg.openSpatialStiffness * effectsSpeed).coerceIn(100f, 3000f)

        if (!isSpring) {
            openBezierInterpolator.update(
                cfg.openBezierX1,
                cfg.openBezierY1,
                cfg.openBezierX2,
                cfg.openBezierY2,
            )
        }

        val windowCornerRadius = getWindowCornerRadius(activity).coerceAtLeast(cachedIconCornerRadius)
        val targetExpandW = dragLayerW
        val targetExpandH = dragLayerH
        targetRectF.set(0f, 0f, targetExpandW, targetExpandH)

        val scaleFactor = cfg.openScaleFactor.coerceIn(0.60f, 1.25f)
        val zoomDelta = if (cfg.workspaceZoomDimEnabled) cfg.openWorkspaceZoom.coerceIn(0f, 0.20f) else 0f
        val dimMax = if (cfg.workspaceZoomDimEnabled) cfg.openWorkspaceDim.coerceIn(0f, 0.65f) else 0f

        val appsView = activity.appsView
        val workspace = activity.workspace
        val hotseat = activity.hotseat
        val openFolder = if (!isInAllApps) Folder.getOpen(activity) else null
        val wsScaleProp = WORKSPACE_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM]
        val hsScaleProp = HOTSEAT_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM]

        if (isInAllApps) {
            appsView.pivotX = dragLayerW / 2f
            appsView.pivotY = dragLayerH / 2f
        } else {
            workspace.setPivotToScaleWithSelf(hotseat)
            openFolder?.let {
                it.pivotX = it.width / 2f
                it.pivotY = it.height / 2f
            }
        }

        val launchAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = spatialDurationMs
            interpolator = LINEAR
            addUpdateListener { va ->
                val raw = va.animatedFraction
                val spatialP = if (isSpring) {
                    SpringPhysics.evaluateAtFraction(
                        fraction = raw,
                        durationMs = spatialDurationMs,
                        stiffness = cfg.openSpatialStiffness,
                        dampingRatio = cfg.openSpatialDamping,
                    )
                } else {
                    openBezierInterpolator.getInterpolation(raw)
                }
                val effectsP = if (isSpring) {
                    SpringPhysics.evaluateAtFraction(
                        fraction = raw,
                        durationMs = effectsDurationMs,
                        stiffness = effectsStiffness,
                        dampingRatio = 1.0f,
                    )
                } else {
                    val scaledT = (raw * effectsSpeed).coerceIn(0f, 1f)
                    effectsDecelInterpolator.getInterpolation(scaledT)
                }

                // 1) Workspace / Hotseat / Drawer pullback depth (GPU scale only).
                val zoomScale = 1f - zoomDelta * spatialP
                if (isInAllApps) {
                    appsView.scaleX = zoomScale
                    appsView.scaleY = zoomScale
                } else {
                    wsScaleProp.setValue(workspace, zoomScale)
                    hsScaleProp.setValue(hotseat, zoomScale)
                    openFolder?.let {
                        it.scaleX = zoomScale
                        it.scaleY = zoomScale
                    }
                }

                // 2) Overlay reveal card morph + optional centered logo + critically damped dim scrim.
                val dimAlpha = dimMax * effectsP
                if (hasOverlay) {
                    val boundP = spatialP.coerceAtLeast(0f)
                    val curLeft = startRectF.left + (targetRectF.left - startRectF.left) * boundP
                    val curTop = startRectF.top + (targetRectF.top - startRectF.top) * boundP
                    val curRight = startRectF.right + (targetRectF.right - startRectF.right) * boundP
                    val curBottom = startRectF.bottom + (targetRectF.bottom - startRectF.bottom) * boundP
                    val curCorner = cachedIconCornerRadius +
                        (windowCornerRadius - cachedIconCornerRadius) * boundP.coerceIn(0f, 1f)

                    val fadeStart = (0.45f / effectsSpeed).coerceIn(0.20f, 0.65f)
                    val cardFadeP = ((raw - fadeStart) / (1f - fadeStart).coerceAtLeast(0.15f))
                        .coerceIn(0f, 1f)
                    val cardAlpha = 1f - effectsDecelInterpolator.getInterpolation(cardFadeP)
                    val logoScale = 1f + (0.42f * scaleFactor) * spatialP
                    val logoAlpha = (1f - cardFadeP * 1.1f).coerceIn(0f, 1f)

                    overlayHost.updateCardFrame(
                        left = curLeft,
                        top = curTop,
                        right = curRight,
                        bottom = curBottom,
                        cornerRadius = curCorner,
                        cardAlpha = cardAlpha,
                        logoScale = logoScale,
                        logoAlpha = logoAlpha,
                        dimAlpha = dimAlpha,
                    )
                } else if (dimAlpha > 0f) {
                    overlayHost.updateDimOnly(dragLayer.width, dragLayer.height, dimAlpha)
                }
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (activeAnimator === animation) {
                            activeAnimator = null
                        }
                        restoreSourceViewVisibility()
                        overlayHost.detachAndClear()
                    }

                    override fun onAnimationCancel(animation: Animator) {
                        if (activeAnimator === animation) {
                            activeAnimator = null
                        }
                        restoreSourceViewVisibility()
                        overlayHost.detachAndClear()
                    }
                },
            )
        }

        activeAnimator = launchAnimator
        launchAnimator.start()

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

    fun onLauncherNewIntent() {
        // Home button / launcher intent ensures a pending return settle runs even if resume fired first.
        maybeTriggerPendingReturn()
    }

    fun onLauncherWindowFocusChanged(hasWindowFocus: Boolean) {
        if (hasWindowFocus) {
            maybeTriggerPendingReturn()
        }
    }

    fun onLauncherResume() {
        maybeTriggerPendingReturn()
    }

    private fun maybeTriggerPendingReturn() {
        handler.removeCallbacks(fallbackSettleRunnable)
        if (activity.isDestroyed) return
        if (!pendingReturnSettle) return

        val elapsed = SystemClock.uptimeMillis() - stoppedFromLaunchAtMs
        pendingReturnSettle = false
        val recentlyLaunched = elapsed in 0L until 10 * 60 * 1000L
        if (!recentlyLaunched || RemoveAnimationSettingsTracker.INSTANCE[activity].isRemoveAnimationEnabled()) {
            cancelActiveAnimator(restoreTransforms = true)
            return
        }

        playReturnToHomeAnimation()
    }

    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            cancelActiveAnimator(restoreTransforms = true)
            cachedIconBitmapRef = null
            sourceViewRef = null
            if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
                cachedComponentName = null
            }
        }
    }

    fun onDestroy() {
        handler.removeCallbacks(fallbackSettleRunnable)
        pendingReturnSettle = false
        cancelActiveAnimator(restoreTransforms = true)
        cachedIconBitmapRef = null
        sourceViewRef = null
    }

    private fun playReturnToHomeAnimation() {
        if (activity.isDestroyed) return
        cancelActiveAnimator(restoreTransforms = false)

        val cfg = PixelAnimationConfigHolder.current
        val dragLayer = activity.dragLayer
        val dragLayerW = dragLayer.width.toFloat()
        val dragLayerH = dragLayer.height.toFloat()
        if (dragLayerW <= 0f || dragLayerH <= 0f) {
            restoreLauncherTransforms()
            return
        }

        val isSpring = cfg.isCloseSpringMode
        val spatialDurationMs = if (isSpring) {
            SpringPhysics.calculateSettleDurationMs(
                stiffness = cfg.closeSpatialStiffness,
                dampingRatio = cfg.closeSpatialDamping,
            )
        } else {
            cfg.closeBezierDurationMs.toLong().coerceIn(80L, 900L)
        }
        val effectsSpeed = cfg.closeEffectsSpeed.coerceIn(0.4f, 3.0f)
        val effectsDurationMs = (spatialDurationMs / effectsSpeed).roundToLong().coerceIn(60L, 900L)
        val effectsStiffness = (cfg.closeSpatialStiffness * effectsSpeed).coerceIn(100f, 3000f)

        if (!isSpring) {
            closeBezierInterpolator.update(
                cfg.closeBezierX1,
                cfg.closeBezierY1,
                cfg.closeBezierX2,
                cfg.closeBezierY2,
            )
        }

        val zoomDelta = if (cfg.workspaceZoomDimEnabled) cfg.closeWorkspaceZoom.coerceIn(0f, 0.20f) else 0f
        val fromScale = 1f - zoomDelta
        val dimMax = if (cfg.workspaceZoomDimEnabled) cfg.closeWorkspaceDim.coerceIn(0f, 0.65f) else 0f
        val windowCornerRadius = getWindowCornerRadius(activity).coerceAtLeast(cachedIconCornerRadius)

        val useGhostCard = cfg.closingGhostCardEnabled && resolveReturnTargetRect()
        val scaleFactor = cfg.closeScaleFactor.coerceIn(0.60f, 1.15f)
        val ghostStartW = dragLayerW * scaleFactor
        val ghostStartH = dragLayerH * scaleFactor
        val ghostStartLeft = (dragLayerW - ghostStartW) * 0.5f
        val ghostStartTop = (dragLayerH - ghostStartH) * 0.5f
        startRectF.set(ghostStartLeft, ghostStartTop, ghostStartLeft + ghostStartW, ghostStartTop + ghostStartH)

        val hasOverlay = if (useGhostCard) {
            val hostReady = overlayHost.prepare(
                dragLayerW = dragLayer.width,
                dragLayerH = dragLayer.height,
                initialRect = startRectF,
                initialCornerRadius = windowCornerRadius,
                iconBitmap = cachedIconBitmapRef?.get(),
                iconColor = cachedIconBgColor,
                showLogo = cachedIconBitmapRef?.get() != null,
                initialDimAlpha = dimMax,
                initialCardAlpha = 0.96f,
            )
            if (hostReady) {
                sourceViewRef?.get()?.let { src ->
                    if (src is BubbleTextView && src.isAttachedToWindow) {
                        src.visibility = View.INVISIBLE
                        hiddenSourceViewRef = WeakReference(src)
                    }
                }
            }
            hostReady
        } else {
            false
        }

        val isInAllApps = activity.isInState(LauncherState.ALL_APPS)
        val appsView = activity.appsView
        val workspace = activity.workspace
        val hotseat = activity.hotseat
        val wsScaleProp = WORKSPACE_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM]
        val hsScaleProp = HOTSEAT_SCALE_PROPERTY_FACTORY[SCALE_INDEX_REVEAL_ANIM]

        if (isInAllApps) {
            appsView.pivotX = dragLayerW / 2f
            appsView.pivotY = dragLayerH / 2f
            appsView.scaleX = fromScale
            appsView.scaleY = fromScale
        } else {
            workspace.setPivotToScaleWithSelf(hotseat)
            wsScaleProp.setValue(workspace, fromScale)
            hsScaleProp.setValue(hotseat, fromScale)
        }

        val returnAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = spatialDurationMs
            interpolator = LINEAR
            addUpdateListener { va ->
                val raw = va.animatedFraction
                val spatialP = if (isSpring) {
                    SpringPhysics.evaluateAtFraction(
                        fraction = raw,
                        durationMs = spatialDurationMs,
                        stiffness = cfg.closeSpatialStiffness,
                        dampingRatio = cfg.closeSpatialDamping,
                    )
                } else {
                    closeBezierInterpolator.getInterpolation(raw)
                }
                val effectsP = if (isSpring) {
                    SpringPhysics.evaluateAtFraction(
                        fraction = raw,
                        durationMs = effectsDurationMs,
                        stiffness = effectsStiffness,
                        dampingRatio = 1.0f,
                    )
                } else {
                    val scaledT = (raw * effectsSpeed).coerceIn(0f, 1f)
                    effectsDecelInterpolator.getInterpolation(scaledT)
                }

                // 1) Workspace / Hotseat / Drawer spring back to 1.0f.
                val curScale = fromScale + (1f - fromScale) * spatialP
                if (isInAllApps) {
                    appsView.scaleX = curScale
                    appsView.scaleY = curScale
                } else {
                    wsScaleProp.setValue(workspace, curScale)
                    hsScaleProp.setValue(hotseat, curScale)
                }

                // 2) Scrim dim fade-out & optional ghost card shrink landing into originating icon.
                val dimAlpha = dimMax * (1f - effectsP)
                if (hasOverlay) {
                    val p = spatialP.coerceIn(0f, 1.05f)
                    val curLeft = startRectF.left + (targetRectF.left - startRectF.left) * p
                    val curTop = startRectF.top + (targetRectF.top - startRectF.top) * p
                    val curRight = startRectF.right + (targetRectF.right - startRectF.right) * p
                    val curBottom = startRectF.bottom + (targetRectF.bottom - startRectF.bottom) * p
                    val curCorner = windowCornerRadius +
                        (cachedIconCornerRadius - windowCornerRadius) * p.coerceIn(0f, 1f)

                    val fadeOutP = ((raw - 0.62f) / 0.38f).coerceIn(0f, 1f)
                    val cardAlpha = (1f - fadeOutP * fadeOutP) * (1f - effectsP * 0.25f)
                    val logoScale = (1.35f - 0.35f * p).coerceAtLeast(0.85f)
                    val logoAlpha = (0.35f + 0.65f * effectsP) * (1f - fadeOutP * 0.7f)

                    overlayHost.updateCardFrame(
                        left = curLeft,
                        top = curTop,
                        right = curRight,
                        bottom = curBottom,
                        cornerRadius = curCorner,
                        cardAlpha = cardAlpha,
                        logoScale = logoScale,
                        logoAlpha = logoAlpha,
                        dimAlpha = dimAlpha,
                    )
                } else if (dimMax > 0f) {
                    overlayHost.updateDimOnly(dragLayer.width, dragLayer.height, dimAlpha)
                }
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (activeAnimator === animation) {
                            activeAnimator = null
                        }
                        restoreSourceViewVisibility()
                        overlayHost.detachAndClear()
                        restoreLauncherTransforms()
                    }

                    override fun onAnimationCancel(animation: Animator) {
                        if (activeAnimator === animation) {
                            activeAnimator = null
                        }
                        restoreSourceViewVisibility()
                        overlayHost.detachAndClear()
                        restoreLauncherTransforms()
                    }
                },
            )
        }

        activeAnimator = returnAnimator
        returnAnimator.start()
    }

    private fun captureOriginIconState(v: View?, item: ItemInfo?): Boolean {
        cachedComponentName = item?.targetComponent
        sourceViewRef = if (v != null) WeakReference(v) else null

        if (v == null || !v.isAttachedToWindow || v.width <= 0 || v.height <= 0 || v is LauncherAppWidgetHostView) {
            hasCachedLaunchBounds = false
            cachedIconBitmapRef = null
            cachedIconBgColor = 0
            return false
        }

        if (v is BubbleTextView) {
            v.getIconBounds(tempRect)
            Utilities.getBoundsForViewInDragLayer(
                activity.dragLayer,
                v,
                tempRect,
                true,
                null,
                startRectF,
            )
            val bitmapInfo: BitmapInfo? = v.icon?.bitmapInfo
            val bmp = bitmapInfo?.icon
            cachedIconBitmapRef = if (bmp != null && !bmp.isRecycled && bitmapInfo != BitmapInfo.LOW_RES_INFO) {
                WeakReference(bmp)
            } else {
                null
            }
            cachedIconBgColor = bitmapInfo?.color ?: 0
        } else {
            tempRect.set(0, 0, v.width, v.height)
            Utilities.getBoundsForViewInDragLayer(
                activity.dragLayer,
                v,
                tempRect,
                true,
                null,
                startRectF,
            )
            cachedIconBitmapRef = null
            cachedIconBgColor = 0
        }

        if (startRectF.isEmpty) {
            hasCachedLaunchBounds = false
            return false
        }
        cachedIconBoundsDragLayer.set(startRectF)
        cachedIconCornerRadius = max(startRectF.width(), startRectF.height()) * 0.28f
        hasCachedLaunchBounds = true
        return true
    }

    private fun resolveReturnTargetRect(): Boolean {
        if (!hasCachedLaunchBounds || cachedIconBoundsDragLayer.isEmpty) return false
        val src = sourceViewRef?.get()
        if (src != null && src.isAttachedToWindow && src.isShown && src.width > 0 && src.height > 0) {
            if (src is BubbleTextView) {
                src.getIconBounds(tempRect)
            } else {
                tempRect.set(0, 0, src.width, src.height)
            }
            Utilities.getBoundsForViewInDragLayer(
                activity.dragLayer,
                src,
                tempRect,
                true,
                null,
                targetRectF,
            )
            if (!targetRectF.isEmpty) {
                return true
            }
        }
        targetRectF.set(cachedIconBoundsDragLayer)
        return true
    }

    private fun cancelActiveAnimator(restoreTransforms: Boolean) {
        if (isCleaningUp) return
        isCleaningUp = true
        try {
            activeAnimator?.cancel()
            activeAnimator = null
            restoreSourceViewVisibility()
            overlayHost.detachAndClear()
            if (restoreTransforms) {
                restoreLauncherTransforms()
            }
        } finally {
            isCleaningUp = false
        }
    }

    private fun restoreSourceViewVisibility() {
        val hidden = hiddenSourceViewRef?.get()
        hiddenSourceViewRef = null
        if (hidden != null && hidden.visibility != View.VISIBLE) {
            hidden.visibility = View.VISIBLE
        }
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
    }
}
