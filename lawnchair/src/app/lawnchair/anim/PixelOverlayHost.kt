package app.lawnchair.anim

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import app.lawnchair.theme.color.tokens.ColorTokens
import com.android.launcher3.DragSource
import com.android.launcher3.Launcher
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.views.BaseDragLayer
import kotlin.math.roundToInt

/**
 * Owns pre-allocated, strictly recycled pure-View overlays hosted inside [DragLayer] for
 * zero-allocation app opening and closing transitions on API 26+.
 *
 * All frame updates mutate GPU-composited properties (`alpha`, `translationX/Y`, `scaleX/Y`)
 * and hardware [Outline.setRoundRect] backed by pre-allocated primitives—no `Paint`, `Path`,
 * `Rect`, or `Bitmap` instances are ever allocated during animation frames.
 */
class PixelOverlayHost(private val launcher: Launcher) {

    private class ScrimDimView(context: Context) : View(context) {
        override fun hasOverlappingRendering(): Boolean = false
    }

    private class MorphCardView(context: Context) : FrameLayout(context) {
        override fun hasOverlappingRendering(): Boolean = false
    }

    private val dimView = ScrimDimView(launcher).apply {
        setBackgroundColor(Color.BLACK)
        alpha = 0f
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val cardBackground = Color.TRANSPARENT.toDrawable()
    private val outlineRect = Rect()
    private var currentCornerRadius = 0f

    private val logoView = ImageView(launcher).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val cardView = MorphCardView(launcher).apply {
        background = cardBackground
        clipChildren = false
        clipToPadding = false
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (outlineRect.isEmpty) {
                    outline.setRect(0, 0, 0, 0)
                } else {
                    outline.setRoundRect(outlineRect, currentCornerRadius)
                }
            }
        }
        clipToOutline = true
    }

    private val dimLp = BaseDragLayer.LayoutParams(
        BaseDragLayer.LayoutParams.MATCH_PARENT,
        BaseDragLayer.LayoutParams.MATCH_PARENT,
    )

    private val cardLp = BaseDragLayer.LayoutParams(
        BaseDragLayer.LayoutParams.MATCH_PARENT,
        BaseDragLayer.LayoutParams.MATCH_PARENT,
    )

    private val logoLp = FrameLayout.LayoutParams(0, 0, Gravity.TOP or Gravity.START)

    private var cachedSurfaceColor: Int = Color.TRANSPARENT
    private var baseIconSizePx: Int = 0
    private var isAttached: Boolean = false
    private var hasVisibleLogo: Boolean = false

    init {
        cardView.addView(logoView, logoLp)
        refreshThemeSurfaceColor()
    }

    fun refreshThemeSurfaceColor() {
        cachedSurfaceColor = ColorTokens.Surface.resolveColor(launcher)
    }

    /**
     * Attaches the pre-allocated dim & card overlay views to [DragLayer] once prior to
     * animator frame 0, laying them out at full container bounds so frame updates never invoke
     * `requestLayout()`.
     */
    fun prepare(
        dragLayerW: Int,
        dragLayerH: Int,
        initialRect: RectF,
        initialCornerRadius: Float,
        iconBitmap: Bitmap?,
        iconColor: Int,
        showLogo: Boolean,
        initialDimAlpha: Float,
        initialCardAlpha: Float,
    ): Boolean {
        if (dragLayerW <= 0 || dragLayerH <= 0) return false
        val dragLayer = launcher.dragLayer
        if (cachedSurfaceColor == Color.TRANSPARENT) {
            refreshThemeSurfaceColor()
        }

        val resolvedSurface = resolveSurfaceColor(iconColor)
        cardBackground.color = resolvedSurface

        val iconSide = maxOf(
            initialRect.width().roundToInt(),
            initialRect.height().roundToInt(),
        ).coerceAtLeast(1)
        baseIconSizePx = iconSide
        logoLp.width = iconSide
        logoLp.height = iconSide

        val canBindLogo = showLogo && iconBitmap != null && !iconBitmap.isRecycled
        hasVisibleLogo = canBindLogo
        if (canBindLogo) {
            logoView.setImageBitmap(iconBitmap)
            logoView.visibility = View.VISIBLE
            logoView.alpha = 1f
            logoView.pivotX = iconSide / 2f
            logoView.pivotY = iconSide / 2f
        } else {
            logoView.setImageDrawable(null)
            logoView.visibility = View.GONE
        }

        attachToDragLayerIfNeeded(dragLayer, dragLayerW, dragLayerH)

        dimView.alpha = initialDimAlpha
        dimView.visibility = if (initialDimAlpha > 0f) View.VISIBLE else View.INVISIBLE

        cardView.alpha = initialCardAlpha
        cardView.visibility = View.VISIBLE
        updateCardFrame(
            left = initialRect.left,
            top = initialRect.top,
            right = initialRect.right,
            bottom = initialRect.bottom,
            cornerRadius = initialCornerRadius,
            cardAlpha = initialCardAlpha,
            logoScale = 1f,
            logoAlpha = if (canBindLogo) 1f else 0f,
            dimAlpha = initialDimAlpha,
        )
        return true
    }

    /**
     * Updates dim scrim + expanding/shrinking card outline + centered logo transform using only
     * pre-allocated fields and GPU-composited properties.
     */
    fun updateCardFrame(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        cornerRadius: Float,
        cardAlpha: Float,
        logoScale: Float,
        logoAlpha: Float,
        dimAlpha: Float,
    ) {
        if (!isAttached) return

        val clampedDim = dimAlpha.coerceIn(0f, 1f)
        dimView.alpha = clampedDim
        val desiredDimVisibility = if (clampedDim > 0.002f) View.VISIBLE else View.INVISIBLE
        if (dimView.visibility != desiredDimVisibility) {
            dimView.visibility = desiredDimVisibility
        }

        outlineRect.set(
            left.roundToInt(),
            top.roundToInt(),
            right.roundToInt().coerceAtLeast(left.roundToInt() + 1),
            bottom.roundToInt().coerceAtLeast(top.roundToInt() + 1),
        )
        currentCornerRadius = cornerRadius.coerceAtLeast(0f)
        cardView.alpha = cardAlpha.coerceIn(0f, 1f)
        cardView.invalidateOutline()

        if (hasVisibleLogo) {
            val half = baseIconSizePx / 2f
            val centerX = (left + right) * 0.5f
            val centerY = (top + bottom) * 0.5f
            logoView.translationX = centerX - half
            logoView.translationY = centerY - half
            logoView.scaleX = logoScale
            logoView.scaleY = logoScale
            logoView.alpha = logoAlpha.coerceIn(0f, 1f)
        }
    }

    fun updateDimOnly(dragLayerW: Int, dragLayerH: Int, dimAlpha: Float) {
        val dragLayer = launcher.dragLayer
        if (!isAttached) {
            if (dragLayerW <= 0 || dragLayerH <= 0) return
            hasVisibleLogo = false
            logoView.setImageDrawable(null)
            logoView.visibility = View.GONE
            attachToDragLayerIfNeeded(dragLayer, dragLayerW, dragLayerH)
            cardView.visibility = View.GONE
        }
        val clamped = dimAlpha.coerceIn(0f, 1f)
        dimView.alpha = clamped
        val vis = if (clamped > 0.002f) View.VISIBLE else View.INVISIBLE
        if (dimView.visibility != vis) {
            dimView.visibility = vis
        }
    }

    fun detachAndClear() {
        dimView.alpha = 0f
        dimView.visibility = View.GONE
        cardView.alpha = 0f
        cardView.visibility = View.GONE
        outlineRect.setEmpty()
        currentCornerRadius = 0f
        hasVisibleLogo = false
        logoView.setImageDrawable(null)
        logoView.translationX = 0f
        logoView.translationY = 0f
        logoView.scaleX = 1f
        logoView.scaleY = 1f
        logoView.alpha = 1f

        val dragLayer = launcher.dragLayer
        if (dimView.parent === dragLayer) {
            dragLayer.removeView(dimView)
        }
        if (cardView.parent === dragLayer) {
            dragLayer.removeView(cardView)
        }
        isAttached = false
    }

    private fun attachToDragLayerIfNeeded(dragLayer: DragLayer, w: Int, h: Int) {
        if (dimView.parent !== dragLayer) {
            (dimView.parent as? DragLayer)?.removeView(dimView)
            dragLayer.addView(dimView, dimLp)
        }
        if (cardView.parent !== dragLayer) {
            (cardView.parent as? DragLayer)?.removeView(cardView)
            dragLayer.addView(cardView, cardLp)
        } else {
            cardView.bringToFront()
        }

        // Pre-measure and lay out once at container dimensions to avoid layout passes mid-animation.
        val wSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        if (dimView.width != w || dimView.height != h) {
            dimView.measure(wSpec, hSpec)
            dimView.layout(0, 0, w, h)
        }
        cardView.measure(wSpec, hSpec)
        cardView.layout(0, 0, w, h)
        isAttached = true
    }

    private fun resolveSurfaceColor(iconColor: Int): Int {
        val baseSurface = cachedSurfaceColor
        if (iconColor == 0 || Color.alpha(iconColor) == 0) {
            return baseSurface
        }
        val opaqueIconColor = ColorUtils.setAlphaComponent(iconColor, 0xFF)
        return ColorUtils.blendARGB(baseSurface, opaqueIconColor, 0.14f)
    }

    @Suppress("unused")
    private fun isSourceDragActive(): Boolean = launcher.dragController?.isDragging == true &&
        launcher.workspace is DragSource
}
