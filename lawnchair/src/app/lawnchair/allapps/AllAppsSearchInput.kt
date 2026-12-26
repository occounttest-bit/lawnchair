package app.lawnchair.allapps

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.provider.SearchRecentSuggestions
import android.text.Selection
import android.text.SpannableStringBuilder
import android.text.Spanned.SPAN_POINT_MARK
import android.text.method.TextKeyListener
import android.text.style.ForegroundColorSpan
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.ViewTreeObserver.OnGlobalFocusChangeListener
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.lifecycleScope
import app.lawnchair.launcher
import app.lawnchair.preferences.PreferenceManager
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.qsb.LawnQsbLayout.Companion.getLensIntent
import app.lawnchair.qsb.LawnQsbLayout.Companion.getSearchProvider
import app.lawnchair.qsb.LawnQsbLayout.Companion.getVoiceIntent
import app.lawnchair.qsb.NativeQsbView
import app.lawnchair.qsb.ThemingMethod
import app.lawnchair.qsb.getHotseatQsbCornerRadius
import app.lawnchair.qsb.providers.Google
import app.lawnchair.qsb.providers.PixelSearch
import app.lawnchair.search.LawnchairRecentSuggestionProvider
import app.lawnchair.search.algorithms.LawnchairSearchAlgorithm
import app.lawnchair.theme.blur.BlurTokens
import app.lawnchair.theme.blur.GlassDrawable
import app.lawnchair.theme.color.tokens.ColorTokens
import app.lawnchair.util.repeatOnAttached
import app.lawnchair.wallpaper.WallpaperManagerCompat
import com.android.launcher3.DeviceProfile
import com.android.launcher3.DeviceProfile.OnDeviceProfileChangeListener
import com.android.launcher3.Insettable
import com.android.launcher3.InvariantDeviceProfile.OnIDPChangeListener
import com.android.launcher3.LauncherState
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.allapps.ActivityAllAppsContainerView
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem
import com.android.launcher3.allapps.SearchUiManager
import com.android.launcher3.allapps.search.AllAppsSearchBarController
import com.android.launcher3.search.SearchCallback
import com.android.launcher3.util.Themes
import com.android.systemui.shared.system.BlurUtils
import java.util.Locale
import kotlin.math.max
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class AllAppsSearchInput(context: Context, attrs: AttributeSet?) :
    FrameLayout(context, attrs),
    Insettable,
    OnIDPChangeListener,
    OnDeviceProfileChangeListener,
    SearchUiManager,
    SearchCallback<AdapterItem>,
    AllAppsStore.OnUpdateListener,
    ViewTreeObserver.OnGlobalLayoutListener {

    private lateinit var hint: TextView
    private lateinit var input: FallbackSearchInputView
    private lateinit var qsbShell: app.lawnchair.qsb.NativeQsbView

    private val qsbMarginTopAdjusting = resources.getDimensionPixelSize(R.dimen.qsb_margin_top_adjusting)
    private val allAppsSearchVerticalOffset = resources.getDimensionPixelSize(R.dimen.all_apps_search_vertical_offset)

    private val launcher = context.launcher
    private val searchBarController = AllAppsSearchBarController()
    private val searchQueryBuilder = SpannableStringBuilder().apply {
        Selection.setSelection(this, 0)
    }

    private lateinit var apps: LawnchairAlphabeticalAppsList<*>
    private lateinit var appsView: ActivityAllAppsContainerView<*>
    private var searchAlgorithm: LawnchairSearchAlgorithm? = null

    private var isDirectFocus = false
    private var focusedResultTitle = ""
    private var canShowHint = false
    private var queryEmpty = true

    private var bgAlphaState = 1f
    private var focusFadeFraction = 1f
    private val supportBlur = BlurUtils.supportsBlursOnWindows()
    private var qsbGlassBackground: GlassDrawable? = null
    private val focusFadeAnimator = ValueAnimator.ofFloat(1f, 1f).apply {
        duration = 200L
        interpolator = DecelerateInterpolator()
        addUpdateListener { va ->
            focusFadeFraction = va.animatedValue as Float
            refreshQsbAppearance()
        }
    }
    private val bgAlphaAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 300
        interpolator = DecelerateInterpolator()
    }
    private var bgVisible = true
    private var bgAlpha = 1f
    private val suggestionsRecent = SearchRecentSuggestions(launcher, LawnchairRecentSuggestionProvider.AUTHORITY, LawnchairRecentSuggestionProvider.MODE)
    private val prefs = PreferenceManager.getInstance(launcher)
    private val prefs2 = PreferenceManager2.getInstance(launcher)

    private var initialPaddingLeft: Int = 0
    private var initialPaddingRight: Int = 0
    private var paddingAnimator: ValueAnimator? = null
    private var hideSearchBar = false

    private val wallpaperColorListener = object : WallpaperManagerCompat.OnColorsChangedListener {
        override fun onColorsChanged() {
            refreshNativeQsb(forceIconRefresh = true)
        }
    }

    override fun onFinishInflate() {
        super.onFinishInflate()

        setupPadding()
        bgAlphaAnimator.addUpdateListener { updateBgAlpha() }

        hint = ViewCompat.requireViewById(this, R.id.hint)

        input = ViewCompat.requireViewById(this, R.id.input)

        qsbShell = ViewCompat.requireViewById(this, R.id.qsb_shell)
        setupNativeQsbShell()

        // Activate zero search on tap
        @SuppressLint("ClickableViewAccessibility")
        input.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN && !input.hasFocus()) {
                setDirectFocus(true)
            }
            false
        }

        input.onFocusChangeListener = { _, hasFocus ->
            if (hasFocus) {
                if (prefs2.searchAlgorithm.firstCached() != LawnchairSearchAlgorithm.APP_SEARCH) {
                    input.setHint(R.string.all_apps_device_search_hint)
                } else {
                    input.setHint(R.string.all_apps_search_bar_hint)
                }

                if (isDirectFocus) {
                    if (input.text.toString().isEmpty()) {
                        searchAlgorithm?.doZeroStateSearch(this)
                    }
                    setDirectFocus(false)
                    postShowKeyboard()
                }

                setBackgroundVisibility(false, 0f)
                animateHintVisibility(true)
                animatePadding(initialPaddingLeft / 2, initialPaddingRight / 2)
            } else {
                setBackgroundVisibility(true, 1f)
                animateHintVisibility(false)
                if (prefs.searchResulRecentSuggestion.get()) {
                    val query = editText.text.toString()
                    suggestionsRecent.saveRecentQuery(query, null)
                }

                if (input.text.isNullOrEmpty()) {
                    animatePadding(initialPaddingLeft, initialPaddingRight)
                }
                focusedResultTitle = ""
                input.setHint("")
                hint.text = ""
            }

            if (::appsView.isInitialized) {
                appsView.mSearchRecyclerView.invalidate()
            }
        }

        input.addTextChangedListener(
            beforeTextChanged = { _, _, _, _ ->
                hint.isInvisible = true
            },
            afterTextChanged = {
                updateHint()
                if (input.text.isNullOrEmpty() && input.hasFocus() && !input.isResetting) {
                    searchAlgorithm?.doZeroStateSearch(this)
                }
                if (input.text.toString() == "/lawnchairdebug") {
                    val enableDebugMenu = prefs.enableDebugMenu
                    enableDebugMenu.set(!enableDebugMenu.get())
                    launcher.stateManager.goToState(LauncherState.NORMAL)
                }

                val isEmpty = it.isNullOrEmpty()
                if (isEmpty && !input.hasFocus()) {
                    animatePadding(initialPaddingLeft, initialPaddingRight)
                }
                if (queryEmpty != isEmpty) {
                    queryEmpty = isEmpty
                    refreshNativeQsb()
                    animateFocusFade()
                }
            },
        )

        hideSearchBar = prefs2.hideAppDrawerSearchBar.firstCached()
        if (hideSearchBar) {
            // GONE so top margin/height do not reserve empty space above the app list.
            isGone = true
            layoutParams.height = 0
        }
    }

    private fun setupPadding() {
        launcher.deviceProfile.let { dp ->
            val padding = dp.getAllAppsIconStartMargin(context)
            initialPaddingLeft = padding
            initialPaddingRight = padding
            // Keep the narrower padding of an active search (see the focus and text listeners)
            paddingAnimator?.cancel()
            val isSearchActive = ::input.isInitialized && (input.hasFocus() || !input.text.isNullOrEmpty())
            val currentPadding = if (isSearchActive) padding / 2 else padding
            setPadding(currentPadding, paddingTop, currentPadding, paddingBottom)
        }
    }

    private fun animateHintVisibility(visible: Boolean) {
        val targetAlpha = if (visible) 1f else 0f
        val duration = if (visible) 300L else 200L

        if (visible) {
            hint.alpha = 0f
            hint.isVisible = true
        }

        hint.animate()
            .alpha(targetAlpha)
            .setDuration(duration)
            .setInterpolator(FastOutSlowInInterpolator())
            .withEndAction {
                if (!visible) hint.isVisible = false
            }
            .start()
    }

    private fun animatePadding(newPaddingLeft: Int, newPaddingRight: Int) {
        val currentPaddingLeft = paddingLeft
        val currentPaddingRight = paddingRight

        paddingAnimator?.cancel()
        paddingAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { animation ->
                val fraction = animation.animatedFraction
                val leftPadding = currentPaddingLeft + (newPaddingLeft - currentPaddingLeft) * fraction
                val rightPadding = currentPaddingRight + (newPaddingRight - currentPaddingRight) * fraction
                setPadding(leftPadding.toInt(), paddingTop, rightPadding.toInt(), paddingBottom)
            }
            start()
        }
    }

    override fun setFocusedResultTitle(title: CharSequence?, sub: CharSequence?, showArrow: Boolean) {
        focusedResultTitle = title?.toString().orEmpty()
        updateHint()
    }

    override fun refreshResults() {
        onAppsUpdated()
    }

    private fun updateHint() {
        val inputString = input.text.toString()
        val inputLowerCase = inputString.lowercase(Locale.getDefault())
        val focusedLowerCase = focusedResultTitle.lowercase(Locale.getDefault())
        if (canShowHint &&
            inputLowerCase.isNotEmpty() &&
            focusedLowerCase.isNotEmpty() &&
            focusedLowerCase.matches(Regex("^[\\x00-\\x7F]*$")) &&
            focusedLowerCase.startsWith(inputLowerCase)
        ) {
            val hintColor = Themes.getAttrColor(context, android.R.attr.textColorTertiary)
            val hintText = SpannableStringBuilder(inputString)
                .append(focusedLowerCase.substring(inputLowerCase.length))
            hintText.setSpan(ForegroundColorSpan(Color.TRANSPARENT), 0, inputLowerCase.length, SPAN_POINT_MARK)
            hintText.setSpan(ForegroundColorSpan(hintColor), inputLowerCase.length, hintText.length, SPAN_POINT_MARK)
            hint.text = hintText
            hint.isVisible = true
        }
    }

    override fun onGlobalLayout() {
        canShowHint = input.layout?.getEllipsisCount(0) == 0
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        launcher.deviceProfile.inv.addOnChangeListener(this)
        launcher.addOnDeviceProfileChangeListener(this)
        if (::appsView.isInitialized) {
            appsView.appsStore?.addUpdateListener(this)
        }
        input.viewTreeObserver.addOnGlobalLayoutListener(this)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        launcher.deviceProfile.inv.removeOnChangeListener(this)
        launcher.removeOnDeviceProfileChangeListener(this)
        if (::appsView.isInitialized) {
            appsView.appsStore?.removeUpdateListener(this)
        }
        input.viewTreeObserver.removeOnGlobalLayoutListener(this)
        setDirectFocus(false)
    }

    override fun onAppsUpdated() {
        searchBarController.refreshSearchResult()
    }

    override fun initializeSearch(appsView: ActivityAllAppsContainerView<*>) {
        apps = appsView.searchResultList as LawnchairAlphabeticalAppsList<*>
        this.appsView = appsView
        val algorithm = LawnchairSearchAlgorithm.create(context)
        this.searchAlgorithm = algorithm
        searchBarController.initialize(
            algorithm,
            input,
            launcher,
            this,
        )
        input.initialize(appsView)
    }

    override fun resetSearch() {
        searchBarController.reset()
    }

    override fun setDirectFocus(directFocus: Boolean) {
        isDirectFocus = directFocus
    }

    /**
     * Posts IME show until after focus/layout settle so InputMethodManager has bound [input].
     */
    private fun postShowKeyboard() {
        input.post {
            if (input.hasFocus()) {
                input.showKeyboard()
            }
        }
    }

    override fun preDispatchKeyEvent(event: KeyEvent) {
        // Determine if the key event was actual text, if so, focus the search bar and then dispatch
        // the key normally so that it can process this key event
        if (!searchBarController.isSearchFieldFocused && event.action == KeyEvent.ACTION_DOWN) {
            val unicodeChar = event.unicodeChar
            val isKeyNotWhitespace = unicodeChar > 0 &&
                !Character.isWhitespace(unicodeChar) &&
                !Character.isSpaceChar(unicodeChar)
            if (isKeyNotWhitespace) {
                val gotKey = TextKeyListener.getInstance().onKeyDown(input, searchQueryBuilder, event.keyCode, event)
                if (gotKey && searchQueryBuilder.isNotEmpty()) {
                    searchBarController.focusSearchField()
                }
            }
        }
    }

    override fun onSearchResult(query: String, items: ArrayList<AdapterItem>?) {
        if (items != null) {
            apps.setSearchResults(items)
            notifyResultChanged()
            appsView.setSearchResults(items)
        }
    }

    override fun clearSearchResult() {
        if (apps.setSearchResults(null)) {
            notifyResultChanged()
        }

        // Clear the search query
        searchQueryBuilder.clear()
        searchQueryBuilder.clearSpans()
        Selection.setSelection(searchQueryBuilder, 0)
        appsView.onClearSearchResult()
        appsView.floatingHeaderView?.setFloatingRowsCollapsed(false)
    }

    private fun notifyResultChanged() {
        appsView.mSearchRecyclerView.onSearchResultsChanged()
    }

    override fun setInsets(insets: Rect) {
        (layoutParams as MarginLayoutParams).apply {
            topMargin = when {
                hideSearchBar -> 0

                // Sheet mode already pads the container with status-bar insets; only clear the
                // drag handle. Re-applying insets.top here created the large empty band under it.
                launcher.deviceProfile.shouldShowAllAppsOnSheet() ->
                    resources.getDimensionPixelSize(R.dimen.bottom_sheet_handle_area_height)

                else -> max(-allAppsSearchVerticalOffset, insets.top - qsbMarginTopAdjusting)
            }
        }
        requestLayout()
    }

    override fun getEditText() = input

    override fun setBackgroundVisibility(visible: Boolean, maxAlpha: Float) {
        if (bgVisible != visible) {
            bgVisible = visible
            bgAlpha = maxAlpha
            if (visible) {
                bgAlphaAnimator.start()
            } else {
                bgAlphaAnimator.reverse()
            }
        } else if (bgAlpha != maxAlpha && !bgAlphaAnimator.isRunning && visible) {
            bgAlpha = maxAlpha
            bgAlphaAnimator.setCurrentFraction(maxAlpha)
            updateBgAlpha()
        }
    }

    override fun getBackgroundVisibility(): Boolean {
        return bgVisible
    }

    private fun updateBgAlpha() {
        val fraction = bgAlphaAnimator.animatedFraction
        bgAlphaState = Utilities.mapRange(fraction, 0f, bgAlpha)
        refreshQsbAppearance()
    }

    private fun setupNativeQsbShell() {
        val focusListener = OnGlobalFocusChangeListener { _, _ ->
            animateFocusFade()
        }
        qsbShell.addOnAttachStateChangeListener(
            object : OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    WallpaperManagerCompat.INSTANCE.get(context).addOnChangeListener(wallpaperColorListener)
                    val observer = input.viewTreeObserver
                    if (observer.isAlive) {
                        observer.addOnGlobalFocusChangeListener(focusListener)
                    }
                    refreshNativeQsb(forceIconRefresh = true)
                    animateFocusFade(immediate = true)
                    requestLayout()
                }

                override fun onViewDetachedFromWindow(v: View) {
                    WallpaperManagerCompat.INSTANCE.get(context).removeOnChangeListener(wallpaperColorListener)
                    val observer = input.viewTreeObserver
                    if (observer.isAlive) {
                        observer.removeOnGlobalFocusChangeListener(focusListener)
                    }
                    qsbGlassBackground?.release()
                    qsbGlassBackground = null
                }
            },
        )

        refreshNativeQsb(forceIconRefresh = true)
        animateFocusFade(immediate = true)

        repeatOnAttached {
            launch {
                prefs2.hotseatQsbProvider.get().drop(1).collect { refreshNativeQsb(forceIconRefresh = true) }
            }
            launch {
                prefs2.themedHotseatQsb.get().drop(1).collect { refreshNativeQsb(forceIconRefresh = true) }
            }
            launch {
                prefs2.matchHotseatQsbStyle.get().drop(1).collect { refreshNativeQsb(forceIconRefresh = true) }
            }
        }
    }

    private fun animateFocusFade(immediate: Boolean = false) {
        val target = if (input.hasFocus() || !queryEmpty) 0f else 1f
        if (immediate) {
            focusFadeAnimator.cancel()
            focusFadeFraction = target
            refreshQsbAppearance()
            return
        }
        focusFadeAnimator.cancel()
        if (focusFadeFraction != target) {
            focusFadeAnimator.setFloatValues(focusFadeFraction, target)
            focusFadeAnimator.start()
        }
    }

    private fun refreshNativeQsb(forceIconRefresh: Boolean = false) {
        if (!::qsbShell.isInitialized) return
        val searchProviderPref = prefs2.hotseatQsbProvider.firstCached()
        val searchProvider = getSearchProvider(context, searchProviderPref)
        val themedQsb = prefs2.themedHotseatQsb.firstCached()
        val shouldShowIcons = prefs2.matchHotseatQsbStyle.firstCached()
        val supportsLens = searchProvider == Google || searchProvider == PixelSearch
        val voiceIntent = getVoiceIntent(searchProvider, context)
        val lensIntent = if (supportsLens) getLensIntent(context) else null

        val providerIconRes = if (themedQsb) searchProvider.themedIcon else searchProvider.icon
        val startResId = if (shouldShowIcons) providerIconRes else R.drawable.ic_qsb_search
        val startIcon = NativeQsbView.IconConfig(
            resId = startResId,
            themed = themedQsb || startResId == R.drawable.ic_qsb_search,
            method = if (shouldShowIcons) searchProvider.themingMethod else ThemingMethod.TINT,
            contentDescription = context.getString(R.string.label_search),
            onClick = if (shouldShowIcons) {
                {
                    val launcher = context.launcher
                    launcher.lifecycleScope.launch {
                        searchProvider.launch(launcher)
                    }
                }
            } else {
                {
                    if (input.text.isNullOrEmpty()) {
                        searchAlgorithm?.doZeroStateSearch(this@AllAppsSearchInput)
                    }
                    input.requestFocus()
                    postShowKeyboard()
                }
            },
        )
        val isGoogleProvider = searchProvider == Google || searchProvider == PixelSearch
        val micIcon = if (queryEmpty && voiceIntent != null) {
            NativeQsbView.IconConfig(
                resId = if (isGoogleProvider) R.drawable.ic_mic_color else R.drawable.ic_mic_flat,
                themed = themedQsb,
                method = if (isGoogleProvider) ThemingMethod.THEME_BY_LAYER_ID else ThemingMethod.TINT,
                contentDescription = context.getString(R.string.label_voice_search),
                onClick = { runCatching { context.startActivity(voiceIntent) } },
            )
        } else {
            null
        }
        val lensIcon = if (queryEmpty && lensIntent != null) {
            NativeQsbView.IconConfig(
                resId = R.drawable.ic_lens_color,
                themed = themedQsb,
                method = ThemingMethod.THEME_BY_LAYER_ID,
                contentDescription = context.getString(R.string.label_lens),
                onClick = { runCatching { context.startActivity(lensIntent) } },
            )
        } else {
            null
        }
        val clearIcon = if (!queryEmpty) {
            NativeQsbView.IconConfig(
                resId = R.drawable.ic_remove_no_shadow,
                themed = true,
                method = ThemingMethod.TINT,
                contentDescription = context.getString(R.string.search_input_action_clear_results),
                onClick = {
                    input.reset()
                    searchAlgorithm?.doZeroStateSearch(this@AllAppsSearchInput)
                    updateHint()
                },
            )
        } else {
            null
        }

        qsbShell.bindActions(
            clickablePill = false,
            onPillClick = null,
            onPillLongClick = null,
            startIcon = startIcon,
            micIcon = micIcon,
            lensIcon = lensIcon,
            clearIcon = clearIcon,
            forceIconRefresh = forceIconRefresh,
        )
        refreshQsbAppearance()
    }

    private fun refreshQsbAppearance() {
        if (!::qsbShell.isInitialized) return
        val backgroundColor = if (supportBlur) {
            ColorTokens.SearchboxHighlightBlur.resolveColor(context)
        } else {
            ColorTokens.SearchboxHighlight.resolveColor(context)
        }
        val cornerRadiusPx = getHotseatQsbCornerRadius(context, 1f)
        val glass = qsbGlassBackground ?: (BlurTokens.SearchBarBackground.resolve(context) as? GlassDrawable)?.also {
            qsbGlassBackground = it
        }
        val fadeFraction = (focusFadeFraction * bgAlphaState).coerceIn(0f, 1f)
        qsbShell.updateAppearance(
            backgroundColor = backgroundColor,
            cornerRadiusPx = cornerRadiusPx,
            strokeColor = Color.TRANSPARENT,
            strokeWidthDp = 0f,
            fadeFraction = fadeFraction,
            glass = glass,
        )
    }

    override fun onDeviceProfileChanged(dp: DeviceProfile) {
        // LC-Note: The paddings follow the device profile, which also changes without an IDP
        // change, e.g. on rotation or when a foldable is folded or unfolded.
        setupPadding()
        requestLayout()
    }

    override fun onIdpChanged(modelPropertiesChanged: Boolean) {
        setupPadding()
        invalidate()
        requestLayout()
    }
}
