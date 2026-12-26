package app.lawnchair.qsb

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import androidx.lifecycle.lifecycleScope
import app.lawnchair.LawnchairLauncher
import app.lawnchair.animateToAllApps
import app.lawnchair.launcher
import app.lawnchair.preferences.PreferenceManager
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.qsb.providers.AppSearch
import app.lawnchair.qsb.providers.Google
import app.lawnchair.qsb.providers.PixelSearch
import app.lawnchair.qsb.providers.QsbSearchProvider
import app.lawnchair.theme.blur.BlurTokens
import app.lawnchair.theme.blur.GlassDrawable
import app.lawnchair.ui.preferences.PreferenceActivity
import app.lawnchair.ui.preferences.navigation.Search
import app.lawnchair.util.repeatOnAttached
import app.lawnchair.wallpaper.WallpaperManagerCompat
import com.android.launcher3.BaseActivity
import com.android.launcher3.DeviceProfile
import com.android.launcher3.R
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.OptionsPopupView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class LawnQsbLayout(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {

    private val activity: ActivityContext = ActivityContext.lookupContext<BaseActivity>(context)
    private val qsbView = NativeQsbView(context)
    private val prefs = PreferenceManager.getInstance(context)
    private lateinit var preferenceManager2: PreferenceManager2
    private lateinit var searchProvider: QsbSearchProvider
    private var glassBackground: GlassDrawable? = null

    private val wallpaperColorListener = object : WallpaperManagerCompat.OnColorsChangedListener {
        override fun onColorsChanged() {
            refreshQsb(forceIconRefresh = true)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onFinishInflate() {
        super.onFinishInflate()

        preferenceManager2 = PreferenceManager2.getInstance(context)
        searchProvider = getSearchProvider(context, preferenceManager2)

        qsbView.addOnAttachStateChangeListener(
            object : OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    WallpaperManagerCompat.INSTANCE.get(context).addOnChangeListener(wallpaperColorListener)
                    refreshQsb(forceIconRefresh = true)
                    requestLayout()
                }

                override fun onViewDetachedFromWindow(v: View) {
                    WallpaperManagerCompat.INSTANCE.get(context).removeOnChangeListener(wallpaperColorListener)
                    glassBackground?.release()
                    glassBackground = null
                }
            },
        )

        addView(
            qsbView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )

        refreshQsb(forceIconRefresh = true)

        repeatOnAttached {
            launch {
                preferenceManager2.hotseatQsbProvider.get().drop(1).collect { refreshQsb(forceIconRefresh = true) }
            }
            launch {
                preferenceManager2.themedHotseatQsb.get().drop(1).collect { refreshQsb(forceIconRefresh = true) }
            }
            launch {
                preferenceManager2.strokeColorStyle.get().drop(1).collect { refreshQsb() }
            }
            if (searchProvider == Google) {
                val forceWebsite = preferenceManager2.hotseatQsbForceWebsite.get()
                forceWebsite
                    .flatMapLatest {
                        if (it) Google.getSearchIntent(context) else flowOf(null)
                    }
                    .collect()
            }
        }
    }

    private fun refreshQsb(forceIconRefresh: Boolean = false) {
        if (!::preferenceManager2.isInitialized) return
        val searchProviderPref = preferenceManager2.hotseatQsbProvider.firstCached()
        searchProvider = getSearchProvider(context, searchProviderPref)
        val themed = preferenceManager2.themedHotseatQsb.firstCached()
        val supportsLens = searchProvider == Google || searchProvider == PixelSearch
        val voiceIntent = getVoiceIntent(searchProvider, context)
        val lensIntent = if (supportsLens) getLensIntent(context) else null

        val iconRes = if (themed) searchProvider.themedIcon else searchProvider.icon
        val startIcon = NativeQsbView.IconConfig(
            resId = iconRes,
            themed = themed || iconRes == R.drawable.ic_qsb_search,
            method = searchProvider.themingMethod,
            contentDescription = context.getString(R.string.label_search),
        )
        val isGoogleProvider = searchProvider == Google || searchProvider == PixelSearch
        val micIcon = if (voiceIntent != null) {
            NativeQsbView.IconConfig(
                resId = if (isGoogleProvider) R.drawable.ic_mic_color else R.drawable.ic_mic_flat,
                themed = themed,
                method = if (isGoogleProvider) ThemingMethod.THEME_BY_LAYER_ID else ThemingMethod.TINT,
                contentDescription = context.getString(R.string.label_voice_search),
                onClick = { runCatching { context.startActivity(voiceIntent) } },
            )
        } else {
            null
        }
        val lensIcon = if (lensIntent != null) {
            NativeQsbView.IconConfig(
                resId = R.drawable.ic_lens_color,
                themed = themed,
                method = ThemingMethod.THEME_BY_LAYER_ID,
                contentDescription = context.getString(R.string.label_lens),
                onClick = { runCatching { context.startActivity(lensIntent) } },
            )
        } else {
            null
        }

        val glass = glassBackground ?: (BlurTokens.SearchBarBackground.resolve(context) as? GlassDrawable)?.also {
            glassBackground = it
        }
        val qsbBackgroundColor = getHotseatBackgroundColor(context, themed)
        val qsbAlpha = prefs.hotseatQsbAlpha.get().coerceIn(0, 100)
        val cornerRadiusPx = getHotseatQsbCornerRadius(context, prefs.hotseatQsbCornerRadius.get())
        val strokeColor = preferenceManager2.strokeColorStyle.firstCached()
            .colorPreferenceEntry.lightColor.invoke(context)
        val strokeWidthDp = prefs.hotseatQsbStrokeWidth.get()

        qsbView.bindActions(
            clickablePill = true,
            onPillClick = {
                val launcher = context.launcher
                launcher.lifecycleScope.launch {
                    if (preferenceManager2.matchHotseatQsbStyle.firstCached()) {
                        val searchUiManager = launcher.appsView.searchUiManager
                        searchUiManager.setDirectFocus(true)
                        searchUiManager.editText?.showKeyboard()
                        launcher.animateToAllApps()
                    } else {
                        searchProvider.launch(launcher)
                    }
                }
            },
            onPillLongClick = ::openOptions,
            startIcon = startIcon,
            micIcon = micIcon,
            lensIcon = lensIcon,
            clearIcon = null,
            forceIconRefresh = forceIconRefresh,
        )
        val effectiveBgColor = ColorUtils.setAlphaComponent(
            qsbBackgroundColor,
            (Color.alpha(qsbBackgroundColor) * qsbAlpha / 100f).toInt().coerceIn(0, 255),
        )
        qsbView.updateAppearance(
            backgroundColor = effectiveBgColor,
            cornerRadiusPx = cornerRadiusPx,
            strokeColor = strokeColor,
            strokeWidthDp = strokeWidthDp,
            fadeFraction = 1f,
            glass = glass,
        )
    }

    private fun openOptions() {
        val launcher = context.launcher
        val pos = Rect()
        launcher.dragLayer.getDescendantRectRelativeToSelf(qsbView, pos)
        OptionsPopupView.show<LawnchairLauncher>(launcher, RectF(pos), listOf(getCustomizeOption()), true)
    }

    private fun getCustomizeOption() = OptionsPopupView.OptionItem(
        context,
        R.string.action_customize,
        R.drawable.ic_setting,
        StatsLogManager.LauncherEvent.IGNORE,
    ) {
        context.startActivity(PreferenceActivity.createIntent(context, Search()))
        true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val dp = activity.deviceProfile
        // Unlike Phone, for Foldable/Tablet we let the original onMeasure do that instead since it
        // matched what we need. It perfectly fit the QSB with the grid.
        if (!dp.deviceProperties.isPhone) {
            if (!qsbView.isAttachedToWindow) {
                setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
                return
            }

            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }

        val requestedWidth = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val cellWidth = DeviceProfile.calculateCellWidth(
            requestedWidth,
            dp.cellLayoutBorderSpacePx.x,
            dp.numShownHotseatIcons,
        )
        val iconSize = (dp.iconSizePx * 0.92f).toInt()
        val widthReduction = cellWidth - iconSize
        val width = requestedWidth - widthReduction
        setMeasuredDimension(width, height)

        if (!qsbView.isAttachedToWindow) {
            // Ignore to prevent crash on preview contexts
            return
        }

        children.forEach { child ->
            measureChildWithMargins(child, widthMeasureSpec, widthReduction, heightMeasureSpec, 0)
        }
    }

    companion object {
        private const val LENS_PACKAGE = "com.google.ar.lens"
        private const val LENS_ACTIVITY = "com.google.vr.apps.ornament.app.lens.LensLauncherActivity"

        fun getVoiceIntent(
            provider: QsbSearchProvider,
            context: Context,
        ): Intent? {
            val intent = if (provider.supportVoiceIntent) provider.createVoiceIntent() else null

            return if (intent == null || !resolveIntent(context, intent)) {
                null
            } else {
                intent
            }
        }

        fun getLensIntent(context: Context): Intent? {
            val lensIntent = Intent.makeMainActivity(ComponentName(LENS_PACKAGE, LENS_ACTIVITY))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            if (context.packageManager.resolveActivity(lensIntent, 0) == null) return null

            return lensIntent
        }

        fun getSearchProvider(
            context: Context,
            provider: QsbSearchProvider,
        ): QsbSearchProvider {
            return if (provider == AppSearch ||
                resolveIntent(context, provider.createSearchIntent()) ||
                resolveIntent(context, provider.createWebsiteIntent())
            ) {
                provider
            } else {
                AppSearch
            }
        }

        fun getSearchProvider(
            context: Context,
            preferenceManager: PreferenceManager2,
        ): QsbSearchProvider {
            return getSearchProvider(context, preferenceManager.hotseatQsbProvider.firstCached())
        }

        fun resolveIntent(context: Context, intent: Intent): Boolean = context.packageManager.resolveActivity(intent, 0) != null
    }
}
