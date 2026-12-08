package com.example

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.ByteArrayInputStream
import kotlin.math.roundToInt

class KeyboardBrowserPanel(
    private val context: Context,
    private val clipboardStore: ClipboardStore,
    private val getPalette: () -> KeyboardTheme.Palette,
    private val host: KeyboardFeaturePanels.HostCallbacks
) {

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    }

    enum class SubView {
        SEARCH_HOME,
        WEB_VIEW,
        TABS
    }

    data class BrowserTab(
        val id: Int,
        var url: String = "",
        var title: String = "",
        var originalBeforeTranslateUrl: String = "",
        var scrollY: Int = 0,
        var pendingRestoreScrollY: Int = 0,
        var desktopMode: Boolean = false,
        var searchQueryDraft: String = "",
        var webView: WebView? = null
    )

    val searchBuffer = InlineTextBuffer()
    val webFieldBuffer = InlineTextBuffer()

    var currentSubView: SubView = SubView.SEARCH_HOME
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pal: KeyboardTheme.Palette get() = getPalette()
    private fun dp(v: Int): Int = GboardStyle.dp(context, v)

    private var panelHeightDp: Int = KeyboardPrefs.getBrowserHeightDp(context)
    private var dragStartRawY = 0f
    private var dragStartBodyPx = 0

    private val tabs = mutableListOf(BrowserTab(id = 1))
    private var activeTabIndex: Int = 0
    private var nextTabId: Int = 2
    private var lastNonTabsView: SubView = SubView.SEARCH_HOME
    private var sessionRestoredOnStart: Boolean = false

    private var textZoomPct: Int = BrowserStore.getTextZoomPct(context)
    private var zoomBarVisible: Boolean = false
    private var updatingZoomSeekBar: Boolean = false
    private var menuVisible: Boolean = false

    private var inlineTarget = KeyboardFeaturePanels.InputTarget.HOST_APP
    private var lastSearchEditSig: String = ""
    private var lastLoadedSuggestQuery: String = ""
    private var remoteSuggestions: List<String> = emptyList()

    private var cachedBackChevronIcon: Drawable? = null
    private var cachedHomeIcon: Drawable? = null
    private var cachedRefreshIcon: Drawable? = null
    private var cachedCopyIcon: Drawable? = null
    private var cachedMoreVertIcon: Drawable? = null
    private var cachedNewTabIcon: Drawable? = null
    private var cachedZoomIcon: Drawable? = null
    private var cachedTranslateIcon: Drawable? = null
    private var cachedDesktopIcon: Drawable? = null
    private var cachedResetIcon: Drawable? = null
    private var cachedCheckIcon: Drawable? = null
    private var cachedBrowserIcon: Drawable? = null
    private var cachedTabCountIcon: Drawable? = null
    private var cachedTabCountValue: Int = -1
    private var cachedIconColor: Int = Int.MIN_VALUE

    // Root Views
    private lateinit var rootPanel: LinearLayout
    private lateinit var bodyFrame: FrameLayout

    // Search Home Views
    private lateinit var searchHomeContainer: LinearLayout
    private lateinit var btnSearchBack: ImageButton
    private lateinit var btnSearchTabSwitcher: ImageButton
    private lateinit var searchBarBox: LinearLayout
    private lateinit var searchScroll: MaxHeightScrollView
    private lateinit var searchDisplay: TextView
    private lateinit var btnClearSearch: TextView
    private lateinit var historySuggestScroll: ScrollView
    private lateinit var historySuggestCol: LinearLayout

    // Web View Views
    private lateinit var webContainerRoot: LinearLayout
    private lateinit var webTopBar: LinearLayout
    private lateinit var btnWebHome: ImageButton
    private lateinit var urlPillLabel: TextView
    private lateinit var btnWebTabSwitcher: ImageButton
    private lateinit var btnWebMenu: ImageButton
    private lateinit var webProgressBar: ProgressBar
    private lateinit var zoomControlBar: LinearLayout
    private lateinit var zoomSeekBar: SeekBar
    private lateinit var zoomPctLabel: TextView
    private lateinit var btnZoomOut: TextView
    private lateinit var btnZoomIn: TextView
    private lateinit var btnZoomReset: ImageButton
    private lateinit var btnZoomClose: TextView
    private lateinit var webHostFrame: FrameLayout
    private lateinit var webFallbackLabel: TextView

    // All Tabs View
    private lateinit var tabsViewContainer: LinearLayout
    private lateinit var btnTabsBack: ImageButton
    private lateinit var tabsHeaderTitle: TextView
    private lateinit var btnTabsNewTab: Button
    private lateinit var tabsScroll: ScrollView
    private lateinit var tabsListCol: LinearLayout

    // Inline 3-dot Overflow Menu
    private lateinit var menuOverlayContainer: FrameLayout
    private lateinit var menuCard: LinearLayout
    private lateinit var menuNewTabIcon: ImageView
    private lateinit var menuNewTabText: TextView
    private lateinit var menuZoomIcon: ImageView
    private lateinit var menuZoomText: TextView
    private lateinit var menuZoomBadge: TextView
    private lateinit var menuTranslateRow: LinearLayout
    private lateinit var menuTranslateIcon: ImageView
    private lateinit var menuTranslateText: TextView
    private lateinit var menuDesktopIcon: ImageView
    private lateinit var menuDesktopText: TextView
    private lateinit var menuDesktopCheck: ImageView
    private lateinit var menuReloadRow: LinearLayout
    private lateinit var menuReloadIcon: ImageView
    private lateinit var menuReloadText: TextView
    private lateinit var menuCopyRow: LinearLayout
    private lateinit var menuCopyIcon: ImageView
    private lateinit var menuCopyText: TextView

    private val debouncedSuggestRunnable = Runnable {
        val query = searchBuffer.fullText().trim()
        if (query == lastLoadedSuggestQuery) return@Runnable
        lastLoadedSuggestQuery = query
        if (query.length < 2 || BrowserStore.isLikelyUrl(query)) {
            remoteSuggestions = emptyList()
            renderSearchLists()
            return@Runnable
        }
        BrowserStore.fetchGoogleSuggestionsAsync(query) { list ->
            if (searchBuffer.fullText().trim() == query && currentSubView == SubView.SEARCH_HOME) {
                remoteSuggestions = list
                renderSearchLists()
            }
        }
    }

    private val debouncedScrollSaveRunnable = Runnable {
        persistSessionSnapshot()
    }

    private val webJsBridge = object {
        @JavascriptInterface
        fun onWebInputFocused(value: String?) {
            mainHandler.post {
                webFieldBuffer.setText(value ?: "")
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER_WEB)
            }
        }

        @JavascriptInterface
        fun onWebInputBlurred() {
            mainHandler.post {
                if (inlineTarget == KeyboardFeaturePanels.InputTarget.INLINE_BROWSER_WEB) {
                    host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
                }
            }
        }
    }

    private fun activeTab(): BrowserTab {
        if (tabs.isEmpty()) {
            tabs.add(BrowserTab(id = nextTabId++))
            activeTabIndex = 0
        }
        activeTabIndex = activeTabIndex.coerceIn(0, tabs.lastIndex)
        return tabs[activeTabIndex]
    }

    fun getTabCount(): Int = tabs.size

    fun buildPanel(): LinearLayout {
        panelHeightDp = KeyboardPrefs.getBrowserHeightDp(context)
        textZoomPct = BrowserStore.getTextZoomPct(context)

        rootPanel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.bgSurface)
            setPadding(0, dp(4), 0, 0)
        }

        // Smooth top drag handle for height resizing (matches Gemini & NotebookLM geometry)
        val dragStrip = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = dp(24)
            setPadding(0, dp(9), 0, dp(9))
            contentDescription = "Kéo để chỉnh chiều cao trình duyệt"
            setOnTouchListener { v, event ->
                val minBodyPx = dp(KeyboardPrefs.MIN_BROWSER_HEIGHT_DP)
                val maxBodyPx = dp(KeyboardPrefs.maxSafeBrowserHeightDp(context))
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                        dragStartRawY = event.rawY
                        dragStartBodyPx = (if (bodyFrame.height > 0) bodyFrame.height else (bodyFrame.layoutParams?.height ?: dp(panelHeightDp)))
                            .coerceIn(minBodyPx, maxBodyPx)
                        val chromePx = (rootPanel.height - dragStartBodyPx).coerceAtLeast(dp(28))
                        host.onSetPanelDragSession(true, chromePx + maxBodyPx)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val deltaPx = (dragStartRawY - event.rawY).roundToInt()
                        val targetPx = (dragStartBodyPx + deltaPx).coerceIn(minBodyPx, maxBodyPx)
                        val lp = bodyFrame.layoutParams
                        if (lp != null && lp.height != targetPx) {
                            lp.height = targetPx
                            bodyFrame.layoutParams = lp
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
                        val finalPx = bodyFrame.layoutParams?.height ?: bodyFrame.height
                        panelHeightDp = (finalPx / density).roundToInt()
                            .coerceIn(KeyboardPrefs.MIN_BROWSER_HEIGHT_DP, KeyboardPrefs.maxSafeBrowserHeightDp(context))
                        KeyboardPrefs.setBrowserHeightDp(context, panelHeightDp)
                        host.onSetPanelDragSession(false, 0)
                        true
                    }
                    else -> false
                }
            }
        }
        dragStrip.addView(View(context).apply {
            background = GboardStyle.rounded(pal.textSecondary, dp(3))
        }, LinearLayout.LayoutParams(dp(44), dp(4)))
        rootPanel.addView(dragStrip)

        bodyFrame = FrameLayout(context)
        buildSearchHomeView()
        buildWebViewContainer()
        buildTabsView()
        buildOverflowMenuOverlay()

        val match = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        bodyFrame.addView(searchHomeContainer, match)
        bodyFrame.addView(webContainerRoot, match)
        bodyFrame.addView(tabsViewContainer, match)
        bodyFrame.addView(menuOverlayContainer, match)

        rootPanel.addView(bodyFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(panelHeightDp)
        ))

        applySubViewVisibility()
        refreshState()
        return rootPanel
    }

    private fun buildSearchHomeView() {
        searchHomeContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.bgSurface)
        }

        // Compact single top row aligned pixel-for-pixel with Gemini & NotebookLM header: [<-] [G Search Input ✕] [Tabs [N]]
        val topSearchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(40)
            setPadding(dp(10), 0, dp(10), dp(4))
        }

        btnSearchBack = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Đóng trình duyệt"
            setOnClickListener {
                persistSessionSnapshot()
                host.onCloseTopPanel()
            }
        }
        topSearchRow.addView(btnSearchBack, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(6) })

        // Google-style inline Search Box: [G] [Search Text Input] [✕] (Enter on keyboard submits)
        searchBarBox = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(36)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            setOnClickListener {
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
            }
        }

        val gBadge = TextView(context).apply {
            text = "G"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(Typeface.DEFAULT_BOLD)
            background = GboardStyle.rounded(Color.parseColor("#4285F4"), dp(12))
        }
        searchBarBox.addView(gBadge, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(8) })

        searchScroll = MaxHeightScrollView(context, dp(32))
        searchDisplay = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            includeFontPadding = false
            maxLines = 2
            ellipsize = null
            setPadding(0, dp(2), dp(4), dp(2))
        }
        InlineTextBuffer.attachInteractivePromptBehavior(
            scrollView = searchScroll,
            displayView = searchDisplay,
            buffer = searchBuffer,
            isFocusedProvider = { inlineTarget == KeyboardFeaturePanels.InputTarget.INLINE_BROWSER },
            onActivateAndTap = {
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
            },
            onCursorChanged = {
                renderInlineTexts(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER, true)
            }
        )
        searchScroll.addView(searchDisplay, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        searchBarBox.addView(searchScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(4)
        })

        btnClearSearch = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            visibility = View.GONE
            setPadding(dp(6), dp(2), dp(6), dp(2))
            setOnClickListener {
                searchBuffer.clear()
                activeTab().searchQueryDraft = ""
                remoteSuggestions = emptyList()
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
                renderSearchLists()
            }
        }
        searchBarBox.addView(btnClearSearch)

        topSearchRow.addView(searchBarBox, LinearLayout.LayoutParams(
            0,
            dp(36),
            1f
        ).apply { marginEnd = dp(4) })

        btnSearchTabSwitcher = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Xem các thẻ"
            setOnClickListener { openTabsView() }
        }
        topSearchRow.addView(btnSearchTabSwitcher, LinearLayout.LayoutParams(dp(36), dp(36)))

        searchHomeContainer.addView(topSearchRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(40)
        ))

        // History + Live Suggestions Scroll List
        historySuggestScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(8), dp(2), dp(8), dp(4))
        }
        historySuggestCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        historySuggestScroll.addView(historySuggestCol)
        searchHomeContainer.addView(historySuggestScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))
    }

    private fun buildWebViewContainer() {
        webContainerRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.bgCanvas)
            clipChildren = true
        }

        // Chrome-style Toolbar aligned with Gemini & NotebookLM header: [Home] [domain / URL pill] [Tabs [N]] [⋮]
        webTopBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(pal.bgSurface)
            setPadding(dp(10), 0, dp(10), dp(4))
        }

        btnWebHome = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Trang tìm kiếm"
            setOnClickListener { goToSearchHomeFromWebBar() }
        }
        webTopBar.addView(btnWebHome, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(6) })

        urlPillLabel = TextView(context).apply {
            text = "Tìm kiếm hoặc nhập URL"
            setTextColor(pal.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GboardStyle.rounded(pal.bgTile, dp(16), pal.borderSubtle, dp(1))
            setOnClickListener {
                openSearchFromWebBar()
            }
        }
        webTopBar.addView(urlPillLabel, LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) })

        btnWebTabSwitcher = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Các thẻ đang mở"
            setOnClickListener {
                closeOverflowMenu()
                openTabsView()
            }
        }
        webTopBar.addView(btnWebTabSwitcher, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(2) })

        btnWebMenu = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Menu trình duyệt"
            setOnClickListener {
                toggleOverflowMenu()
            }
        }
        webTopBar.addView(btnWebMenu, LinearLayout.LayoutParams(dp(34), dp(34)))

        webContainerRoot.addView(webTopBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(40)
        ))

        webProgressBar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
        }
        webContainerRoot.addView(webProgressBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(2)
        ))

        // Chrome-style inline Web Text/Page Size Zoom Bar (hidden until opened via Menu -> Thu phóng)
        zoomControlBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }

        btnZoomOut = TextView(context).apply {
            text = "−"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            contentDescription = "Thu nhỏ cỡ web"
            setOnClickListener { applyTextZoom(textZoomPct - 10) }
        }
        zoomControlBar.addView(btnZoomOut, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(4) })

        zoomSeekBar = SeekBar(context).apply {
            max = (BrowserStore.MAX_TEXT_ZOOM_PCT - BrowserStore.MIN_TEXT_ZOOM_PCT) / 5
            progress = ((textZoomPct - BrowserStore.MIN_TEXT_ZOOM_PCT) / 5).coerceIn(0, max)
            contentDescription = "Thanh kích cỡ trang web"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && !updatingZoomSeekBar) {
                        applyTextZoom(BrowserStore.MIN_TEXT_ZOOM_PCT + progress * 5)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        zoomControlBar.addView(zoomSeekBar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        btnZoomIn = TextView(context).apply {
            text = "+"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            contentDescription = "Phóng to cỡ web"
            setOnClickListener { applyTextZoom(textZoomPct + 10) }
        }
        zoomControlBar.addView(btnZoomIn, LinearLayout.LayoutParams(dp(32), dp(32)).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        })

        zoomPctLabel = TextView(context).apply {
            text = "$textZoomPct%"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
        }
        zoomControlBar.addView(zoomPctLabel, LinearLayout.LayoutParams(dp(42), dp(30)).apply { marginEnd = dp(2) })

        btnZoomReset = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Đặt lại cỡ web 100%"
            setOnClickListener { applyTextZoom(BrowserStore.DEFAULT_TEXT_ZOOM_PCT) }
        }
        zoomControlBar.addView(btnZoomReset, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(2) })

        btnZoomClose = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            contentDescription = "Đóng thanh thu phóng"
            setOnClickListener { setZoomBarVisible(false) }
        }
        zoomControlBar.addView(btnZoomClose, LinearLayout.LayoutParams(dp(30), dp(30)))

        webContainerRoot.addView(zoomControlBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        webHostFrame = FrameLayout(context)
        webFallbackLabel = TextView(context).apply {
            text = "Đang tải trang..."
            gravity = Gravity.CENTER
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            visibility = View.GONE
        }
        webHostFrame.addView(webFallbackLabel, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        webContainerRoot.addView(webHostFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))
    }

    private fun buildTabsView() {
        tabsViewContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.bgSurface)
            visibility = View.GONE
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), dp(4))
        }

        btnTabsBack = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Quay lại thẻ"
            setOnClickListener {
                switchToSubView(lastNonTabsView)
                if (lastNonTabsView == SubView.SEARCH_HOME) {
                    host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
                }
            }
        }
        headerRow.addView(btnTabsBack, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(6) })

        tabsHeaderTitle = TextView(context).apply {
            text = "Các thẻ (${tabs.size})"
            setTextColor(pal.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
        }
        headerRow.addView(tabsHeaderTitle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        btnTabsNewTab = Button(context).apply {
            text = "+ Thẻ mới"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(12), dp(4), dp(12), dp(4))
            contentDescription = "Tạo thẻ mới"
            setOnClickListener { createNewTabAndOpenSearch() }
        }
        headerRow.addView(btnTabsNewTab, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(30)
        ))
        tabsViewContainer.addView(headerRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(40)
        ))

        tabsScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(8), dp(2), dp(8), dp(4))
        }
        tabsListCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        tabsScroll.addView(tabsListCol)
        tabsViewContainer.addView(tabsScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))
    }

    private fun buildOverflowMenuOverlay() {
        menuOverlayContainer = FrameLayout(context).apply {
            visibility = View.GONE
            setBackgroundColor(Color.argb(80, 0, 0, 0))
            setOnClickListener { closeOverflowMenu() }
        }

        menuCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(5), dp(6), dp(5))
            elevation = dp(8).toFloat()
            isClickable = true
        }

        val menuScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
        }
        val menuItemsCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // 1. Thẻ mới (plus inside square)
        val rowNewTab = createMenuRow(
            label = "Thẻ mới",
            onClick = {
                closeOverflowMenu()
                createNewTabAndOpenSearch()
            }
        ) { iv, tv ->
            menuNewTabIcon = iv
            menuNewTabText = tv
        }
        menuItemsCol.addView(rowNewTab)

        // 2. Thu phóng (plus inside magnifying glass + % badge)
        val rowZoom = createMenuRow(
            label = "Thu phóng",
            onClick = {
                closeOverflowMenu()
                setZoomBarVisible(!zoomBarVisible)
            }
        ) { iv, tv ->
            menuZoomIcon = iv
            menuZoomText = tv
        }
        menuZoomBadge = TextView(context).apply {
            text = "$textZoomPct%"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(6), dp(2), dp(6), dp(2))
        }
        rowZoom.addView(menuZoomBadge)
        menuItemsCol.addView(rowZoom)

        // 3. Dịch (Google Translate icon)
        menuTranslateRow = createMenuRow(
            label = "Dịch",
            onClick = {
                closeOverflowMenu()
                toggleTranslateCurrentPage()
            }
        ) { iv, tv ->
            menuTranslateIcon = iv
            menuTranslateText = tv
        }
        menuItemsCol.addView(menuTranslateRow)

        // 4. Trang cho máy tính (desktop monitor icon)
        val rowDesktop = createMenuRow(
            label = "Trang cho máy tính",
            onClick = {
                closeOverflowMenu()
                toggleDesktopSite()
            }
        ) { iv, tv ->
            menuDesktopIcon = iv
            menuDesktopText = tv
        }
        menuDesktopCheck = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            visibility = View.GONE
        }
        rowDesktop.addView(menuDesktopCheck, LinearLayout.LayoutParams(dp(18), dp(18)).apply {
            marginStart = dp(6)
        })
        menuItemsCol.addView(rowDesktop)

        // 5. Tải lại trang
        menuReloadRow = createMenuRow(
            label = "Tải lại trang",
            onClick = {
                closeOverflowMenu()
                reloadActiveTab()
            }
        ) { iv, tv ->
            menuReloadIcon = iv
            menuReloadText = tv
        }.apply {
            contentDescription = "Tải lại trang"
        }
        menuItemsCol.addView(menuReloadRow)

        // 6. Sao chép liên kết
        menuCopyRow = createMenuRow(
            label = "Sao chép liên kết",
            onClick = {
                closeOverflowMenu()
                copyCurrentUrl()
            }
        ) { iv, tv ->
            menuCopyIcon = iv
            menuCopyText = tv
        }.apply {
            contentDescription = "Sao chép liên kết"
        }
        menuItemsCol.addView(menuCopyRow)

        menuScroll.addView(menuItemsCol, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        menuCard.addView(menuScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val cardLp = FrameLayout.LayoutParams(
            dp(228),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END
        ).apply {
            topMargin = dp(40)
            bottomMargin = dp(4)
            marginEnd = dp(4)
        }
        menuOverlayContainer.addView(menuCard, cardLp)
    }

    private fun createMenuRow(
        label: String,
        onClick: () -> Unit,
        bindRefs: (ImageView, TextView) -> Unit
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(35)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener { onClick() }
        }
        val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        row.addView(iconView, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) })

        val labelTv = TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        row.addView(labelTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bindRefs(iconView, labelTv)
        return row
    }

    fun refreshState() {
        panelHeightDp = KeyboardPrefs.getBrowserHeightDp(context)
        if (::rootPanel.isInitialized) {
            rootPanel.setBackgroundColor(pal.bgSurface)
        }
        if (::bodyFrame.isInitialized) {
            val lp = bodyFrame.layoutParams
            val targetPx = dp(panelHeightDp)
            if (lp != null && lp.height != targetPx) {
                lp.height = targetPx
                bodyFrame.layoutParams = lp
            }
        }
        ensureIconsUpdated()
        refreshSearchBarVisual()
        refreshWebBarVisual()
        refreshZoomBarVisual()
        refreshTabsViewVisual()
        refreshMenuVisuals()
    }

    fun onPanelOpened() {
        refreshState()
        if (!sessionRestoredOnStart) {
            sessionRestoredOnStart = true
            val session = BrowserStore.getSessionState(context)
            val tab = activeTab()
            if (session.rememberEnabled && session.lastWasWebView && session.lastUrl.isNotEmpty() && tab.url.isEmpty()) {
                switchToSubView(SubView.WEB_VIEW)
                loadUrlInActiveTab(session.lastUrl, session.lastScrollY)
                return
            }
        }
        if (currentSubView == SubView.WEB_VIEW) {
            val tab = activeTab()
            if (tab.url.isNotEmpty() && tab.webView == null) {
                loadUrlInActiveTab(tab.url, tab.scrollY)
            } else {
                syncVisibleTabWebView()
                refreshWebBarVisual()
            }
        } else if (currentSubView == SubView.TABS) {
            renderTabsList()
        } else {
            switchToSubView(SubView.SEARCH_HOME)
            renderSearchLists()
        }
    }

    fun onPanelClosedOrHidden() {
        mainHandler.removeCallbacks(debouncedSuggestRunnable)
        mainHandler.removeCallbacks(debouncedScrollSaveRunnable)
        BrowserStore.cancelPendingSuggestions()
        closeOverflowMenu()
        persistSessionSnapshot()
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        BrowserStore.cancelPendingSuggestions()
        persistSessionSnapshot()
        for (tab in tabs) {
            destroyTabWebView(tab)
        }
    }

    private fun destroyTabWebView(tab: BrowserTab) {
        tab.webView?.let { wv ->
            runCatching {
                wv.stopLoading()
                webHostFrame.removeView(wv)
                wv.destroy()
            }
        }
        tab.webView = null
    }

    fun submitSearchOrUrl() {
        val raw = searchBuffer.fullText().trim()
        if (raw.isEmpty()) return
        BrowserStore.recordSearch(context, raw)
        val url = BrowserStore.normalizeInputToUrl(raw)
        val tab = activeTab()
        tab.searchQueryDraft = raw
        tab.originalBeforeTranslateUrl = ""
        switchToSubView(SubView.WEB_VIEW)
        host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
        loadUrlInActiveTab(url, 0)
    }

    fun handleWebEnterKey() {
        val wv = activeTab().webView ?: return
        runCatching {
            wv.evaluateJavascript(
                "(function(){var a=document.activeElement;if(!a)return;if(a.form){a.form.submit();return;}var ev=new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true});a.dispatchEvent(ev);})();",
                null
            )
        }
    }

    fun renderInlineTexts(target: KeyboardFeaturePanels.InputTarget, caretVisible: Boolean) {
        inlineTarget = target
        if (::searchDisplay.isInitialized) {
            val focused = target == KeyboardFeaturePanels.InputTarget.INLINE_BROWSER
            val raw = searchBuffer.fullText()
            activeTab().searchQueryDraft = raw
            if (::btnClearSearch.isInitialized) {
                btnClearSearch.visibility = if (raw.isNotEmpty()) View.VISIBLE else View.GONE
            }
            refreshSearchBarVisual()
            val sig = "${raw.length}|${searchBuffer.caretIndex()}|$focused"
            searchDisplay.text = searchBuffer.toDisplaySpannable(
                hint = "Tìm Google hoặc nhập URL...",
                isFocused = focused,
                textColor = pal.textPrimary,
                hintColor = pal.textSecondary,
                caretColor = pal.accentSoft,
                caretVisible = caretVisible,
                density = context.resources.displayMetrics.density
            )
            if (sig != lastSearchEditSig) {
                lastSearchEditSig = sig
                InlineTextBuffer.scrollToCursorLine(searchScroll, searchDisplay, searchBuffer)
                if (currentSubView == SubView.SEARCH_HOME) {
                    renderSearchLists()
                    mainHandler.removeCallbacks(debouncedSuggestRunnable)
                    mainHandler.postDelayed(debouncedSuggestRunnable, 180L)
                }
            }
        }

        if (target == KeyboardFeaturePanels.InputTarget.INLINE_BROWSER_WEB) {
            pushWebFieldBufferToActiveElement()
        }
    }

    private fun pushWebFieldBufferToActiveElement() {
        val wv = activeTab().webView ?: return
        val valueJson = JSONObject.quote(webFieldBuffer.fullText())
        runCatching {
            wv.evaluateJavascript(
                "(function(){var a=document.activeElement;if(a&&(a.tagName==='INPUT'||a.tagName==='TEXTAREA')){var proto=Object.getOwnPropertyDescriptor(a.tagName==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype,'value');if(proto&&proto.set){proto.set.call(a,$valueJson);}else{a.value=$valueJson;}a.dispatchEvent(new Event('input',{bubbles:true}));}else if(a&&a.isContentEditable){a.innerText=$valueJson;a.dispatchEvent(new Event('input',{bubbles:true}));}})();",
                null
            )
        }
    }

    private fun switchToSubView(next: SubView) {
        if (next != SubView.TABS) {
            lastNonTabsView = next
        }
        currentSubView = next
        closeOverflowMenu()
        applySubViewVisibility()
        refreshTabCountBadges()
        when (next) {
            SubView.SEARCH_HOME -> renderSearchLists()
            SubView.WEB_VIEW -> {
                syncVisibleTabWebView()
                refreshWebBarVisual()
            }
            SubView.TABS -> renderTabsList()
        }
    }

    private fun applySubViewVisibility() {
        if (!::searchHomeContainer.isInitialized || !::webContainerRoot.isInitialized || !::tabsViewContainer.isInitialized) return
        searchHomeContainer.visibility = if (currentSubView == SubView.SEARCH_HOME) View.VISIBLE else View.GONE
        webContainerRoot.visibility = if (currentSubView == SubView.WEB_VIEW) View.VISIBLE else View.GONE
        tabsViewContainer.visibility = if (currentSubView == SubView.TABS) View.VISIBLE else View.GONE
    }

    private fun openSearchFromWebBar() {
        closeOverflowMenu()
        val tab = activeTab()
        if (tab.url.isNotEmpty()) {
            searchBuffer.setText(tab.url)
        }
        switchToSubView(SubView.SEARCH_HOME)
        host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
    }

    private fun goToSearchHomeFromWebBar() {
        closeOverflowMenu()
        setZoomBarVisible(false)
        searchBuffer.clear()
        activeTab().searchQueryDraft = ""
        switchToSubView(SubView.SEARCH_HOME)
        host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
        persistSessionSnapshot()
    }

    private fun openTabsView() {
        closeOverflowMenu()
        switchToSubView(SubView.TABS)
    }

    private fun createNewTabAndOpenSearch() {
        activeTab().searchQueryDraft = searchBuffer.fullText()
        val newTab = BrowserTab(id = nextTabId++)
        tabs.add(newTab)
        activeTabIndex = tabs.lastIndex
        searchBuffer.clear()
        syncVisibleTabWebView()
        setZoomBarVisible(false)
        switchToSubView(SubView.SEARCH_HOME)
        host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
        persistSessionSnapshot()
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        activeTab().searchQueryDraft = searchBuffer.fullText()
        activeTabIndex = index
        val selected = activeTab()
        searchBuffer.setText(selected.searchQueryDraft)
        syncVisibleTabWebView()
        if (selected.url.isNotEmpty()) {
            switchToSubView(SubView.WEB_VIEW)
            if (selected.webView == null) {
                loadUrlInActiveTab(selected.url, selected.scrollY)
            }
            host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
        } else {
            switchToSubView(SubView.SEARCH_HOME)
            host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
        }
        persistSessionSnapshot()
    }

    private fun closeTabAt(index: Int) {
        if (index !in tabs.indices) return
        if (tabs.size == 1) {
            val sole = tabs[0]
            destroyTabWebView(sole)
            sole.url = ""
            sole.title = ""
            sole.originalBeforeTranslateUrl = ""
            sole.scrollY = 0
            sole.pendingRestoreScrollY = 0
            sole.desktopMode = false
            sole.searchQueryDraft = ""
            searchBuffer.clear()
            BrowserStore.clearSessionState(context)
            refreshTabCountBadges()
            switchToSubView(SubView.SEARCH_HOME)
            host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
            return
        }

        val removed = tabs.removeAt(index)
        destroyTabWebView(removed)
        if (activeTabIndex >= tabs.size) {
            activeTabIndex = tabs.lastIndex
        } else if (index < activeTabIndex) {
            activeTabIndex = (activeTabIndex - 1).coerceAtLeast(0)
        }
        val nowActive = activeTab()
        searchBuffer.setText(nowActive.searchQueryDraft)
        syncVisibleTabWebView()
        lastNonTabsView = if (nowActive.url.isNotEmpty()) SubView.WEB_VIEW else SubView.SEARCH_HOME
        refreshTabCountBadges()
        if (currentSubView == SubView.TABS) {
            renderTabsList()
        } else {
            switchToSubView(lastNonTabsView)
        }
        persistSessionSnapshot()
    }

    private fun toggleOverflowMenu() {
        if (menuVisible) {
            closeOverflowMenu()
        } else {
            refreshMenuVisuals()
            menuVisible = true
            menuOverlayContainer.visibility = View.VISIBLE
        }
    }

    private fun closeOverflowMenu() {
        menuVisible = false
        if (::menuOverlayContainer.isInitialized) {
            menuOverlayContainer.visibility = View.GONE
        }
    }

    private fun setZoomBarVisible(visible: Boolean) {
        zoomBarVisible = visible
        if (::zoomControlBar.isInitialized) {
            zoomControlBar.visibility = if (visible) View.VISIBLE else View.GONE
            if (visible) {
                refreshZoomBarVisual()
            }
        }
    }

    private fun applyTextZoom(rawPct: Int) {
        textZoomPct = BrowserStore.setTextZoomPct(context, rawPct)
        for (tab in tabs) {
            tab.webView?.settings?.textZoom = textZoomPct
        }
        refreshZoomBarVisual()
        refreshMenuVisuals()
    }

    private fun toggleTranslateCurrentPage() {
        val tab = activeTab()
        if (tab.url.isEmpty()) return
        if (BrowserStore.isGoogleTranslateUrl(tab.url)) {
            val orig = tab.originalBeforeTranslateUrl.ifEmpty { return }
            loadUrlInActiveTab(orig, 0)
        } else {
            tab.originalBeforeTranslateUrl = tab.url
            loadUrlInActiveTab(BrowserStore.toGoogleTranslateUrl(tab.url), 0)
        }
    }

    private fun toggleDesktopSite() {
        val tab = activeTab()
        tab.desktopMode = !tab.desktopMode
        tab.webView?.let { wv ->
            applyDesktopModeToWebSettings(wv, tab.desktopMode)
            if (tab.url.isNotEmpty()) {
                runCatching { wv.reload() }
            }
        }
        refreshMenuVisuals()
        Toast.makeText(
            context,
            if (tab.desktopMode) "Đã bật trang cho máy tính" else "Đã tắt trang cho máy tính",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun applyDesktopModeToWebSettings(wv: WebView, desktopMode: Boolean) {
        runCatching {
            wv.settings.userAgentString = if (desktopMode) DESKTOP_USER_AGENT else null
            wv.settings.useWideViewPort = true
            wv.settings.loadWithOverviewMode = true
        }
    }

    private fun copyCurrentUrl() {
        val textToCopy = activeTab().url.ifEmpty { searchBuffer.fullText().trim() }
        if (textToCopy.isEmpty()) return
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("LightKeyboard", textToCopy))
            clipboardStore.add(textToCopy)
            Toast.makeText(context, "Đã sao chép liên kết", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadUrlInActiveTab(url: String, restoreScrollY: Int) {
        val tab = activeTab()
        tab.url = url
        tab.title = BrowserStore.displayHost(url)
        tab.pendingRestoreScrollY = restoreScrollY.coerceAtLeast(0)
        refreshWebBarVisual()

        BrowserStore.saveSessionState(
            context = context,
            url = url,
            title = tab.title,
            scrollY = restoreScrollY,
            isWebViewActive = true
        )

        val wv = ensureWebViewForTab(tab)
        syncVisibleTabWebView()
        if (wv != null) {
            webFallbackLabel.visibility = View.GONE
            runCatching { wv.loadUrl(url) }
        } else {
            webFallbackLabel.text = "Trình duyệt sẵn sàng: $url"
            webFallbackLabel.visibility = View.VISIBLE
        }
    }

    private fun syncVisibleTabWebView() {
        val active = activeTab()
        var hasActiveView = false
        for (tab in tabs) {
            val wv = tab.webView ?: continue
            val show = tab.id == active.id
            wv.visibility = if (show) View.VISIBLE else View.GONE
            if (show) hasActiveView = true
        }
        if (::webFallbackLabel.isInitialized && hasActiveView) {
            webFallbackLabel.visibility = View.GONE
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun ensureWebViewForTab(tab: BrowserTab): WebView? {
        tab.webView?.let { return it }
        val created = runCatching {
            WebView(context).apply {
                setBackgroundColor(pal.bgCanvas)
                isVerticalScrollBarEnabled = true
                runCatching { setLayerType(View.LAYER_TYPE_HARDWARE, null) }

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    @Suppress("DEPRECATION")
                    databaseEnabled = true
                    cacheMode = WebSettings.LOAD_DEFAULT
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    setSupportZoom(true)
                    builtInZoomControls = true
                    displayZoomControls = false
                    textZoom = textZoomPct
                    loadsImagesAutomatically = true
                    setSupportMultipleWindows(false)
                    javaScriptCanOpenWindowsAutomatically = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        safeBrowsingEnabled = false
                    }
                    if (tab.desktopMode) {
                        userAgentString = DESKTOP_USER_AGENT
                    }
                }

                addJavascriptInterface(webJsBridge, "lkBrowserBridge")

                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val hostName = request?.url?.host
                        if (BrowserStore.isAdOrTrackerHost(hostName)) {
                            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                        }
                        return super.shouldInterceptRequest(view, request)
                    }

                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val u = request?.url?.toString() ?: return false
                        val lower = u.lowercase()
                        return !(lower.startsWith("http://") || lower.startsWith("https://"))
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        if (!url.isNullOrEmpty()) {
                            tab.url = url
                            if (tab.id == activeTab().id) {
                                refreshWebBarVisual()
                            }
                        }
                        if (tab.id == activeTab().id) {
                            webProgressBar.visibility = View.VISIBLE
                            webProgressBar.progress = 15
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (tab.id == activeTab().id) {
                            webProgressBar.visibility = View.GONE
                        }
                        val resolvedUrl = url ?: tab.url
                        tab.url = resolvedUrl
                        tab.title = view?.title?.takeIf { it.isNotBlank() } ?: BrowserStore.displayHost(resolvedUrl)
                        if (tab.id == activeTab().id) {
                            refreshWebBarVisual()
                        }
                        BrowserStore.recordVisitedPage(context, resolvedUrl, tab.title)
                        if (tab.id == activeTab().id) {
                            BrowserStore.saveSessionState(
                                context = context,
                                url = resolvedUrl,
                                title = tab.title,
                                scrollY = tab.pendingRestoreScrollY.takeIf { it > 0 } ?: (view?.scrollY ?: 0),
                                isWebViewActive = currentSubView == SubView.WEB_VIEW
                            )
                        }
                        if (tab.pendingRestoreScrollY > 0 && view != null) {
                            val restoreY = tab.pendingRestoreScrollY
                            tab.pendingRestoreScrollY = 0
                            view.postDelayed({ view.scrollTo(0, restoreY) }, 80L)
                        }
                        if (tab.desktopMode) {
                            injectDesktopViewportJs(view)
                        }
                        injectFastInputBridgeJs(view)
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        if (tab.id != activeTab().id) return
                        webProgressBar.progress = newProgress.coerceIn(0, 100)
                        if (newProgress >= 100) {
                            webProgressBar.visibility = View.GONE
                        } else if (webProgressBar.visibility != View.VISIBLE) {
                            webProgressBar.visibility = View.VISIBLE
                        }
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        if (!title.isNullOrBlank()) {
                            tab.title = title
                            if (tab.id == activeTab().id) {
                                refreshWebBarVisual()
                            }
                        }
                    }

                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: android.os.Message?
                    ): Boolean = false

                    override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                        result?.cancel()
                        return true
                    }

                    override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                        result?.cancel()
                        return true
                    }

                    override fun onJsPrompt(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        defaultValue: String?,
                        result: JsPromptResult?
                    ): Boolean {
                        result?.cancel()
                        return true
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    setOnScrollChangeListener { _, _, scrollY, _, _ ->
                        tab.scrollY = scrollY
                        if (tab.id == activeTab().id) {
                            mainHandler.removeCallbacks(debouncedScrollSaveRunnable)
                            mainHandler.postDelayed(debouncedScrollSaveRunnable, 240L)
                        }
                    }
                }
            }
        }.getOrNull()

        if (created != null) {
            tab.webView = created
            webHostFrame.addView(created, 0, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        return created
    }

    private fun injectDesktopViewportJs(view: WebView?) {
        if (view == null) return
        val js = "(function(){var m=document.querySelector('meta[name=\"viewport\"]');" +
            "if(m){m.setAttribute('content','width=1200');}" +
            "else if(document.head){var n=document.createElement('meta');n.name='viewport';n.content='width=1200';document.head.appendChild(n);}})();"
        runCatching { view.evaluateJavascript(js, null) }
    }

    private fun injectFastInputBridgeJs(view: WebView?) {
        if (view == null) return
        val js = "(function(){" +
            "if(window.__lkBridgeAttached)return;window.__lkBridgeAttached=true;" +
            "document.addEventListener('focusin',function(e){var t=e.target;if(t&&(t.tagName==='INPUT'||t.tagName==='TEXTAREA'||t.isContentEditable)){var v=(t.isContentEditable?t.innerText:t.value)||'';if(window.lkBrowserBridge)window.lkBrowserBridge.onWebInputFocused(v);}},true);" +
            "document.addEventListener('focusout',function(e){setTimeout(function(){var a=document.activeElement;if(!a||(a.tagName!=='INPUT'&&a.tagName!=='TEXTAREA'&&!a.isContentEditable)){if(window.lkBrowserBridge)window.lkBrowserBridge.onWebInputBlurred();}},80);},true);" +
            "})();"
        runCatching { view.evaluateJavascript(js, null) }
    }

    private fun persistSessionSnapshot() {
        val tab = activeTab()
        val wvScroll = tab.webView?.scrollY ?: tab.scrollY
        tab.scrollY = wvScroll
        if (tab.url.isNotEmpty() || currentSubView == SubView.WEB_VIEW) {
            BrowserStore.saveSessionState(
                context = context,
                url = tab.url,
                title = tab.title,
                scrollY = wvScroll,
                isWebViewActive = currentSubView == SubView.WEB_VIEW && tab.url.isNotEmpty()
            )
        }
    }

    private fun renderSearchLists() {
        if (!::historySuggestCol.isInitialized) return
        historySuggestCol.removeAllViews()

        val query = searchBuffer.fullText().trim()
        val history = BrowserStore.getSearchHistory(context)
        val filteredHistory = if (query.isEmpty()) {
            history.take(6)
        } else {
            history.filter { it.contains(query, ignoreCase = true) }.take(5)
        }

        if (filteredHistory.isNotEmpty()) {
            historySuggestCol.addView(buildSectionLabel("Tìm kiếm đã nhớ"))
            for (item in filteredHistory) {
                historySuggestCol.addView(buildHistoryQueryRow(item, isSuggestionOnly = false))
            }
        }

        val dedupRemote = remoteSuggestions.filter { s ->
            filteredHistory.none { it.equals(s, ignoreCase = true) }
        }
        if (dedupRemote.isNotEmpty()) {
            historySuggestCol.addView(buildSectionLabel("Gợi ý tìm kiếm"))
            for (item in dedupRemote) {
                historySuggestCol.addView(buildHistoryQueryRow(item, isSuggestionOnly = true))
            }
        }

        val visited = BrowserStore.getVisitedPages(context)
        val filteredVisited = if (query.isEmpty()) {
            visited.take(6)
        } else {
            visited.filter {
                it.title.contains(query, ignoreCase = true) || it.url.contains(query, ignoreCase = true)
            }.take(4)
        }
        if (filteredVisited.isNotEmpty()) {
            historySuggestCol.addView(buildSectionLabel("Trang đã nhớ"))
            for (page in filteredVisited) {
                historySuggestCol.addView(buildVisitedPageRow(page))
            }
        }

        if (filteredHistory.isEmpty() && dedupRemote.isEmpty() && filteredVisited.isEmpty()) {
            historySuggestCol.addView(TextView(context).apply {
                text = "Nhập từ khoá Google hoặc địa chỉ web ở trên.\nTrình duyệt tự động nhớ trang đang xem & lịch sử của bạn."
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(22), dp(12), dp(18))
            })
        }
    }

    private fun renderTabsList() {
        if (!::tabsListCol.isInitialized) return
        if (::tabsHeaderTitle.isInitialized) {
            tabsHeaderTitle.text = "Các thẻ (${tabs.size})"
        }
        tabsListCol.removeAllViews()

        for ((index, tab) in tabs.withIndex()) {
            val isActive = index == activeTabIndex
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(8), dp(6), dp(8))
                background = GboardStyle.stateRounded(
                    normalColor = if (isActive) pal.bgTile else pal.bgSurface,
                    pressedColor = pal.bgTilePressed,
                    radiusPx = dp(12),
                    strokeColor = if (isActive) pal.accentSoft else pal.borderSubtle,
                    strokePx = if (isActive) dp(2) else dp(1)
                )
                setOnClickListener { selectTab(index) }
            }

            val iconType = if (tab.desktopMode) GboardIcons.Type.DESKTOP_SITE else GboardIcons.Type.BROWSER
            val iconColor = if (isActive) pal.accentSoft else pal.textSecondary
            card.addView(ImageView(context).apply {
                setImageDrawable(GboardIcons.drawable(iconType, iconColor, dp(18)))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(10) })

            val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            val titleText = tab.title.ifEmpty {
                if (tab.url.isNotEmpty()) BrowserStore.displayHost(tab.url) else "Thẻ mới"
            }
            col.addView(TextView(context).apply {
                text = titleText
                setTextColor(pal.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTypeface(typeface, if (isActive) Typeface.BOLD else Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            val subText = buildString {
                append(if (tab.url.isNotEmpty()) BrowserStore.displayHost(tab.url) else "Trang tìm kiếm")
                if (tab.desktopMode) append(" · Máy tính")
            }
            col.addView(TextView(context).apply {
                text = subText
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            card.addView(TextView(context).apply {
                text = "✕"
                gravity = Gravity.CENTER
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                contentDescription = "Đóng thẻ ${index + 1}"
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnClickListener { closeTabAt(index) }
            })

            tabsListCol.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }
    }

    private fun buildSectionLabel(label: String): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(6), dp(6), dp(6), dp(2))
        }
    }

    private fun buildHistoryQueryRow(query: String, isSuggestionOnly: Boolean): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GboardStyle.stateRounded(Color.TRANSPARENT, pal.bgTilePressed, dp(10))
            setPadding(dp(8), dp(6), dp(4), dp(6))
            setOnClickListener {
                searchBuffer.setText(query)
                submitSearchOrUrl()
            }
        }
        row.addView(TextView(context).apply {
            text = if (isSuggestionOnly) "🔍" else "🕒"
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }, LinearLayout.LayoutParams(dp(24), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })

        row.addView(TextView(context).apply {
            text = query
            setTextColor(pal.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (!isSuggestionOnly) {
            row.addView(TextView(context).apply {
                text = "✕"
                gravity = Gravity.CENTER
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(8), dp(4), dp(8), dp(4))
                setOnClickListener {
                    BrowserStore.removeSearchQuery(context, query)
                    renderSearchLists()
                }
            })
        }
        return row
    }

    private fun buildVisitedPageRow(page: BrowserStore.VisitedPage): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GboardStyle.stateRounded(Color.TRANSPARENT, pal.bgTilePressed, dp(10))
            setPadding(dp(8), dp(6), dp(4), dp(6))
            setOnClickListener {
                activeTab().originalBeforeTranslateUrl = ""
                switchToSubView(SubView.WEB_VIEW)
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
                loadUrlInActiveTab(page.url, 0)
            }
        }
        val icon = ImageView(context).apply {
            setImageDrawable(cachedBrowserIcon ?: GboardIcons.drawable(GboardIcons.Type.BROWSER, pal.accentSoft, dp(16)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        row.addView(icon, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) })

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(context).apply {
            text = page.title
            setTextColor(pal.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        col.addView(TextView(context).apply {
            text = BrowserStore.displayHost(page.url)
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        row.addView(TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener {
                BrowserStore.removeVisitedPage(context, page.url)
                renderSearchLists()
            }
        })
        return row
    }

    private fun refreshSearchBarVisual() {
        if (!::searchHomeContainer.isInitialized) return
        searchHomeContainer.setBackgroundColor(pal.bgSurface)
        if (!::searchBarBox.isInitialized) return
        val focused = inlineTarget == KeyboardFeaturePanels.InputTarget.INLINE_BROWSER
        searchBarBox.background = GboardStyle.rounded(
            fillColor = pal.bgTile,
            radiusPx = dp(20),
            strokeColor = if (focused) pal.accentSoft else pal.borderSubtle,
            strokePx = dp(1)
        )
    }

    private fun refreshWebBarVisual() {
        if (!::urlPillLabel.isInitialized) return
        if (::webContainerRoot.isInitialized) {
            webContainerRoot.setBackgroundColor(pal.bgCanvas)
        }
        if (::webTopBar.isInitialized) {
            webTopBar.setBackgroundColor(pal.bgSurface)
        }
        val tab = activeTab()
        val hostLabel = if (tab.url.isNotEmpty()) BrowserStore.displayHost(tab.url) else ""
        urlPillLabel.text = if (tab.title.isNotEmpty() && tab.title != hostLabel) {
            "$hostLabel · ${tab.title}"
        } else {
            hostLabel.ifEmpty { "Tìm kiếm hoặc nhập URL" }
        }
        urlPillLabel.setTextColor(pal.textPrimary)
        urlPillLabel.background = GboardStyle.rounded(pal.bgTile, dp(16), pal.borderSubtle, dp(1))

        if (::webProgressBar.isInitialized) {
            val bg = ColorDrawable(Color.TRANSPARENT)
            val prog = ClipDrawable(ColorDrawable(pal.accent), Gravity.START, ClipDrawable.HORIZONTAL)
            webProgressBar.progressDrawable = LayerDrawable(arrayOf(bg, prog)).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
            }
        }
    }

    private fun refreshZoomBarVisual() {
        if (!::zoomControlBar.isInitialized) return
        zoomControlBar.setBackgroundColor(pal.bgSurface)
        btnZoomOut.setTextColor(pal.textPrimary)
        btnZoomOut.background = GboardStyle.stateRounded(pal.bgTile, pal.bgTilePressed, dp(10), pal.borderSubtle, dp(1))
        btnZoomIn.setTextColor(pal.textPrimary)
        btnZoomIn.background = GboardStyle.stateRounded(pal.bgTile, pal.bgTilePressed, dp(10), pal.borderSubtle, dp(1))
        zoomPctLabel.setTextColor(pal.textPrimary)
        zoomPctLabel.text = "$textZoomPct%"
        btnZoomReset.background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
        btnZoomClose.setTextColor(pal.textSecondary)
        btnZoomClose.background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)

        updatingZoomSeekBar = true
        val targetProgress = ((textZoomPct - BrowserStore.MIN_TEXT_ZOOM_PCT) / 5).coerceIn(0, zoomSeekBar.max)
        if (zoomSeekBar.progress != targetProgress) {
            zoomSeekBar.progress = targetProgress
        }
        updatingZoomSeekBar = false
    }

    private fun refreshTabsViewVisual() {
        if (!::tabsViewContainer.isInitialized) return
        tabsViewContainer.setBackgroundColor(pal.bgSurface)
        tabsHeaderTitle.setTextColor(pal.textPrimary)
        tabsHeaderTitle.text = "Các thẻ (${tabs.size})"
        btnTabsNewTab.setTextColor(pal.fgPill)
        btnTabsNewTab.background = GboardStyle.stateRounded(pal.bgPill, pal.bgPillPressed, dp(14))
        if (currentSubView == SubView.TABS) {
            renderTabsList()
        }
    }

    private fun refreshMenuVisuals() {
        if (!::menuCard.isInitialized) return
        menuCard.background = GboardStyle.rounded(pal.bgSurface, dp(14), pal.borderSubtle, dp(1))

        val tab = activeTab()
        val isTranslated = tab.url.isNotEmpty() && BrowserStore.isGoogleTranslateUrl(tab.url)
        val hasUrl = tab.url.isNotEmpty()

        val rowBg = GboardStyle.stateRounded(Color.TRANSPARENT, pal.bgTilePressed, dp(10))
        (menuNewTabText.parent as? View)?.background = rowBg
        (menuZoomText.parent as? View)?.background = GboardStyle.stateRounded(
            if (zoomBarVisible) pal.bgTile else Color.TRANSPARENT,
            pal.bgTilePressed,
            dp(10)
        )
        menuTranslateRow.background = GboardStyle.stateRounded(
            if (isTranslated) pal.bgTile else Color.TRANSPARENT,
            pal.bgTilePressed,
            dp(10)
        )
        (menuDesktopText.parent as? View)?.background = GboardStyle.stateRounded(
            if (tab.desktopMode) pal.bgTile else Color.TRANSPARENT,
            pal.bgTilePressed,
            dp(10)
        )
        menuReloadRow.background = rowBg
        menuCopyRow.background = rowBg

        menuNewTabText.setTextColor(pal.textPrimary)
        menuZoomText.setTextColor(pal.textPrimary)
        menuZoomBadge.text = "$textZoomPct%"
        menuZoomBadge.setTextColor(pal.accentSoft)
        menuZoomBadge.background = GboardStyle.rounded(pal.bgTile, dp(8))

        menuTranslateText.text = if (isTranslated) "Trang gốc" else "Dịch"
        menuTranslateText.setTextColor(
            when {
                isTranslated -> pal.accentSoft
                hasUrl -> pal.textPrimary
                else -> pal.textSecondary
            }
        )
        menuTranslateRow.isEnabled = hasUrl
        menuTranslateRow.alpha = if (hasUrl) 1f else 0.5f

        menuDesktopText.setTextColor(if (tab.desktopMode) pal.accentSoft else pal.textPrimary)
        menuDesktopCheck.visibility = if (tab.desktopMode) View.VISIBLE else View.GONE

        menuReloadText.setTextColor(if (hasUrl) pal.textPrimary else pal.textSecondary)
        menuReloadRow.isEnabled = hasUrl
        menuReloadRow.alpha = if (hasUrl) 1f else 0.5f

        menuCopyText.setTextColor(if (hasUrl) pal.textPrimary else pal.textSecondary)
        menuCopyRow.isEnabled = hasUrl
        menuCopyRow.alpha = if (hasUrl) 1f else 0.5f

        ensureMenuIcons()
    }

    private fun reloadActiveTab() {
        val tab = activeTab()
        val wv = tab.webView
        if (wv != null) {
            runCatching { wv.reload() }
        } else if (tab.url.isNotEmpty()) {
            loadUrlInActiveTab(tab.url, 0)
        }
    }

    private fun refreshTabCountBadges() {
        val count = tabs.size.coerceAtLeast(1)
        if (cachedIconColor != pal.textPrimary || cachedTabCountIcon == null || cachedTabCountValue != count) {
            cachedTabCountValue = count
            cachedTabCountIcon = GboardIcons.tabCountDrawable(count, pal.textPrimary, dp(20))
        }
        if (::btnWebTabSwitcher.isInitialized) {
            btnWebTabSwitcher.setImageDrawable(cachedTabCountIcon)
        }
        if (::btnSearchTabSwitcher.isInitialized) {
            btnSearchTabSwitcher.setImageDrawable(cachedTabCountIcon)
        }
        if (::tabsHeaderTitle.isInitialized) {
            tabsHeaderTitle.text = "Các thẻ ($count)"
        }
    }

    private fun ensureMenuIcons() {
        val iconSize = dp(18)
        val tab = activeTab()
        val isTranslated = tab.url.isNotEmpty() && BrowserStore.isGoogleTranslateUrl(tab.url)
        if (::menuNewTabIcon.isInitialized) {
            menuNewTabIcon.setImageDrawable(cachedNewTabIcon ?: GboardIcons.drawable(GboardIcons.Type.NEW_TAB, pal.textPrimary, iconSize))
        }
        if (::menuZoomIcon.isInitialized) {
            menuZoomIcon.setImageDrawable(cachedZoomIcon ?: GboardIcons.drawable(GboardIcons.Type.ZOOM_IN_MAGNIFIER, pal.textPrimary, iconSize))
        }
        if (::menuTranslateIcon.isInitialized) {
            val tColor = if (isTranslated) pal.accentSoft else pal.textPrimary
            menuTranslateIcon.setImageDrawable(
                if (isTranslated) GboardIcons.drawable(GboardIcons.Type.TRANSLATE, tColor, iconSize)
                else (cachedTranslateIcon ?: GboardIcons.drawable(GboardIcons.Type.TRANSLATE, tColor, iconSize))
            )
        }
        if (::menuDesktopIcon.isInitialized) {
            val dColor = if (tab.desktopMode) pal.accentSoft else pal.textPrimary
            menuDesktopIcon.setImageDrawable(
                if (tab.desktopMode) GboardIcons.drawable(GboardIcons.Type.DESKTOP_SITE, dColor, iconSize)
                else (cachedDesktopIcon ?: GboardIcons.drawable(GboardIcons.Type.DESKTOP_SITE, dColor, iconSize))
            )
        }
        if (::menuDesktopCheck.isInitialized) {
            menuDesktopCheck.setImageDrawable(cachedCheckIcon ?: GboardIcons.drawable(GboardIcons.Type.CHECK, pal.accentSoft, dp(16)))
        }
        if (::menuReloadIcon.isInitialized) {
            menuReloadIcon.setImageDrawable(cachedRefreshIcon ?: GboardIcons.drawable(GboardIcons.Type.REGENERATE, pal.textPrimary, iconSize))
        }
        if (::menuCopyIcon.isInitialized) {
            menuCopyIcon.setImageDrawable(cachedCopyIcon ?: GboardIcons.drawable(GboardIcons.Type.COPY, pal.textPrimary, iconSize))
        }
    }

    private fun ensureIconsUpdated() {
        if (cachedIconColor != pal.textPrimary || cachedBackChevronIcon == null) {
            cachedIconColor = pal.textPrimary
            cachedBackChevronIcon = GboardIcons.drawable(GboardIcons.Type.CHEVRON_LEFT, pal.textPrimary, dp(20))
            cachedHomeIcon = GboardIcons.drawable(GboardIcons.Type.HOME, pal.textPrimary, dp(19))
            cachedRefreshIcon = GboardIcons.drawable(GboardIcons.Type.REGENERATE, pal.textPrimary, dp(17))
            cachedCopyIcon = GboardIcons.drawable(GboardIcons.Type.COPY, pal.textPrimary, dp(17))
            cachedMoreVertIcon = GboardIcons.drawable(GboardIcons.Type.MORE_VERT, pal.textPrimary, dp(19))
            cachedNewTabIcon = GboardIcons.drawable(GboardIcons.Type.NEW_TAB, pal.textPrimary, dp(18))
            cachedZoomIcon = GboardIcons.drawable(GboardIcons.Type.ZOOM_IN_MAGNIFIER, pal.textPrimary, dp(18))
            cachedTranslateIcon = GboardIcons.drawable(GboardIcons.Type.TRANSLATE, pal.textPrimary, dp(18))
            cachedDesktopIcon = GboardIcons.drawable(GboardIcons.Type.DESKTOP_SITE, pal.textPrimary, dp(18))
            cachedResetIcon = GboardIcons.drawable(GboardIcons.Type.RESET, pal.textSecondary, dp(15))
            cachedCheckIcon = GboardIcons.drawable(GboardIcons.Type.CHECK, pal.accentSoft, dp(16))
            cachedBrowserIcon = GboardIcons.drawable(GboardIcons.Type.BROWSER, pal.accentSoft, dp(16))
            cachedTabCountValue = -1
        }
        if (::btnSearchBack.isInitialized) btnSearchBack.setImageDrawable(cachedBackChevronIcon)
        if (::btnTabsBack.isInitialized) btnTabsBack.setImageDrawable(cachedBackChevronIcon)
        if (::btnWebHome.isInitialized) btnWebHome.setImageDrawable(cachedHomeIcon)
        if (::btnWebMenu.isInitialized) btnWebMenu.setImageDrawable(cachedMoreVertIcon)
        if (::btnZoomReset.isInitialized) btnZoomReset.setImageDrawable(cachedResetIcon)
        refreshTabCountBadges()
        ensureMenuIcons()
    }
}
