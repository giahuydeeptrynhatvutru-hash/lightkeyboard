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

    enum class SubView {
        SEARCH_HOME,
        WEB_VIEW
    }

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

    private var currentUrl: String = ""
    private var currentPageTitle: String = ""
    private var originalBeforeTranslateUrl: String = ""
    private var currentScrollY: Int = 0
    private var pendingRestoreScrollY: Int = 0
    private var webViewCreated: Boolean = false
    private var webView: WebView? = null

    private var inlineTarget = KeyboardFeaturePanels.InputTarget.HOST_APP
    private var lastSearchEditSig: String = ""
    private var lastLoadedSuggestQuery: String = ""
    private var remoteSuggestions: List<String> = emptyList()

    private var cachedBackChevronIcon: Drawable? = null
    private var cachedRefreshIcon: Drawable? = null
    private var cachedCopyIcon: Drawable? = null
    private var cachedCloseIcon: Drawable? = null
    private var cachedTrashIcon: Drawable? = null
    private var cachedBrowserIcon: Drawable? = null
    private var cachedIconColor: Int = Int.MIN_VALUE

    // Views
    private lateinit var rootPanel: LinearLayout
    private lateinit var bodyFrame: FrameLayout

    // Search Home Views
    private lateinit var searchHomeContainer: LinearLayout
    private lateinit var btnSearchBack: ImageButton
    private lateinit var btnRememberChip: Button
    private lateinit var searchBarBox: LinearLayout
    private lateinit var searchScroll: MaxHeightScrollView
    private lateinit var searchDisplay: TextView
    private lateinit var btnClearSearch: TextView
    private lateinit var btnGoSearch: Button
    private lateinit var historySuggestScroll: ScrollView
    private lateinit var historySuggestCol: LinearLayout

    // Web View Views
    private lateinit var webContainerRoot: LinearLayout
    private lateinit var btnWebBack: ImageButton
    private lateinit var btnWebReload: ImageButton
    private lateinit var urlPillLabel: TextView
    private lateinit var btnTranslatePage: Button
    private lateinit var btnCopyUrl: ImageButton
    private lateinit var btnCloseBrowser: ImageButton
    private lateinit var webProgressBar: ProgressBar
    private lateinit var webHostFrame: FrameLayout
    private lateinit var webFallbackLabel: TextView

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

    fun buildPanel(): LinearLayout {
        panelHeightDp = KeyboardPrefs.getBrowserHeightDp(context)

        rootPanel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.bgSurface)
            setPadding(dp(10), dp(4), dp(10), dp(8))
        }

        // Smooth top drag handle for height resizing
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
                        val chromePx = (rootPanel.height - dragStartBodyPx).coerceAtLeast(dp(44))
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

        val match = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        bodyFrame.addView(searchHomeContainer, match)
        bodyFrame.addView(webContainerRoot, match)

        rootPanel.addView(bodyFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(panelHeightDp)
        ))

        applySubViewVisibility()
        return rootPanel
    }

    private fun buildSearchHomeView() {
        searchHomeContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GboardStyle.rounded(pal.bgCanvas, dp(14), pal.borderSubtle, dp(1))
            setPadding(dp(8), dp(6), dp(8), dp(8))
        }

        // Header Row: [<-] [Trình duyệt] [Nhớ: Bật/Tắt] [Xoá]
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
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
        headerRow.addView(btnSearchBack, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(4) })

        val titleTv = TextView(context).apply {
            text = "Trình duyệt"
            setTextColor(pal.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
        }
        headerRow.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        btnRememberChip = Button(context).apply {
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener {
                val next = !BrowserStore.isRememberSessionEnabled(context)
                BrowserStore.setRememberSessionEnabled(context, next)
                if (!next) {
                    BrowserStore.clearSessionState(context)
                } else {
                    persistSessionSnapshot()
                }
                refreshRememberChipVisual()
            }
        }
        headerRow.addView(btnRememberChip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(28)
        ).apply { marginEnd = dp(6) })

        val btnClearAll = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Xoá bộ nhớ trình duyệt"
            tag = "btn_clear_browser_memory"
            setOnClickListener {
                BrowserStore.clearAllBrowserMemory(context)
                remoteSuggestions = emptyList()
                renderSearchLists()
                Toast.makeText(context, "Đã xoá lịch sử trình duyệt", Toast.LENGTH_SHORT).show()
            }
        }
        headerRow.addView(btnClearAll, LinearLayout.LayoutParams(dp(32), dp(32)))
        searchHomeContainer.addView(headerRow)

        // Google-style inline Search Box: [G] [Search Text Input] [×] [Tìm]
        searchBarBox = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(6), dp(4))
            setOnClickListener {
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
            }
        }

        val gBadge = TextView(context).apply {
            text = "G"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(Typeface.DEFAULT_BOLD)
            background = GboardStyle.rounded(Color.parseColor("#4285F4"), dp(13))
        }
        searchBarBox.addView(gBadge, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) })

        searchScroll = MaxHeightScrollView(context, dp(56))
        searchDisplay = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 2
            ellipsize = null
            setPadding(0, dp(4), dp(4), dp(4))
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
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setOnClickListener {
                searchBuffer.clear()
                remoteSuggestions = emptyList()
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
                renderSearchLists()
            }
        }
        searchBarBox.addView(btnClearSearch)

        btnGoSearch = Button(context).apply {
            text = "Tìm"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setOnClickListener { submitSearchOrUrl() }
        }
        searchBarBox.addView(btnGoSearch, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(30)
        ).apply { marginStart = dp(4) })

        searchHomeContainer.addView(searchBarBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

        // History + Live Suggestions Scroll List
        historySuggestScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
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
            background = GboardStyle.rounded(pal.bgCanvas, dp(14), pal.borderSubtle, dp(1))
            clipChildren = true
        }

        // Browser Toolbar: [<-] [↻] [domain / URL pill] [Dịch] [Chép] [×]
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(pal.bgSurface)
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }

        btnWebBack = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Quay lại trang trước"
            setOnClickListener { navigateBackOrSearchHome() }
        }
        topBar.addView(btnWebBack, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(2) })

        btnWebReload = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Tải lại trang"
            setOnClickListener {
                val wv = webView
                if (wv != null) {
                    wv.reload()
                } else if (currentUrl.isNotEmpty()) {
                    loadUrlInWebView(currentUrl, 0)
                }
            }
        }
        topBar.addView(btnWebReload, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(4) })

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
        topBar.addView(urlPillLabel, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(4) })

        btnTranslatePage = Button(context).apply {
            text = "Dịch"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(9), dp(3), dp(9), dp(3))
            setOnClickListener { toggleTranslateCurrentPage() }
        }
        topBar.addView(btnTranslatePage, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(28)
        ).apply { marginEnd = dp(2) })

        btnCopyUrl = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Sao chép liên kết"
            setOnClickListener { copyCurrentUrl() }
        }
        topBar.addView(btnCopyUrl, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(2) })

        btnCloseBrowser = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Đóng trình duyệt"
            setOnClickListener {
                persistSessionSnapshot()
                host.onCloseTopPanel()
            }
        }
        topBar.addView(btnCloseBrowser, LinearLayout.LayoutParams(dp(32), dp(32)))

        webContainerRoot.addView(topBar, LinearLayout.LayoutParams(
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
        refreshRememberChipVisual()
        refreshSearchBarVisual()
        refreshWebBarVisual()
    }

    fun onPanelOpened() {
        refreshState()
        val session = BrowserStore.getSessionState(context)
        if (session.rememberEnabled && session.lastWasWebView && session.lastUrl.isNotEmpty()) {
            switchToSubView(SubView.WEB_VIEW)
            if (!webViewCreated || currentUrl.isEmpty()) {
                loadUrlInWebView(session.lastUrl, session.lastScrollY)
            } else {
                refreshWebBarVisual()
            }
        } else {
            switchToSubView(SubView.SEARCH_HOME)
            renderSearchLists()
        }
    }

    fun onPanelClosedOrHidden() {
        mainHandler.removeCallbacks(debouncedSuggestRunnable)
        mainHandler.removeCallbacks(debouncedScrollSaveRunnable)
        BrowserStore.cancelPendingSuggestions()
        persistSessionSnapshot()
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        BrowserStore.cancelPendingSuggestions()
        persistSessionSnapshot()
        webView?.let { wv ->
            runCatching {
                wv.stopLoading()
                webHostFrame.removeView(wv)
                wv.destroy()
            }
        }
        webView = null
        webViewCreated = false
    }

    fun submitSearchOrUrl() {
        val raw = searchBuffer.fullText().trim()
        if (raw.isEmpty()) return
        BrowserStore.recordSearch(context, raw)
        val url = BrowserStore.normalizeInputToUrl(raw)
        originalBeforeTranslateUrl = ""
        switchToSubView(SubView.WEB_VIEW)
        host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
        loadUrlInWebView(url, 0)
    }

    fun handleWebEnterKey() {
        val wv = webView ?: return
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
        val wv = webView ?: return
        val valueJson = JSONObject.quote(webFieldBuffer.fullText())
        runCatching {
            wv.evaluateJavascript(
                "(function(){var a=document.activeElement;if(a&&(a.tagName==='INPUT'||a.tagName==='TEXTAREA')){var proto=Object.getOwnPropertyDescriptor(a.tagName==='TEXTAREA'?window.HTMLTextAreaElement.prototype:window.HTMLInputElement.prototype,'value');if(proto&&proto.set){proto.set.call(a,$valueJson);}else{a.value=$valueJson;}a.dispatchEvent(new Event('input',{bubbles:true}));}else if(a&&a.isContentEditable){a.innerText=$valueJson;a.dispatchEvent(new Event('input',{bubbles:true}));}})();",
                null
            )
        }
    }

    private fun switchToSubView(next: SubView) {
        currentSubView = next
        applySubViewVisibility()
        if (next == SubView.SEARCH_HOME) {
            renderSearchLists()
        } else {
            refreshWebBarVisual()
        }
    }

    private fun applySubViewVisibility() {
        if (!::searchHomeContainer.isInitialized || !::webContainerRoot.isInitialized) return
        searchHomeContainer.visibility = if (currentSubView == SubView.SEARCH_HOME) View.VISIBLE else View.GONE
        webContainerRoot.visibility = if (currentSubView == SubView.WEB_VIEW) View.VISIBLE else View.GONE
    }

    private fun openSearchFromWebBar() {
        if (currentUrl.isNotEmpty()) {
            searchBuffer.setText(currentUrl)
        }
        switchToSubView(SubView.SEARCH_HOME)
        host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_BROWSER)
    }

    private fun navigateBackOrSearchHome() {
        val wv = webView
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            persistSessionSnapshot()
            host.onCloseTopPanel()
        }
    }

    private fun toggleTranslateCurrentPage() {
        if (currentUrl.isEmpty()) return
        if (BrowserStore.isGoogleTranslateUrl(currentUrl)) {
            val orig = originalBeforeTranslateUrl.ifEmpty { return }
            loadUrlInWebView(orig, 0)
        } else {
            originalBeforeTranslateUrl = currentUrl
            loadUrlInWebView(BrowserStore.toGoogleTranslateUrl(currentUrl), 0)
        }
    }

    private fun copyCurrentUrl() {
        val textToCopy = currentUrl.ifEmpty { searchBuffer.fullText().trim() }
        if (textToCopy.isEmpty()) return
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("LightKeyboard", textToCopy))
            clipboardStore.add(textToCopy)
            Toast.makeText(context, "Đã sao chép liên kết", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadUrlInWebView(url: String, restoreScrollY: Int) {
        currentUrl = url
        currentPageTitle = BrowserStore.displayHost(url)
        pendingRestoreScrollY = restoreScrollY.coerceAtLeast(0)
        refreshWebBarVisual()

        BrowserStore.saveSessionState(
            context = context,
            url = url,
            title = currentPageTitle,
            scrollY = restoreScrollY,
            isWebViewActive = true
        )

        val wv = ensureWebView()
        if (wv != null) {
            webFallbackLabel.visibility = View.GONE
            runCatching { wv.loadUrl(url) }
        } else {
            webFallbackLabel.text = "Trình duyệt sẵn sàng: $url"
            webFallbackLabel.visibility = View.VISIBLE
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun ensureWebView(): WebView? {
        webView?.let { return it }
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
                    loadsImagesAutomatically = true
                    setSupportMultipleWindows(false)
                    javaScriptCanOpenWindowsAutomatically = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        safeBrowsingEnabled = false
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
                            currentUrl = url
                            refreshWebBarVisual()
                        }
                        webProgressBar.visibility = View.VISIBLE
                        webProgressBar.progress = 15
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        webProgressBar.visibility = View.GONE
                        val resolvedUrl = url ?: currentUrl
                        currentUrl = resolvedUrl
                        currentPageTitle = view?.title?.takeIf { it.isNotBlank() } ?: BrowserStore.displayHost(resolvedUrl)
                        refreshWebBarVisual()
                        BrowserStore.recordVisitedPage(context, resolvedUrl, currentPageTitle)
                        BrowserStore.saveSessionState(
                            context = context,
                            url = resolvedUrl,
                            title = currentPageTitle,
                            scrollY = pendingRestoreScrollY.takeIf { it > 0 } ?: (view?.scrollY ?: 0),
                            isWebViewActive = true
                        )
                        if (pendingRestoreScrollY > 0 && view != null) {
                            val restoreY = pendingRestoreScrollY
                            pendingRestoreScrollY = 0
                            view.postDelayed({ view.scrollTo(0, restoreY) }, 80L)
                        }
                        injectFastInputBridgeJs(view)
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        webProgressBar.progress = newProgress.coerceIn(0, 100)
                        if (newProgress >= 100) {
                            webProgressBar.visibility = View.GONE
                        } else if (webProgressBar.visibility != View.VISIBLE) {
                            webProgressBar.visibility = View.VISIBLE
                        }
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        if (!title.isNullOrBlank()) {
                            currentPageTitle = title
                            refreshWebBarVisual()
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
                        currentScrollY = scrollY
                        mainHandler.removeCallbacks(debouncedScrollSaveRunnable)
                        mainHandler.postDelayed(debouncedScrollSaveRunnable, 240L)
                    }
                }
            }
        }.getOrNull()

        if (created != null) {
            webView = created
            webViewCreated = true
            webHostFrame.addView(created, 0, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        return created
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
        val wvScroll = webView?.scrollY ?: currentScrollY
        currentScrollY = wvScroll
        if (currentUrl.isNotEmpty() || currentSubView == SubView.WEB_VIEW) {
            BrowserStore.saveSessionState(
                context = context,
                url = currentUrl,
                title = currentPageTitle,
                scrollY = wvScroll,
                isWebViewActive = currentSubView == SubView.WEB_VIEW && currentUrl.isNotEmpty()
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
                originalBeforeTranslateUrl = ""
                switchToSubView(SubView.WEB_VIEW)
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
                loadUrlInWebView(page.url, 0)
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

    private fun refreshRememberChipVisual() {
        if (!::btnRememberChip.isInitialized) return
        val enabled = BrowserStore.isRememberSessionEnabled(context)
        btnRememberChip.text = if (enabled) "Nhớ: Bật" else "Nhớ: Tắt"
        btnRememberChip.setTextColor(if (enabled) pal.fgPill else pal.textSecondary)
        btnRememberChip.background = if (enabled) {
            GboardStyle.stateRounded(pal.bgPill, pal.bgPillPressed, dp(14))
        } else {
            GboardStyle.stateRounded(pal.bgTile, pal.bgTilePressed, dp(14), pal.borderSubtle, dp(1))
        }
    }

    private fun refreshSearchBarVisual() {
        if (!::searchBarBox.isInitialized) return
        val focused = inlineTarget == KeyboardFeaturePanels.InputTarget.INLINE_BROWSER
        searchBarBox.background = GboardStyle.rounded(
            fillColor = pal.bgTile,
            radiusPx = dp(20),
            strokeColor = if (focused) pal.accentSoft else pal.borderSubtle,
            strokePx = dp(1)
        )
        if (::btnGoSearch.isInitialized) {
            btnGoSearch.setTextColor(pal.fgPill)
            btnGoSearch.background = GboardStyle.stateRounded(pal.bgPill, pal.bgPillPressed, dp(15))
        }
    }

    private fun refreshWebBarVisual() {
        if (!::urlPillLabel.isInitialized) return
        val hostLabel = BrowserStore.displayHost(currentUrl)
        urlPillLabel.text = if (currentPageTitle.isNotEmpty() && currentPageTitle != hostLabel) {
            "$hostLabel · $currentPageTitle"
        } else {
            hostLabel.ifEmpty { "Tìm kiếm hoặc nhập URL" }
        }
        urlPillLabel.setTextColor(pal.textPrimary)
        urlPillLabel.background = GboardStyle.rounded(pal.bgTile, dp(16), pal.borderSubtle, dp(1))

        if (::btnTranslatePage.isInitialized) {
            val isTranslated = currentUrl.isNotEmpty() && BrowserStore.isGoogleTranslateUrl(currentUrl)
            btnTranslatePage.text = if (isTranslated) "Gốc" else "Dịch"
            btnTranslatePage.setTextColor(if (isTranslated) pal.fgPill else pal.textPrimary)
            btnTranslatePage.background = if (isTranslated) {
                GboardStyle.stateRounded(pal.bgPill, pal.bgPillPressed, dp(14))
            } else {
                GboardStyle.stateRounded(pal.bgTile, pal.bgTilePressed, dp(14), pal.borderSubtle, dp(1))
            }
        }

        if (::webProgressBar.isInitialized) {
            val bg = ColorDrawable(Color.TRANSPARENT)
            val prog = ClipDrawable(ColorDrawable(pal.accent), Gravity.START, ClipDrawable.HORIZONTAL)
            webProgressBar.progressDrawable = LayerDrawable(arrayOf(bg, prog)).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
            }
        }
    }

    private fun ensureIconsUpdated() {
        if (cachedIconColor != pal.textPrimary || cachedBackChevronIcon == null) {
            cachedIconColor = pal.textPrimary
            cachedBackChevronIcon = GboardIcons.drawable(GboardIcons.Type.CHEVRON_LEFT, pal.textPrimary, dp(18))
            cachedRefreshIcon = GboardIcons.drawable(GboardIcons.Type.REGENERATE, pal.textPrimary, dp(16))
            cachedCopyIcon = GboardIcons.drawable(GboardIcons.Type.COPY, pal.textPrimary, dp(16))
            cachedCloseIcon = GboardIcons.drawable(GboardIcons.Type.CLOSE, pal.textPrimary, dp(15))
            cachedTrashIcon = GboardIcons.drawable(GboardIcons.Type.TRASH, pal.textSecondary, dp(16))
            cachedBrowserIcon = GboardIcons.drawable(GboardIcons.Type.BROWSER, pal.accentSoft, dp(16))
        }
        if (::btnSearchBack.isInitialized) btnSearchBack.setImageDrawable(cachedBackChevronIcon)
        if (::btnWebBack.isInitialized) btnWebBack.setImageDrawable(cachedBackChevronIcon)
        if (::btnWebReload.isInitialized) btnWebReload.setImageDrawable(cachedRefreshIcon)
        if (::btnCopyUrl.isInitialized) btnCopyUrl.setImageDrawable(cachedCopyIcon)
        if (::btnCloseBrowser.isInitialized) btnCloseBrowser.setImageDrawable(cachedCloseIcon)
        if (::searchHomeContainer.isInitialized) {
            searchHomeContainer.findViewWithTag<ImageButton>("btn_clear_browser_memory")?.setImageDrawable(cachedTrashIcon)
        }
    }
}
