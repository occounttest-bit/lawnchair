package app.lawnchair.qsb

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import app.lawnchair.theme.blur.GlassDrawable
import app.lawnchair.theme.color.tokens.ColorTokens
import com.android.launcher3.R
import kotlin.math.roundToInt

/**
 * Lightweight native Android View QSB pill used by [LawnQsbLayout] and [AllAppsSearchInput]
 * in place of ComposeView to eliminate Compose runtime RAM overhead in the resident launcher.
 */
class NativeQsbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    data class IconConfig(
        @DrawableRes val resId: Int,
        val themed: Boolean,
        val method: ThemingMethod,
        val contentDescription: CharSequence? = null,
        val onClick: (() -> Unit)? = null,
    )

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val startIconView = createIconImageView()
    private val spacer = View(context)
    private val endGroup = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val micView = createIconImageView()
    private val lensView = createIconImageView()
    private val clearView = createIconImageView()

    private val iconWidthPx = resources.getDimensionPixelSize(R.dimen.qsb_icon_width)
    private val iconPaddingPx = resources.getDimensionPixelSize(R.dimen.qsb_icon_padding)
    private val lensOverlapMarginPx = -dpToPx(6f)
    private val pillDrawable = GradientDrawable()

    private var currentCornerRadiusPx = 0f
    private var glassBackground: GlassDrawable? = null

    private var lastStartConfig: IconConfig? = null
    private var lastMicConfig: IconConfig? = null
    private var lastLensConfig: IconConfig? = null
    private var lastClearConfig: IconConfig? = null

    init {
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, currentCornerRadiusPx)
            }
        }

        row.addView(startIconView, LinearLayout.LayoutParams(iconWidthPx, LayoutParams.MATCH_PARENT))
        row.addView(spacer, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        endGroup.addView(micView, LinearLayout.LayoutParams(iconWidthPx, LayoutParams.MATCH_PARENT))
        endGroup.addView(lensView, LinearLayout.LayoutParams(iconWidthPx, LayoutParams.MATCH_PARENT))
        endGroup.addView(clearView, LinearLayout.LayoutParams(iconWidthPx, LayoutParams.MATCH_PARENT))
        row.addView(endGroup, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun createIconImageView(): ImageView {
        return ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(iconPaddingPx, iconPaddingPx, iconPaddingPx, iconPaddingPx)
            isVisible = false
            background = createBorderlessIconRipple()
        }
    }

    private fun createBorderlessIconRipple(): RippleDrawable {
        val rippleColor = ColorUtils.setAlphaComponent(
            ColorTokens.ColorAccent.resolveColor(context),
            48,
        )
        return RippleDrawable(ColorStateList.valueOf(rippleColor), null, null)
    }

    private fun updateForegroundRipple(clickable: Boolean) {
        if (clickable) {
            if (foreground == null) {
                val rippleColor = ColorUtils.setAlphaComponent(
                    ColorTokens.ColorAccent.resolveColor(context),
                    36,
                )
                foreground = RippleDrawable(ColorStateList.valueOf(rippleColor), null, null)
            }
        } else {
            foreground = null
        }
    }

    fun bindActions(
        clickablePill: Boolean,
        onPillClick: (() -> Unit)?,
        onPillLongClick: (() -> Unit)?,
        startIcon: IconConfig?,
        micIcon: IconConfig?,
        lensIcon: IconConfig?,
        clearIcon: IconConfig?,
        forceIconRefresh: Boolean = false,
    ) {
        isClickable = clickablePill && onPillClick != null
        isLongClickable = clickablePill && onPillLongClick != null
        updateForegroundRipple(isClickable)
        if (isClickable) {
            setOnClickListener { onPillClick?.invoke() }
        } else {
            setOnClickListener(null)
        }
        if (isLongClickable) {
            setOnLongClickListener {
                onPillLongClick?.invoke()
                true
            }
        } else {
            setOnLongClickListener(null)
        }

        lastStartConfig = applyIconConfig(startIconView, startIcon, lastStartConfig, 0, forceIconRefresh)
        lastMicConfig = applyIconConfig(micView, micIcon, lastMicConfig, 0, forceIconRefresh)
        val lensMargin = if (micIcon != null) lensOverlapMarginPx else 0
        lastLensConfig = applyIconConfig(lensView, lensIcon, lastLensConfig, lensMargin, forceIconRefresh)
        lastClearConfig = applyIconConfig(clearView, clearIcon, lastClearConfig, 0, forceIconRefresh)
    }

    private fun applyIconConfig(
        imageView: ImageView,
        config: IconConfig?,
        previous: IconConfig?,
        marginStartPx: Int,
        forceIconRefresh: Boolean,
    ): IconConfig? {
        if (config == null) {
            imageView.isVisible = false
            imageView.setImageDrawable(null)
            imageView.setOnClickListener(null)
            imageView.isClickable = false
            return null
        }

        imageView.isVisible = true
        (imageView.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            if (lp.marginStart != marginStartPx) {
                lp.marginStart = marginStartPx
                imageView.layoutParams = lp
            }
        }

        if (forceIconRefresh ||
            previous == null ||
            previous.resId != config.resId ||
            previous.themed != config.themed ||
            previous.method != config.method
        ) {
            imageView.setImageDrawable(
                setThemedIconResource(context, config.resId, config.themed, config.method),
            )
        }

        imageView.contentDescription = config.contentDescription
        val onClick = config.onClick
        if (onClick != null) {
            imageView.isClickable = true
            imageView.setOnClickListener { onClick() }
        } else {
            imageView.setOnClickListener(null)
            imageView.isClickable = false
        }
        return config
    }

    fun updateAppearance(
        backgroundColor: Int,
        cornerRadiusPx: Float,
        strokeColor: Int,
        strokeWidthDp: Float,
        fadeFraction: Float,
        glass: GlassDrawable?,
    ) {
        val clampedFade = fadeFraction.coerceIn(0f, 1f)
        if (currentCornerRadiusPx != cornerRadiusPx) {
            currentCornerRadiusPx = cornerRadiusPx
            invalidateOutline()
        }

        if (glass != null) {
            if (glassBackground !== glass) {
                glassBackground?.release()
                glassBackground = glass
            }
            glass.setColor(backgroundColor)
            glass.cornerRadius = cornerRadiusPx
            glass.setFade(clampedFade)
            if (background !== glass) {
                background = glass
            }
            glass.invalidateSelf()
        } else {
            glassBackground?.release()
            glassBackground = null
            val targetAlpha = (Color.alpha(backgroundColor) * clampedFade).roundToInt().coerceIn(0, 255)
            pillDrawable.setColor(ColorUtils.setAlphaComponent(backgroundColor, targetAlpha))
            pillDrawable.cornerRadius = cornerRadiusPx
            val strokePx = if (strokeWidthDp > 0f) dpToPx(strokeWidthDp) else 0
            if (strokePx > 0) {
                val strokeAlpha = (Color.alpha(strokeColor) * clampedFade).roundToInt().coerceIn(0, 255)
                pillDrawable.setStroke(strokePx, ColorUtils.setAlphaComponent(strokeColor, strokeAlpha))
            } else {
                pillDrawable.setStroke(0, 0)
            }
            if (background !== pillDrawable) {
                background = pillDrawable
            }
            pillDrawable.invalidateSelf()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        glassBackground?.release()
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            resources.displayMetrics,
        ).roundToInt()
    }
}
