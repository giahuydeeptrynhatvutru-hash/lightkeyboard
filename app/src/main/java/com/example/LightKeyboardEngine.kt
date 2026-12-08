package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * Shared full-featured LightKeyboard UI and typing engine used by both
 * [KeyboardService] (system IME) and [PinnedKeyboardOverlayService] (on-screen pinned keyboard).
 */
class LightKeyboardEngine(
    private val context: Context,
    private val bridge: HostBridge
) : KeyboardFeaturePanels.HostCallbacks {

    interface HostBridge {
        val isOverlayMode: Boolean
        fun currentInputConnection(): InputConnection?
        fun currentEditorInfo(): EditorInfo?
        fun sendDownUpKey(keyCode: Int)
        fun recreateRootView(newRoot: View)
        fun hideKeyboardForScreenTool() {}
    }

    internal enum class KeyboardPage {
        ABC,
        SYM1,
        SYM2,
        NUMPAD
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    // Fast Vietnamese Telex session & state
    private val telexSession = Telex.Session()
    private val overlayScratchBuffer = InlineTextBuffer()
    private var isVietnameseMode = true
    private var isShiftOn = false
    private var manualShiftOverride = false
    private var justCommittedSeparator = false
    private var justEndedSentencePunct = false
    private var cachedEnWord = ""
    private var pendingComposingUpdates = 0
    private var currentPage = KeyboardPage.ABC
    private var activeTopPanel = KeyboardFeaturePanels.PanelMode.NONE
    private var activeLowerPanel = KeyboardFeaturePanels.PanelMode.NONE
    private var lowerPanelReturnToHub = false
    internal var activePanel = KeyboardFeaturePanels.PanelMode.NONE
        private set
    private var inputTarget = KeyboardFeaturePanels.InputTarget.HOST_APP

    // Prediction state
    private var lastCommittedPrevWord: String = ""
    private var suggestionsDismissedForToken = false
    private var activeSuggestions: List<TypingIntelligenceEngine.SuggestionChip> = emptyList()
    private var lastSuggestionStripShown: Boolean? = null

    // Settings synced with KeyboardPrefs
    private var keyHeightDp = KeyboardPrefs.DEFAULT_KEY_HEIGHT_DP
    private var bottomOffsetDp = 0
    private var leftInsetDp = 0
    private var rightInsetDp = 0
    private var navBottomInsetPx = 0
    private var showNumberRow = false
    private var showKeyHints = true
    private var dedicatedEmojiKey = false
    private var keyboardMode = KeyboardPrefs.MODE_STANDARD
    private var oneHandedSide = "right"
    private var keyCornerRadiusDp = KeyboardPrefs.DEFAULT_CORNER_RADIUS_DP
    private var keyFontFamily = "system"
    private var keyFontSizeSp = KeyboardPrefs.DEFAULT_FONT_SIZE_SP
    private var keyTypeface: Typeface = Typeface.DEFAULT
    private var themeSignature = ""
    private var palette: KeyboardTheme.Palette = KeyboardTheme.resolve(context)

    // Dependencies
    internal lateinit var clipboardManager: ClipboardManager
    internal lateinit var clipboardStore: ClipboardStore
    internal lateinit var featurePanels: KeyboardFeaturePanels
    internal var dragController: KeyboardDragController? = null
    internal var resizeOverlayHelper: KeyboardResizeOverlay? = null

    @Volatile
    private var isDestroyed = false
    internal var isInputViewBuilt = false
        private set

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        mainHandler.post {
            if (!isDestroyed) {
                captureCurrentClipboard()
            }
        }
    }

    // Root & panels
    internal lateinit var rootContainer: FrameLayout
    internal lateinit var mainKeyboardColumn: LinearLayout
    internal lateinit var keyboardBodyHostRow: LinearLayout
    internal lateinit var oneHandedLeftGutter: LinearLayout
    internal lateinit var oneHandedRightGutter: LinearLayout
    internal lateinit var keyboardBodyStack: FrameLayout
    internal lateinit var floatingHandleBar: LinearLayout
    internal lateinit var keyPopupLayer: FrameLayout
    internal lateinit var keyPopupBubble: TextView
    internal lateinit var dragGhostLayer: FrameLayout
    internal lateinit var topPanelSlot: FrameLayout
    internal lateinit var toolbarContainer: LinearLayout
    internal lateinit var toolbarCenterSlot: FrameLayout
    internal lateinit var toolbarSlotsRow: LinearLayout
    internal lateinit var toolbarPanelTitleView: TextView
    internal lateinit var suggestionStripRow: LinearLayout
    internal lateinit var suggestionChipsRow: LinearLayout
    internal lateinit var lowerDeckFrame: FrameLayout
    internal lateinit var keyboardDeckContainer: LinearLayout
    internal lateinit var hubPanel: LinearLayout
    internal lateinit var emojiPanel: LinearLayout
    internal lateinit var clipboardPanel: LinearLayout
    internal lateinit var textEditPanel: LinearLayout
    internal lateinit var soundHapticPanel: LinearLayout
    internal lateinit var fontSizePanel: LinearLayout
    internal lateinit var modePanel: LinearLayout
    internal lateinit var languagePanel: LinearLayout
    internal lateinit var translateLangPickerPanel: FrameLayout
    internal lateinit var resizeOverlayView: FrameLayout
    internal lateinit var translatePanel: LinearLayout
    internal lateinit var aiPanel: LinearLayout
    internal lateinit var notebookPanel: LinearLayout
    internal lateinit var browserPanel: LinearLayout

    // Optional overlay scratch bar (shown ONLY in pinned overlay mode when user types with no top panel open)
    private var overlayScratchBar: LinearLayout? = null
    private var overlayScratchScroll: MaxHeightScrollView? = null
    private var overlayScratchDisplay: TextView? = null
    private var lastOverlayScratchSig = ""

    private var isPanelDragSession = false
    private var dragRestingTopOffsetPx = 0
    private var isResizeDragActive = false
    private var resizeBaseWidthPx = 0
    private var resizeBaseHeightPx = 0

    // Page containers inside keyboardDeckContainer
    internal lateinit var pageAbcView: LinearLayout
    internal lateinit var pageSym1View: LinearLayout
    internal lateinit var pageSym2View: LinearLayout
    internal lateinit var pageNumpadView: LinearLayout

    // Toolbar controls & dynamic pinned items
    internal lateinit var btnGridMenu: ImageButton
    internal lateinit var btnRightQuickPin: ImageButton
    private val toolbarItemViews = mutableMapOf<String, View>()
    internal var rightPinIdleBg: Drawable? = null
    private var rightPinActiveBg: Drawable? = null
    private var rightPinDragHoverBg: Drawable? = null
    private var rightPinDragReadyBg: Drawable? = null

    // Cached drawables & reusable views for zero-allocation key transitions
    private var shiftOffBg: Drawable? = null
    private var shiftOnBg: Drawable? = null
    private var shiftOffIcon: Drawable? = null
    private var shiftOnIcon: Drawable? = null
    private var gridIconDrawable: Drawable? = null
    private var closeIconDrawable: Drawable? = null
    internal var gridIdleBg: Drawable? = null
    private var gridCloseBg: Drawable? = null
    private var popupBgDrawable: Drawable? = null
    private var popupTypeface: Typeface = Typeface.DEFAULT_BOLD
    private var popupVisible = false
    private var cachedPopupWidthPx = 0
    private var cachedBgBitmap: Bitmap? = null
    private var cachedBgScrimDrawable: Drawable? = null
    private var cachedFloatingBgDrawable: Drawable? = null
    private var lastRootBgKey: String? = null
    private var lastAppliedKeyHeightDp: Int = -1
    private var lastToolbarSignature: String = ""
    private var lastToolbarIndicatorKey: String = ""

    private val suggestionSlotViews = ArrayList<TextView>(3)
    private val suggestionDividerViews = ArrayList<View>(2)

    private sealed class KeySpec {
        class Letter(val baseChar: Char, val digitHint: Char? = null) : KeySpec()
        class Tap(
            val isModifier: Boolean = false,
            val popupLabelProvider: (() -> String?)? = null,
            val onTap: () -> Unit
        ) : KeySpec()
        object Space : KeySpec()
        object Backspace : KeySpec()
    }

    private class ActiveTouchPointer(
        val pointerId: Int,
        val view: View,
        val spec: KeySpec,
        val downX: Float,
        val downY: Float,
        var lastStepX: Float = downX,
        var committed: Boolean = false,
        var cancelled: Boolean = false,
        var longPressTriggered: Boolean = false,
        var cursorMode: Boolean = false,
        var swipeDeleteMode: Boolean = false,
        var swipeSelectedCount: Int = 0,
        var initialCursorEnd: Int = -1,
        var pendingTask: Runnable? = null
    )

    private val keySpecs = HashMap<View, KeySpec>(128)
    private val activePointers = LinkedHashMap<Int, ActiveTouchPointer>(4)
    private val hideKeyPopupRunnable = Runnable { hideKeyPopupImmediate() }

    internal val abcLetterViews = mutableListOf<Pair<TextView, Char>>()
    private val fontSizeResizableKeys = mutableListOf<Pair<TextView, Float>>()
    private var btnShiftKey: ImageButton? = null
    private var btnAbcSpaceKey: TextView? = null
    private val resizableAbcKeyTargets = mutableListOf<Pair<View, Float>>()

    private val backspaceRepeatRunnable = object : Runnable {
        override fun run() {
            performBackspace()
            mainHandler.postDelayed(this, 48L)
        }
    }

    fun initialize() {
        KeyboardPrefs.installCrashLogger(context)
        KeyboardFeedbackManager.warmUp(context)
        isDestroyed = false
        clipboardStore = ClipboardStore(context).apply { load() }
        clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        try {
            clipboardManager.addPrimaryClipChangedListener(clipChangedListener)
        } catch (_: Throwable) {
        }
        featurePanels = KeyboardFeaturePanels(context, clipboardStore, this)
    }

    fun destroy() {
        isDestroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        if (::featurePanels.isInitialized) {
            featurePanels.stopInlineCursorBlink()
            featurePanels.destroyBrowserPanel()
        }
        if (::clipboardManager.isInitialized) {
            try {
                clipboardManager.removePrimaryClipChangedListener(clipChangedListener)
            } catch (_: Throwable) {
            }
        }
    }

    fun buildInputView(): View {
        isInputViewBuilt = false
        keyHeightDp = KeyboardPrefs.getKeyHeightDp(context)
        bottomOffsetDp = KeyboardPrefs.getKeyboardBottomOffsetDp(context)
        leftInsetDp = KeyboardPrefs.getKeyboardLeftInsetDp(context)
        rightInsetDp = KeyboardPrefs.getKeyboardRightInsetDp(context)
        showNumberRow = KeyboardPrefs.isShowNumberRow(context)
        showKeyHints = KeyboardPrefs.isShowKeyHints(context)
        dedicatedEmojiKey = KeyboardPrefs.isDedicatedEmojiKey(context)
        keyboardMode = KeyboardPrefs.getKeyboardMode(context)
        oneHandedSide = KeyboardPrefs.getOneHandedSide(context)
        keyCornerRadiusDp = KeyboardPrefs.getKeyCornerRadiusDp(context)
        keyFontFamily = KeyboardPrefs.getKeyFontFamily(context)
        keyFontSizeSp = KeyboardPrefs.getKeyFontSizeSp(context)
        keyTypeface = KeyboardFonts.resolveTypeface(context, keyFontFamily)
        isVietnameseMode = KeyboardPrefs.isVietnameseEnabled(context)
        themeSignature = KeyboardPrefs.getThemeSignature(context)
        palette = KeyboardTheme.resolve(context)
        KeyboardFeedbackManager.warmUp(context)
        if (::featurePanels.isInitialized) {
            featurePanels.reloadPalette()
        }
        prepareCachedDrawables()

        rootContainer = FrameLayout(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            clipChildren = false
            clipToPadding = false
        }

        mainKeyboardColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        if (Build.VERSION.SDK_INT >= 35 && !bridge.isOverlayMode) {
            mainKeyboardColumn.setOnApplyWindowInsetsListener { _, insets ->
                val nav = insets.getInsets(WindowInsets.Type.navigationBars())
                navBottomInsetPx = nav.bottom
                applyKeyboardGeometry()
                insets
            }
        }

        if (bridge.isOverlayMode) {
            overlayScratchBar = buildOverlayScratchBar().apply { visibility = View.GONE }
            mainKeyboardColumn.addView(overlayScratchBar)
        }

        topPanelSlot = FrameLayout(context)
        translatePanel = featurePanels.buildTranslatePanel().apply { visibility = View.GONE }
        aiPanel = featurePanels.buildAiPanel().apply { visibility = View.GONE }
        notebookPanel = featurePanels.buildNotebookPanel().apply { visibility = View.GONE }
        browserPanel = featurePanels.buildBrowserPanel().apply { visibility = View.GONE }
        val topBottomLp = {
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        topPanelSlot.addView(translatePanel, topBottomLp())
        topPanelSlot.addView(aiPanel, topBottomLp())
        topPanelSlot.addView(notebookPanel, topBottomLp())
        topPanelSlot.addView(browserPanel, topBottomLp())
        mainKeyboardColumn.addView(topPanelSlot)

        keyboardBodyStack = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }
        val keyboardBodyColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        toolbarContainer = buildToolbar()
        keyboardBodyColumn.addView(toolbarContainer)

        lowerDeckFrame = FrameLayout(context).apply {
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
        }

        keyboardDeckContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        buildAllKeyboardPages()
        lowerDeckFrame.addView(keyboardDeckContainer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        hubPanel = featurePanels.buildHubPanel().apply { visibility = View.GONE }
        emojiPanel = featurePanels.buildEmojiPanel().apply { visibility = View.GONE }
        clipboardPanel = featurePanels.buildClipboardPanel().apply { visibility = View.GONE }
        textEditPanel = featurePanels.buildTextEditPanel().apply { visibility = View.GONE }
        soundHapticPanel = featurePanels.buildSoundHapticPanel().apply { visibility = View.GONE }
        fontSizePanel = featurePanels.buildFontSizePanel().apply { visibility = View.GONE }
        modePanel = featurePanels.buildModePanel().apply { visibility = View.GONE }
        languagePanel = featurePanels.buildLanguagePanel().apply { visibility = View.GONE }
        translateLangPickerPanel = featurePanels.buildTranslateLangPickerPanel().apply { visibility = View.GONE }

        val matchParent = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        lowerDeckFrame.addView(hubPanel, matchParent)
        lowerDeckFrame.addView(emojiPanel, matchParent)
        lowerDeckFrame.addView(clipboardPanel, matchParent)
        lowerDeckFrame.addView(textEditPanel, matchParent)
        lowerDeckFrame.addView(soundHapticPanel, matchParent)
        lowerDeckFrame.addView(fontSizePanel, matchParent)
        lowerDeckFrame.addView(modePanel, matchParent)
        lowerDeckFrame.addView(languagePanel, matchParent)
        lowerDeckFrame.addView(translateLangPickerPanel, matchParent)

        keyboardBodyColumn.addView(
            lowerDeckFrame,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, computeDeckHeightPx())
        )
        floatingHandleBar = buildFloatingHandleBar().apply { visibility = View.GONE }
        keyboardBodyColumn.addView(floatingHandleBar)
        keyboardBodyStack.addView(keyboardBodyColumn, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        resizeOverlayHelper = KeyboardResizeOverlay(
            context = context,
            getPalette = { palette },
            getGeometry = {
                KeyboardResizeOverlay.Geometry(
                    heightDp = keyHeightDp,
                    bottomOffsetDp = bottomOffsetDp,
                    leftInsetDp = leftInsetDp,
                    rightInsetDp = rightInsetDp
                )
            },
            onPreviewGeometry = { startGeom, previewGeom ->
                applyResizeVisualTransform(startGeom, previewGeom)
            },
            onCommitGeometry = { geom ->
                resetResizeVisualTransform()
                keyHeightDp = geom.heightDp
                bottomOffsetDp = geom.bottomOffsetDp
                leftInsetDp = geom.leftInsetDp
                rightInsetDp = geom.rightInsetDp
                KeyboardPrefs.setKeyHeightDp(context, keyHeightDp)
                KeyboardPrefs.setKeyboardBottomOffsetDp(context, bottomOffsetDp)
                KeyboardPrefs.setKeyboardLeftInsetDp(context, leftInsetDp)
                KeyboardPrefs.setKeyboardRightInsetDp(context, rightInsetDp)
                applyKeyHeights()
                applyKeyboardGeometry()
            },
            onResetGeometry = {
                resetResizeVisualTransform()
                KeyboardPrefs.resetKeyboardGeometry(context)
                keyHeightDp = KeyboardPrefs.DEFAULT_KEY_HEIGHT_DP
                bottomOffsetDp = 0
                leftInsetDp = 0
                rightInsetDp = 0
                applyKeyHeights()
                applyKeyboardGeometry()
            },
            onDone = {
                resetResizeVisualTransform()
                KeyboardPrefs.setKeyHeightDp(context, keyHeightDp)
                KeyboardPrefs.setKeyboardBottomOffsetDp(context, bottomOffsetDp)
                KeyboardPrefs.setKeyboardLeftInsetDp(context, leftInsetDp)
                KeyboardPrefs.setKeyboardRightInsetDp(context, rightInsetDp)
                onCloseLowerPanel()
            },
            onDragActiveChanged = { active ->
                isResizeDragActive = active
                if (active && ::keyboardBodyStack.isInitialized) {
                    resizeBaseWidthPx = keyboardBodyStack.width
                    resizeBaseHeightPx = keyboardBodyStack.height
                }
            }
        )
        resizeOverlayView = resizeOverlayHelper!!.buildView().apply { visibility = View.GONE }
        keyboardBodyStack.addView(resizeOverlayView, matchParent)

        keyboardBodyHostRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            clipChildren = false
            clipToPadding = false
        }
        oneHandedLeftGutter = buildOneHandedGutter(isLeftGutter = true).apply { visibility = View.GONE }
        oneHandedRightGutter = buildOneHandedGutter(isLeftGutter = false).apply { visibility = View.GONE }
        keyboardBodyHostRow.addView(oneHandedLeftGutter, LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT))
        keyboardBodyHostRow.addView(keyboardBodyStack, LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1f
        ))
        keyboardBodyHostRow.addView(oneHandedRightGutter, LinearLayout.LayoutParams(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT))

        mainKeyboardColumn.addView(keyboardBodyHostRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        applyKeyboardModeVisuals()
        applyRootBackground()
        applyKeyboardGeometry()

        rootContainer.addView(mainKeyboardColumn, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        keyPopupLayer = FrameLayout(context).apply {
            isClickable = false
            isFocusable = false
        }
        popupVisible = false
        cachedPopupWidthPx = dp(46)
        keyPopupBubble = TextView(context).apply {
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = popupTypeface
            gravity = Gravity.CENTER
            background = popupBgDrawable
            elevation = dp(8).toFloat()
            visibility = View.GONE
        }
        keyPopupLayer.addView(keyPopupBubble, FrameLayout.LayoutParams(cachedPopupWidthPx, dp(52)))
        rootContainer.addView(keyPopupLayer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        dragGhostLayer = FrameLayout(context).apply {
            visibility = View.GONE
        }
        rootContainer.addView(dragGhostLayer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        dragController = KeyboardDragController(
            context = context,
            dragGhostLayer = dragGhostLayer,
            toolbarContainer = toolbarContainer,
            toolbarSlotsRow = toolbarSlotsRow,
            rightQuickPinView = btnRightQuickPin,
            lowerDeckFrame = lowerDeckFrame,
            getPalette = { palette },
            getIsVietnamese = { isVietnameseMode },
            getHubVisibleTiles = { featurePanels.getHubVisibleTiles() },
            getHubScrollView = { featurePanels.getHubScrollView() },
            getHubGrid = { featurePanels.getHubGrid() },
            onSetHubPlaceholder = { id, isPlaceholder, showOutline ->
                featurePanels.setHubTilePlaceholderMode(id, isPlaceholder, showOutline)
            },
            onRestoreHubTiles = {
                featurePanels.restoreHubTileAppearances()
            },
            onToolbarItemsUpdated = {
                rebuildToolbarSlots()
                updateToolbarIndicators()
                featurePanels.refreshHubStates()
            },
            onRightQuickPinUpdated = {
                updateRightQuickPinVisual()
                updateToolbarIndicators()
                featurePanels.refreshHubStates()
            },
            onRightQuickPinDragHover = { isHovered, isTargetActive ->
                updateRightQuickPinVisual(dragHovered = isHovered, dragTargetActive = isTargetActive)
            },
            onHubOrderUpdated = {
                featurePanels.refreshHubStates()
            },
            onDragStateChanged = { isDragging, fromToolbar, canPin ->
                featurePanels.setDragHintMode(fromToolbar, isDragging, canPin)
            }
        )

        isInputViewBuilt = true
        currentPage = preferredPageForEditor(bridge.currentEditorInfo())
        rebuildToolbarSlots()
        updateRightQuickPinVisual()
        showKeyboardPage(currentPage)
        applyPanelVisibility()
        featurePanels.refreshInlineDisplays(inputTarget)
        refreshOverlayScratchBar()
        refreshAutoCapitalizeState()
        return rootContainer
    }

    private fun preferredPageForEditor(info: EditorInfo?): KeyboardPage {
        return if (TypingIntelligenceEngine.isNumericEditor(info)) {
            KeyboardPage.NUMPAD
        } else {
            KeyboardPage.ABC
        }
    }

    fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        telexSession.clear()
        cachedEnWord = ""
        justCommittedSeparator = false
        justEndedSentencePunct = false
        pendingComposingUpdates = 0
        lastCommittedPrevWord = ""
        suggestionsDismissedForToken = false
        activeSuggestions = emptyList()
        val preferredPage = preferredPageForEditor(attribute)
        if (!restarting) {
            resetToDefaultDeckState(preferredPage)
        } else {
            clearActiveTouches()
            currentPage = preferredPage
            if (isInputViewBuilt && ::rootContainer.isInitialized) {
                showKeyboardPage(preferredPage)
            }
        }
        if (isInputViewBuilt) {
            refreshAutoCapitalizeState()
            updateSuggestionsStrip()
        }
    }

    fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        if (!isInputViewBuilt || !::rootContainer.isInitialized) return

        val preferredPage = preferredPageForEditor(info ?: bridge.currentEditorInfo())
        currentPage = preferredPage

        val latestThemeSig = KeyboardPrefs.getThemeSignature(context)
        if (latestThemeSig != themeSignature) {
            bridge.recreateRootView(buildInputView())
            return
        }

        KeyboardFeedbackManager.warmUp(context)
        captureCurrentClipboard()
        featurePanels.renderClipboardList()

        val savedVi = KeyboardPrefs.isVietnameseEnabled(context)
        if (savedVi != isVietnameseMode) {
            isVietnameseMode = savedVi
            updateToolbarIndicators()
        }

        val savedHeight = KeyboardPrefs.getKeyHeightDp(context)
        bottomOffsetDp = KeyboardPrefs.getKeyboardBottomOffsetDp(context)
        leftInsetDp = KeyboardPrefs.getKeyboardLeftInsetDp(context)
        rightInsetDp = KeyboardPrefs.getKeyboardRightInsetDp(context)
        val savedNumRow = KeyboardPrefs.isShowNumberRow(context)
        val savedKeyHints = KeyboardPrefs.isShowKeyHints(context)
        val savedMode = KeyboardPrefs.getKeyboardMode(context)
        val savedSide = KeyboardPrefs.getOneHandedSide(context)
        val splitChanged = (savedMode == KeyboardPrefs.MODE_SPLIT) != (keyboardMode == KeyboardPrefs.MODE_SPLIT)
        keyboardMode = savedMode
        oneHandedSide = savedSide
        if (savedNumRow != showNumberRow || savedKeyHints != showKeyHints || splitChanged) {
            showNumberRow = savedNumRow
            showKeyHints = savedKeyHints
            keyHeightDp = savedHeight
            rebuildAbcPage()
        } else if (savedHeight != keyHeightDp || lastAppliedKeyHeightDp != savedHeight) {
            keyHeightDp = savedHeight
            applyKeyHeights()
        }
        applyKeyboardModeVisuals()
        applyKeyboardGeometry()
        if (activeTopPanel == KeyboardFeaturePanels.PanelMode.NONE &&
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.NONE
        ) {
            if (!TypingIntelligenceEngine.isNumericEditor(info ?: bridge.currentEditorInfo()) &&
                AiChatStore.getPendingAttachments(context).isNotEmpty()
            ) {
                activeTopPanel = KeyboardFeaturePanels.PanelMode.AI_CHAT
                syncActivePanelField()
                inputTarget = KeyboardFeaturePanels.InputTarget.INLINE_AI
                applyPanelVisibility()
            } else {
                showKeyboardPage(preferredPage)
            }
        }
        val tbSig = "${KeyboardPrefs.getToolbarItems(context).joinToString(",")}|${KeyboardPrefs.getRightQuickPinItem(context)}|$themeSignature"
        if (tbSig != lastToolbarSignature) {
            rebuildToolbarSlots()
            updateRightQuickPinVisual()
        }
        updateToolbarIndicators()
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.HUB_GRID) featurePanels.refreshHubStates()
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.SOUND_HAPTIC) featurePanels.refreshSoundHapticState()
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.FONT_SIZE) featurePanels.refreshFontSizeState()
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.MODE) featurePanels.refreshModeState()
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.LANGUAGE) featurePanels.refreshLanguageState()
        if (activeTopPanel == KeyboardFeaturePanels.PanelMode.AI_CHAT) featurePanels.refreshAiState()
        if (activeTopPanel == KeyboardFeaturePanels.PanelMode.NOTEBOOK) featurePanels.refreshNotebookState()
        if (activeTopPanel == KeyboardFeaturePanels.PanelMode.BROWSER) featurePanels.refreshBrowserState()
        refreshAutoCapitalizeState()
        updateSuggestionsStrip()
        refreshOverlayScratchBar()
    }

    fun onFinishInput() {
        clearActiveTouches()
        telexSession.clear()
        cachedEnWord = ""
        justCommittedSeparator = false
        justEndedSentencePunct = false
        pendingComposingUpdates = 0
    }

    fun onWindowHidden() {
        resetToDefaultDeckState()
    }

    internal fun resetToDefaultDeckState(defaultPage: KeyboardPage = KeyboardPage.ABC) {
        clearActiveTouches()
        hideKeyPopupImmediate()
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
        dragController?.cancelDrag()
        isPanelDragSession = false
        isResizeDragActive = false
        resetResizeVisualTransform()
        dragRestingTopOffsetPx = 0
        if (::topPanelSlot.isInitialized) {
            topPanelSlot.visibility = View.VISIBLE
            val lp = topPanelSlot.layoutParams
            if (lp != null && lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                topPanelSlot.layoutParams = lp
            }
        }
        telexSession.clear()
        cachedEnWord = ""
        justCommittedSeparator = false
        justEndedSentencePunct = false
        pendingComposingUpdates = 0
        lastCommittedPrevWord = ""
        suggestionsDismissedForToken = false
        activeSuggestions = emptyList()
        lastSuggestionStripShown = null
        isShiftOn = false
        manualShiftOverride = false
        activeTopPanel = KeyboardFeaturePanels.PanelMode.NONE
        activeLowerPanel = KeyboardFeaturePanels.PanelMode.NONE
        lowerPanelReturnToHub = false
        syncActivePanelField()
        inputTarget = KeyboardFeaturePanels.InputTarget.HOST_APP
        currentPage = defaultPage
        if (::featurePanels.isInitialized) {
            featurePanels.resetAiTransientState()
            featurePanels.resetTranslateTransientState()
            featurePanels.onBrowserPanelClosed()
        }
        if (isInputViewBuilt && ::rootContainer.isInitialized) {
            showKeyboardPage(defaultPage)
            applyPanelVisibility()
            updateLetterKeyCases()
            updateToolbarCenterMode()
            refreshOverlayScratchBar()
        }
    }

    fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        if (telexSession.isEmpty()) {
            pendingComposingUpdates = 0
            if (newSelStart != oldSelStart || newSelEnd != oldSelEnd) {
                justCommittedSeparator = false
                if (!isVietnameseMode && newSelStart != oldSelEnd + 1) {
                    cachedEnWord = ""
                }
            }
            return
        }

        if (pendingComposingUpdates > 0) {
            pendingComposingUpdates--
            if (pendingComposingUpdates == 0 &&
                newSelStart == 0 &&
                newSelEnd == 0 &&
                candidatesStart == -1 &&
                telexSession.currentText.isNotEmpty()
            ) {
                telexSession.clear()
                justCommittedSeparator = false
            }
            return
        }

        val outsideComposing = candidatesStart == -1 ||
            candidatesEnd == -1 ||
            newSelStart != newSelEnd ||
            newSelStart != candidatesEnd

        if (outsideComposing) {
            bridge.currentInputConnection()?.finishComposingText()
            telexSession.clear()
            cachedEnWord = ""
            justCommittedSeparator = false
        }
    }

    // ------------------------------------------------------------------------
    // Overlay Scratch Bar (Pinned full keyboard typing when no app EditText is focused)
    // ------------------------------------------------------------------------

    private fun buildOverlayScratchBar(): LinearLayout {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GboardStyle.rounded(palette.bgSurface, dp(16), palette.borderSubtle, dp(1))
            setPadding(dp(12), dp(6), dp(8), dp(6))
            elevation = dp(4).toFloat()
        }

        val scroll = MaxHeightScrollView(context, dp(68))
        overlayScratchScroll = scroll
        val display = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = keyTypeface
            maxLines = Int.MAX_VALUE
            ellipsize = null
            setPadding(0, dp(2), dp(6), dp(2))
        }
        overlayScratchDisplay = display
        InlineTextBuffer.attachInteractivePromptBehavior(
            scrollView = scroll,
            displayView = display,
            buffer = overlayScratchBuffer,
            isFocusedProvider = { bridge.isOverlayMode && inputTarget == KeyboardFeaturePanels.InputTarget.HOST_APP },
            onActivateAndTap = {
                onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
            },
            onCursorChanged = { refreshOverlayScratchBar() }
        )
        scroll.addView(display, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        bar.addView(scroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        })

        bar.addView(Button(context).apply {
            text = "Chép"
            isAllCaps = false
            setTextColor(palette.fgPill)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(keyTypeface, Typeface.BOLD)
            background = GboardStyle.stateRounded(palette.bgPill, palette.bgPillPressed, dp(12))
            stateListAnimator = null
            elevation = 0f
            minHeight = dp(32)
            minimumHeight = dp(32)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                overlayScratchBuffer.finishComposing()
                val text = overlayScratchBuffer.fullText()
                if (text.isNotEmpty()) {
                    copyTextToClipboard(text, showToast = true)
                    overlayScratchBuffer.clear()
                    refreshOverlayScratchBar()
                }
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply {
            marginEnd = dp(4)
        })

        bar.addView(ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.CLOSE, palette.textSecondary, dp(16)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, palette.bgTilePressed)
            contentDescription = "Xoá văn bản nháp"
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                overlayScratchBuffer.clear()
                refreshOverlayScratchBar()
            }
        }, LinearLayout.LayoutParams(dp(30), dp(30)))

        return bar
    }

    private fun refreshOverlayScratchBar() {
        val bar = overlayScratchBar ?: return
        val display = overlayScratchDisplay ?: return
        val scroll = overlayScratchScroll ?: return
        val shouldShow = bridge.isOverlayMode &&
            inputTarget == KeyboardFeaturePanels.InputTarget.HOST_APP &&
            !overlayScratchBuffer.isEmpty()
        bar.visibility = if (shouldShow) View.VISIBLE else View.GONE
        if (!shouldShow) return

        val raw = overlayScratchBuffer.fullText()
        val focused = inputTarget == KeyboardFeaturePanels.InputTarget.HOST_APP
        val sig = "${raw.length}|${overlayScratchBuffer.caretIndex()}|$focused"
        display.text = overlayScratchBuffer.toDisplaySpannable(
            hint = "",
            isFocused = focused,
            textColor = palette.textPrimary,
            hintColor = palette.textSecondary,
            caretColor = palette.accentSoft,
            caretVisible = true,
            density = context.resources.displayMetrics.density
        )
        if (sig != lastOverlayScratchSig) {
            lastOverlayScratchSig = sig
            InlineTextBuffer.scrollToCursorLine(scroll, display, overlayScratchBuffer)
        }
    }

    private fun activeInlineOrScratchBuffer(): InlineTextBuffer? {
        featurePanels.bufferForTarget(inputTarget)?.let { return it }
        if (bridge.isOverlayMode && inputTarget == KeyboardFeaturePanels.InputTarget.HOST_APP) {
            return overlayScratchBuffer
        }
        return null
    }

    private fun refreshActiveBufferDisplay() {
        if (featurePanels.isInlineTarget(inputTarget)) {
            featurePanels.refreshInlineDisplays(inputTarget)
        } else if (bridge.isOverlayMode && inputTarget == KeyboardFeaturePanels.InputTarget.HOST_APP) {
            refreshOverlayScratchBar()
        }
    }

    private fun copyTextToClipboard(text: String, showToast: Boolean = false) {
        try {
            clipboardManager.setPrimaryClip(ClipData.newPlainText("LightKeyboard", text))
            clipboardStore.add(text)
            if (showToast) {
                Toast.makeText(context, "Đã sao chép", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Throwable) {
        }
    }

    private fun prepareCachedDrawables() {
        val r = dp(keyCornerRadiusDp)
        shiftOffBg = GboardStyle.stateRounded(palette.bgFuncKey, palette.bgFuncPressed, r)
        shiftOnBg = GboardStyle.stateRounded(palette.bgPill, palette.bgFuncPressed, r)
        shiftOffIcon = GboardIcons.drawable(GboardIcons.Type.SHIFT, palette.textPrimary, dp(20))
        shiftOnIcon = GboardIcons.drawable(GboardIcons.Type.SHIFT, palette.fgPill, dp(20))

        gridIconDrawable = GboardIcons.drawable(GboardIcons.Type.GRID_4, palette.fgPill, dp(20))
        closeIconDrawable = GboardIcons.drawable(GboardIcons.Type.BACK_ARROW, palette.fgPill, dp(20))
        gridIdleBg = GboardStyle.circleState(palette.bgPill, palette.bgPillPressed)
        gridCloseBg = GboardStyle.circleState(palette.bgPill, palette.bgPillPressed)
        rightPinIdleBg = GboardStyle.circleState(palette.bgPill, palette.bgPillPressed)
        rightPinActiveBg = GboardStyle.circleState(palette.bgPill, palette.bgPillPressed, palette.accent, dp(2))
        rightPinDragHoverBg = GboardStyle.circleState(palette.bgPill, palette.bgPillPressed, palette.accentSoft, dp(2))
        rightPinDragReadyBg = GboardStyle.circleState(palette.bgPill, palette.bgPillPressed, palette.borderSubtle, dp(1))
        popupBgDrawable = GboardStyle.rounded(palette.bgTile, dp(12), palette.borderSubtle, dp(1))
        popupTypeface = Typeface.create(keyTypeface, Typeface.BOLD)

        cachedFloatingBgDrawable = null
        lastRootBgKey = null
        lastAppliedKeyHeightDp = -1
        lastToolbarSignature = ""
        lastToolbarIndicatorKey = ""
        val bgDrawable = if (palette.hasBackgroundImage) KeyboardTheme.loadBackgroundDrawable(context) else null
        cachedBgBitmap = (bgDrawable as? BitmapDrawable)?.bitmap
        cachedBgScrimDrawable = cachedBgBitmap?.let { CenterCropScrimDrawable(it, palette.bgScrimAlpha) }
    }

    // ------------------------------------------------------------------------
    // Toolbar (Tools / Active Panel Title / Suggestions)
    // ------------------------------------------------------------------------

    private fun toolbarScrimBackground(): Drawable {
        val colors = when {
            palette.hasBackgroundImage -> intArrayOf(
                Color.argb(114, 0, 0, 0),
                Color.argb(96, 0, 0, 0),
                Color.argb(68, 0, 0, 0),
                Color.argb(24, 0, 0, 0)
            )
            palette.isLight -> intArrayOf(
                Color.argb(28, 0, 0, 0),
                Color.argb(18, 0, 0, 0),
                Color.argb(6, 0, 0, 0)
            )
            else -> intArrayOf(
                Color.argb(88, 0, 0, 0),
                Color.argb(66, 0, 0, 0),
                Color.argb(24, 0, 0, 0)
            )
        }
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors)
    }

    private fun toolbarSlotPressedColor(): Int {
        return if (palette.isLight && !palette.hasBackgroundImage) {
            Color.argb(32, 0, 0, 0)
        } else {
            Color.argb(56, 255, 255, 255)
        }
    }

    private fun toolbarSlotActiveColor(): Int {
        val a = palette.accent
        return Color.argb(88, Color.red(a), Color.green(a), Color.blue(a))
    }

    private fun panelToolbarTitle(mode: KeyboardFeaturePanels.PanelMode): String? {
        return when (mode) {
            KeyboardFeaturePanels.PanelMode.SOUND_HAPTIC -> "Âm thanh & Rung"
            KeyboardFeaturePanels.PanelMode.FONT_SIZE -> "Cỡ chữ"
            KeyboardFeaturePanels.PanelMode.MODE -> "Chế độ bàn phím"
            KeyboardFeaturePanels.PanelMode.LANGUAGE -> "Ngôn ngữ"
            KeyboardFeaturePanels.PanelMode.EMOJI -> "Emoji"
            KeyboardFeaturePanels.PanelMode.CLIPBOARD -> "Bộ nhớ tạm"
            KeyboardFeaturePanels.PanelMode.TEXT_EDIT -> "Chỉnh sửa văn bản"
            else -> null
        }
    }

    private fun buildToolbar(): LinearLayout {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = toolbarScrimBackground()
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }

        btnGridMenu = ImageButton(context).apply {
            setImageDrawable(gridIconDrawable)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = gridIdleBg
            contentDescription = "Chức năng hoặc đóng bảng"
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.NONE) {
                    onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
                } else {
                    onCloseLowerPanel()
                }
            }
        }
        bar.addView(btnGridMenu, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
            marginEnd = dp(4)
        })

        toolbarCenterSlot = FrameLayout(context)

        toolbarSlotsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        toolbarCenterSlot.addView(toolbarSlotsRow, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        suggestionStripRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        suggestionChipsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        prepareReusableSuggestionSlots()
        suggestionStripRow.addView(suggestionChipsRow, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        toolbarCenterSlot.addView(suggestionStripRow, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val titleColor = if (palette.hasBackgroundImage) Color.parseColor("#F1F5F9") else palette.textPrimary
        toolbarPanelTitleView = TextView(context).apply {
            setTextColor(titleColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setTypeface(keyTypeface, Typeface.BOLD)
            includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), 0, dp(8), 0)
            if (palette.hasBackgroundImage) {
                setShadowLayer(4f, 0f, 1f, Color.argb(170, 0, 0, 0))
            }
            visibility = View.GONE
        }
        toolbarCenterSlot.addView(toolbarPanelTitleView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        bar.addView(toolbarCenterSlot, LinearLayout.LayoutParams(0, dp(38), 1f))

        btnRightQuickPin = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val hasPin = KeyboardPrefs.getRightQuickPinItem(context).isNotEmpty()
            background = if (hasPin) (rightPinIdleBg ?: GboardStyle.circleState(palette.bgPill, palette.bgPillPressed)) else null
            contentDescription = "Ghim nhanh một chức năng"
        }
        attachRightQuickPinTouchListener(btnRightQuickPin)
        bar.addView(btnRightQuickPin, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
            marginStart = dp(4)
        })

        return bar
    }

    private fun attachRightQuickPinTouchListener(view: ImageButton) {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        var downRawX = 0f
        var downRawY = 0f
        var downX = 0f
        var downY = 0f
        var dragging = false
        var movedOut = false
        var longPressTask: Runnable? = null

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    downRawX = event.rawX
                    downRawY = event.rawY
                    downX = event.x
                    downY = event.y
                    dragging = false
                    movedOut = false
                    longPressTask?.let { mainHandler.removeCallbacks(it) }
                    val pinnedId = KeyboardPrefs.getRightQuickPinItem(context)
                    if (pinnedId.isNotEmpty()) {
                        val r = Runnable {
                            dragging = true
                            v.isPressed = false
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                            onStartFeatureDrag(
                                pinnedId,
                                KeyboardDragController.FROM_RIGHT_PIN_INDEX,
                                downRawX,
                                downRawY,
                                v
                            )
                        }
                        longPressTask = r
                        mainHandler.postDelayed(r, 250L)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) {
                        onUpdateFeatureDrag(event.rawX, event.rawY)
                    } else if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                        longPressTask?.let { mainHandler.removeCallbacks(it) }
                        movedOut = true
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    longPressTask?.let { mainHandler.removeCallbacks(it) }
                    longPressTask = null
                    if (dragging) {
                        dragging = false
                        onEndFeatureDrag(event.rawX, event.rawY)
                    } else if (!movedOut) {
                        KeyboardFeedbackManager.playKeyFeedback(context, v)
                        val pinnedId = KeyboardPrefs.getRightQuickPinItem(context)
                        if (pinnedId.isNotEmpty()) {
                            handleToolbarFeatureTap(pinnedId)
                        } else {
                            onOpenPanel(KeyboardFeaturePanels.PanelMode.HUB_GRID)
                            Toast.makeText(
                                context,
                                "Giữ và kéo 1 chức năng từ mục 4 ô vào nút tròn này để ghim",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    longPressTask?.let { mainHandler.removeCallbacks(it) }
                    longPressTask = null
                    if (dragging) {
                        dragging = false
                        onCancelFeatureDrag()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun updateRightQuickPinVisual(dragHovered: Boolean = false, dragTargetActive: Boolean = false) {
        if (!::btnRightQuickPin.isInitialized) return
        val pinId = KeyboardPrefs.getRightQuickPinItem(context)
        val desc = if (pinId.isNotEmpty()) KeyboardFeaturePanels.descriptorFor(pinId) else null
        val isActive = pinId.isNotEmpty() && isFeatureActiveOnToolbar(pinId)

        btnRightQuickPin.background = when {
            dragHovered -> rightPinDragHoverBg ?: GboardStyle.circleState(palette.bgPill, palette.bgPillPressed, palette.accentSoft, dp(2))
            isActive -> rightPinActiveBg ?: GboardStyle.circleState(palette.bgPill, palette.bgPillPressed, palette.accent, dp(2))
            dragTargetActive -> rightPinDragReadyBg ?: GboardStyle.circleState(palette.bgPill, palette.bgPillPressed, palette.borderSubtle, dp(1))
            pinId.isNotEmpty() -> rightPinIdleBg ?: GboardStyle.circleState(palette.bgPill, palette.bgPillPressed)
            else -> null
        }

        if (desc != null) {
            btnRightQuickPin.setImageDrawable(GboardIcons.drawable(desc.iconType, palette.fgPill, dp(20)))
            btnRightQuickPin.contentDescription = desc.hubLabel
        } else {
            btnRightQuickPin.setImageDrawable(null)
            btnRightQuickPin.contentDescription = "Ghim nhanh một chức năng"
        }
    }

    private fun prepareReusableSuggestionSlots() {
        suggestionSlotViews.clear()
        suggestionDividerViews.clear()
        suggestionChipsRow.removeAllViews()

        val suggestionColor = if (palette.hasBackgroundImage) Color.parseColor("#F1F5F9") else palette.textPrimary
        val dividerColor = if (palette.isLight && !palette.hasBackgroundImage) {
            Color.argb(46, 0, 0, 0)
        } else {
            Color.argb(72, 255, 255, 255)
        }
        val pressedColor = toolbarSlotPressedColor()

        for (i in 0 until 3) {
            if (i > 0) {
                val divider = View(context).apply {
                    setBackgroundColor(dividerColor)
                    visibility = View.GONE
                }
                suggestionDividerViews.add(divider)
                suggestionChipsRow.addView(divider, LinearLayout.LayoutParams(dp(1), dp(18)))
            }
            val slotIndex = i
            val tv = TextView(context).apply {
                setTextColor(suggestionColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = keyTypeface
                includeFontPadding = false
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                background = GboardStyle.stateRounded(Color.TRANSPARENT, pressedColor, dp(10))
                setPadding(dp(6), 0, dp(6), 0)
                isClickable = true
                isFocusable = true
                visibility = View.GONE
                setOnClickListener { view ->
                    val chip = activeSuggestions.getOrNull(slotIndex) ?: return@setOnClickListener
                    applySuggestionChip(chip, view)
                }
            }
            suggestionSlotViews.add(tv)
            suggestionChipsRow.addView(tv, LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.MATCH_PARENT,
                1f
            ))
        }
    }

    private fun rebuildToolbarSlots() {
        if (!::toolbarSlotsRow.isInitialized) return
        toolbarSlotsRow.removeAllViews()
        toolbarItemViews.clear()
        lastToolbarIndicatorKey = ""

        val pinned = KeyboardPrefs.getToolbarItems(context)
        val rightPin = KeyboardPrefs.getRightQuickPinItem(context)
        lastToolbarSignature = "${pinned.joinToString(",")}|$rightPin|$themeSignature"
        if (pinned.isEmpty()) {
            return
        }

        val compactMode = pinned.size >= 5
        for ((index, id) in pinned.withIndex()) {
            val desc = KeyboardFeaturePanels.descriptorFor(id) ?: continue
            val slotView = createDraggableToolbarSlot(desc, index, compactMode)
            toolbarItemViews[id] = slotView
            toolbarSlotsRow.addView(
                slotView,
                LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                }
            )
        }
    }

    private fun createDraggableToolbarSlot(
        desc: KeyboardFeaturePanels.FeatureDescriptor,
        slotIndex: Int,
        compactMode: Boolean
    ): LinearLayout {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        val iconColor = if (palette.hasBackgroundImage) Color.parseColor("#F1F5F9") else palette.textPrimary
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GboardStyle.stateRounded(Color.TRANSPARENT, toolbarSlotPressedColor(), dp(17))
            setPadding(dp(if (compactMode) 4 else 6), 0, dp(if (compactMode) 4 else 6), 0)
            isClickable = true
            isFocusable = true
            contentDescription = desc.hubLabel

            addView(ImageView(context).apply {
                setImageDrawable(GboardIcons.drawable(desc.iconType, iconColor, dp(20)))
            }, LinearLayout.LayoutParams(dp(20), dp(20)))

            var downRawX = 0f
            var downRawY = 0f
            var downX = 0f
            var downY = 0f
            var dragging = false
            var movedOut = false
            var longPressTask: Runnable? = null

            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        downRawX = event.rawX
                        downRawY = event.rawY
                        downX = event.x
                        downY = event.y
                        dragging = false
                        movedOut = false
                        longPressTask?.let { mainHandler.removeCallbacks(it) }
                        val r = Runnable {
                            dragging = true
                            v.isPressed = false
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                            onStartFeatureDrag(desc.id, slotIndex, downRawX, downRawY, v)
                        }
                        longPressTask = r
                        mainHandler.postDelayed(r, 250L)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (dragging) {
                            onUpdateFeatureDrag(event.rawX, event.rawY)
                        } else if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                            longPressTask?.let { mainHandler.removeCallbacks(it) }
                            movedOut = true
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        v.isPressed = false
                        longPressTask?.let { mainHandler.removeCallbacks(it) }
                        longPressTask = null
                        if (dragging) {
                            dragging = false
                            onEndFeatureDrag(event.rawX, event.rawY)
                        } else if (!movedOut) {
                            handleToolbarFeatureTap(desc.id)
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        longPressTask?.let { mainHandler.removeCallbacks(it) }
                        longPressTask = null
                        if (dragging) {
                            dragging = false
                            onCancelFeatureDrag()
                        }
                        true
                    }
                    else -> false
                }
            }
        }
    }

    private fun isFeatureActiveOnToolbar(featureId: String): Boolean {
        return when (featureId) {
            "emoji" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.EMOJI
            "clipboard" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.CLIPBOARD
            "text_edit" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.TEXT_EDIT
            "sound_haptic" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.SOUND_HAPTIC
            "font_size" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.FONT_SIZE
            "mode" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.MODE || keyboardMode != KeyboardPrefs.MODE_STANDARD
            "vi_en" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.LANGUAGE
            "resize" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.RESIZE
            "pin_keyboard" -> isKeyboardPinned()
            "number_row" -> showNumberRow
            "translate" -> activeTopPanel == KeyboardFeaturePanels.PanelMode.TRANSLATE
            "ai" -> activeTopPanel == KeyboardFeaturePanels.PanelMode.AI_CHAT
            "notebook" -> activeTopPanel == KeyboardFeaturePanels.PanelMode.NOTEBOOK
            "browser" -> activeTopPanel == KeyboardFeaturePanels.PanelMode.BROWSER
            else -> false
        }
    }

    private fun handleToolbarFeatureTap(featureId: String) {
        val currentSameTop = when (featureId) {
            "translate" -> activeTopPanel == KeyboardFeaturePanels.PanelMode.TRANSLATE
            "ai" -> activeTopPanel == KeyboardFeaturePanels.PanelMode.AI_CHAT
            "notebook" -> activeTopPanel == KeyboardFeaturePanels.PanelMode.NOTEBOOK
            "browser" -> activeTopPanel == KeyboardFeaturePanels.PanelMode.BROWSER
            else -> false
        }
        val currentSameLower = when (featureId) {
            "emoji" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.EMOJI
            "clipboard" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.CLIPBOARD
            "resize" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.RESIZE
            "text_edit" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.TEXT_EDIT
            "sound_haptic" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.SOUND_HAPTIC
            "font_size" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.FONT_SIZE
            "mode" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.MODE
            "vi_en" -> activeLowerPanel == KeyboardFeaturePanels.PanelMode.LANGUAGE
            else -> false
        }
        when {
            currentSameTop -> onCloseTopPanel()
            currentSameLower -> onCloseLowerPanel()
            else -> featurePanels.triggerFeatureAction(featureId)
        }
    }

    private fun updateToolbarIndicators() {
        if (!::btnGridMenu.isInitialized) return
        val rightPinId = KeyboardPrefs.getRightQuickPinItem(context)
        val pinnedScreen = isKeyboardPinned()
        val indicatorKey = "$activeTopPanel|$activeLowerPanel|$showNumberRow|$keyboardMode|$pinnedScreen|$rightPinId"
        if (indicatorKey == lastToolbarIndicatorKey) {
            updateToolbarCenterMode()
            return
        }
        lastToolbarIndicatorKey = indicatorKey

        val anyLowerPanelOpen = activeLowerPanel != KeyboardFeaturePanels.PanelMode.NONE
        btnGridMenu.setImageDrawable(if (anyLowerPanelOpen) closeIconDrawable else gridIconDrawable)
        btnGridMenu.background = if (anyLowerPanelOpen) gridCloseBg else gridIdleBg

        val pressedColor = toolbarSlotPressedColor()
        val activeColor = toolbarSlotActiveColor()
        for ((id, view) in toolbarItemViews) {
            val isActive = isFeatureActiveOnToolbar(id)
            view.background = GboardStyle.stateRounded(
                if (isActive) activeColor else Color.TRANSPARENT,
                pressedColor,
                dp(17)
            )
        }
        updateRightQuickPinVisual()
        updateToolbarCenterMode()

        btnAbcSpaceKey?.let { space ->
            space.text = ""
        }
    }

    // ------------------------------------------------------------------------
    // Locked Keyboard Height & Live Resize
    // ------------------------------------------------------------------------

    private fun computeDeckHeightPx(forKeyHeightDp: Int = keyHeightDp): Int {
        val rowGap = dp(6)
        val topPad = dp(4)
        val bottomPad = dp(20)
        val baseRows = dp(forKeyHeightDp) * 4 + rowGap * 3 + topPad + bottomPad
        val numExtra = if (showNumberRow) dp((forKeyHeightDp * 0.78f).toInt()) + rowGap else 0
        return baseRows + numExtra
    }

    private fun applyKeyHeights() {
        if (lastAppliedKeyHeightDp != keyHeightDp) {
            lastAppliedKeyHeightDp = keyHeightDp
            for ((view, factor) in resizableAbcKeyTargets) {
                val lp = view.layoutParams ?: continue
                val nextH = dp((keyHeightDp * factor).toInt())
                if (lp.height != nextH) {
                    lp.height = nextH
                    view.layoutParams = lp
                }
            }
        }
        if (::lowerDeckFrame.isInitialized) {
            val lp = lowerDeckFrame.layoutParams
            val targetDeckH = computeDeckHeightPx()
            if (lp != null && lp.height != targetDeckH) {
                lp.height = targetDeckH
                lowerDeckFrame.layoutParams = lp
            }
        }
        resizeOverlayHelper?.updateHeightBadge()
    }

    // ------------------------------------------------------------------------
    // Multi-Page Keyboard Builders (ABC, ?123, =\<, 1234)
    // ------------------------------------------------------------------------

    private fun buildAllKeyboardPages() {
        clearActiveTouches()
        keyboardDeckContainer.removeAllViews()
        keySpecs.clear()
        resizableAbcKeyTargets.clear()
        abcLetterViews.clear()
        fontSizeResizableKeys.clear()

        pageAbcView = buildAbcPage()
        pageSym1View = buildSymbolsPage(isPage2 = false)
        pageSym2View = buildSymbolsPage(isPage2 = true)
        pageNumpadView = buildNumpadPage()

        val matchDeck = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        keyboardDeckContainer.addView(pageAbcView, matchDeck)
        keyboardDeckContainer.addView(pageSym1View, matchDeck)
        keyboardDeckContainer.addView(pageSym2View, matchDeck)
        keyboardDeckContainer.addView(pageNumpadView, matchDeck)
    }

    private fun rebuildAbcPage() {
        if (!::keyboardDeckContainer.isInitialized) return
        buildAllKeyboardPages()
        applyKeyHeights()
        showKeyboardPage(currentPage)
        updateLetterKeyCases()
    }

    internal fun showKeyboardPage(page: KeyboardPage) {
        if (currentPage != page) {
            clearActiveTouches()
            hideKeyPopupImmediate()
        }
        currentPage = page
        if (!::pageAbcView.isInitialized) return
        pageAbcView.visibility = if (page == KeyboardPage.ABC) View.VISIBLE else View.GONE
        pageSym1View.visibility = if (page == KeyboardPage.SYM1) View.VISIBLE else View.GONE
        pageSym2View.visibility = if (page == KeyboardPage.SYM2) View.VISIBLE else View.GONE
        pageNumpadView.visibility = if (page == KeyboardPage.NUMPAD) View.VISIBLE else View.GONE
    }

    private fun buildAbcPage(): LinearLayout {
        val container = createPageContainer()
        val isSplit = keyboardMode == KeyboardPrefs.MODE_SPLIT

        if (showNumberRow) {
            val numRow = createRowLayout()
            val numChars = "1234567890"
            for (i in numChars.indices) {
                if (isSplit && i == 5) {
                    numRow.addView(View(context), LinearLayout.LayoutParams(0, dp((keyHeightDp * 0.78f).toInt()), 1.6f))
                }
                val d = numChars[i]
                val btn = createFastTextKey(d.toString(), palette.bgFuncKey, palette.bgFuncPressed, 15f) {
                    onDigitPressed(d)
                }
                registerResizable(btn, 0.78f)
                numRow.addView(btn, keyParams(1f, dp((keyHeightDp * 0.78f).toInt())))
            }
            container.addView(numRow, rowParams())
        }

        val row1 = createRowLayout()
        val topLetters = "qwertyuiop"
        val topDigits = "1234567890"
        for (i in topLetters.indices) {
            if (isSplit && i == 5) {
                row1.addView(View(context), LinearLayout.LayoutParams(0, dp(keyHeightDp), 1.6f))
            }
            val keyView = createLetterWithSuperscriptKey(topLetters[i], topDigits[i])
            registerResizable(keyView, 1f)
            row1.addView(keyView, keyParams(1f, dp(keyHeightDp)))
        }
        container.addView(row1, rowParams())

        val row2 = createRowLayout()
        val midLetters = "asdfghjkl"
        val midHints = "@#\$%&-+()"
        if (!isSplit) {
            row2.addView(View(context), LinearLayout.LayoutParams(0, dp(keyHeightDp), 0.5f))
        }
        for (i in midLetters.indices) {
            if (isSplit && i == 5) {
                row2.addView(View(context), LinearLayout.LayoutParams(0, dp(keyHeightDp), 1.6f))
            }
            val keyView = if (showKeyHints) {
                createLetterWithSuperscriptKey(midLetters[i], midHints[i])
            } else {
                createSimpleLetterKey(midLetters[i])
            }
            registerResizable(keyView, 1f)
            row2.addView(keyView, keyParams(1f, dp(keyHeightDp)))
        }
        if (isSplit) {
            row2.addView(View(context), LinearLayout.LayoutParams(0, dp(keyHeightDp), 1f))
        } else {
            row2.addView(View(context), LinearLayout.LayoutParams(0, dp(keyHeightDp), 0.5f))
        }
        container.addView(row2, rowParams())

        val row3 = createRowLayout()
        val shiftBtn = createIconKeyButton(
            GboardIcons.Type.SHIFT,
            palette.textPrimary,
            palette.bgFuncKey,
            palette.bgFuncPressed,
            "Shift"
        ) {
            isShiftOn = !isShiftOn
            manualShiftOverride = isShiftOn
            updateLetterKeyCases()
        }
        btnShiftKey = shiftBtn
        registerResizable(shiftBtn, 1f)
        row3.addView(shiftBtn, keyParams(if (isSplit) 1.35f else 1.45f, dp(keyHeightDp)))

        val botLetters = "zxcvbnm"
        val botHints = "*\"':;!?"
        for (i in botLetters.indices) {
            if (isSplit && i == 4) {
                row3.addView(View(context), LinearLayout.LayoutParams(0, dp(keyHeightDp), 1.4f))
            }
            val keyView = if (showKeyHints) {
                createLetterWithSuperscriptKey(botLetters[i], botHints[i])
            } else {
                createSimpleLetterKey(botLetters[i])
            }
            registerResizable(keyView, 1f)
            row3.addView(keyView, keyParams(1f, dp(keyHeightDp)))
        }

        val bsBtn = createBackspaceKey()
        registerResizable(bsBtn, 1f)
        row3.addView(bsBtn, keyParams(if (isSplit) 1.35f else 1.45f, dp(keyHeightDp)))
        container.addView(row3, rowParams())

        val symSize = (keyFontSizeSp - 2).coerceIn(13, 21).toFloat()
        val row4 = createRowLayout()
        val btnSym = createPillKeyButton("?123", palette.bgPill, palette.bgPillPressed, palette.fgPill, 13.5f) {
            finishCurrentComposing()
            showKeyboardPage(KeyboardPage.SYM1)
        }
        val btnEmojiInline = if (dedicatedEmojiKey) {
            createIconKeyButton(
                GboardIcons.Type.EMOJI,
                palette.textPrimary,
                palette.bgFuncKey,
                palette.bgFuncPressed,
                "Emoji"
            ) {
                onOpenPanel(KeyboardFeaturePanels.PanelMode.EMOJI)
            }
        } else null
        val btnComma = createFastTextKey(",", palette.bgFuncKey, palette.bgFuncPressed, symSize, popupLabel = ",") {
            commitTextRouted(",")
        }
        val spaceBtn = createSpacebarKey("")
        spaceBtn.contentDescription = "Space"
        btnAbcSpaceKey = spaceBtn

        val btnDot = createFastTextKey(".", palette.bgFuncKey, palette.bgFuncPressed, symSize, popupLabel = ".") {
            commitTextRouted(".")
        }
        val enterBtn = createEnterPillButton()

        listOfNotNull(btnSym, btnEmojiInline, btnComma, spaceBtn, btnDot, enterBtn).forEach {
            registerResizable(it, 1f)
        }

        if (isSplit) {
            val spaceBtnRight = createSpacebarKey("")
            spaceBtnRight.contentDescription = "Space"
            registerResizable(spaceBtnRight, 1f)
            row4.addView(btnSym, keyParams(1.25f, dp(keyHeightDp)))
            if (btnEmojiInline != null) {
                row4.addView(btnEmojiInline, keyParams(0.9f, dp(keyHeightDp)))
            }
            row4.addView(btnComma, keyParams(0.85f, dp(keyHeightDp)))
            row4.addView(spaceBtn, keyParams(if (btnEmojiInline != null) 1.75f else 2.25f, dp(keyHeightDp)))
            row4.addView(View(context), LinearLayout.LayoutParams(0, dp(keyHeightDp), 1.3f))
            row4.addView(spaceBtnRight, keyParams(2.25f, dp(keyHeightDp)))
            row4.addView(btnDot, keyParams(0.85f, dp(keyHeightDp)))
            row4.addView(enterBtn, keyParams(1.35f, dp(keyHeightDp)))
        } else if (btnEmojiInline != null) {
            row4.addView(btnSym, keyParams(1.3f, dp(keyHeightDp)))
            row4.addView(btnEmojiInline, keyParams(0.95f, dp(keyHeightDp)))
            row4.addView(btnComma, keyParams(0.9f, dp(keyHeightDp)))
            row4.addView(spaceBtn, keyParams(4.25f, dp(keyHeightDp)))
            row4.addView(btnDot, keyParams(0.9f, dp(keyHeightDp)))
            row4.addView(enterBtn, keyParams(1.55f, dp(keyHeightDp)))
        } else {
            row4.addView(btnSym, keyParams(1.4f, dp(keyHeightDp)))
            row4.addView(btnComma, keyParams(0.95f, dp(keyHeightDp)))
            row4.addView(spaceBtn, keyParams(5.05f, dp(keyHeightDp)))
            row4.addView(btnDot, keyParams(0.95f, dp(keyHeightDp)))
            row4.addView(enterBtn, keyParams(1.55f, dp(keyHeightDp)))
        }
        container.addView(row4, rowParams(bottomMarginDp = 0))

        return container
    }

    private fun buildSymbolsPage(isPage2: Boolean): LinearLayout {
        val container = createPageContainer()
        val isSplit = keyboardMode == KeyboardPrefs.MODE_SPLIT

        val row1 = createRowLayout()
        val chars1 = if (!isPage2) "1234567890" else "~`|•√π÷×§Δ"
        for (i in chars1.indices) {
            if (isSplit && i == 5) {
                row1.addView(View(context), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.6f))
            }
            val ch = chars1[i]
            val btn = createFastTextKey(ch.toString(), palette.bgKey, palette.bgKeyPressed, 17f) {
                commitTextRouted(ch.toString())
            }
            row1.addView(btn, keyParams(1f, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        container.addView(row1, weightedRowParams())

        val row2 = createRowLayout()
        val chars2 = if (!isPage2) "@#\$_&-+()/" else "£¢€¥^°={}\\"
        for (i in chars2.indices) {
            if (isSplit && i == 5) {
                row2.addView(View(context), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.6f))
            }
            val ch = chars2[i]
            val btn = createFastTextKey(ch.toString(), palette.bgKey, palette.bgKeyPressed, 17f) {
                commitTextRouted(ch.toString())
            }
            row2.addView(btn, keyParams(1f, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        container.addView(row2, weightedRowParams())

        val row3 = createRowLayout()
        val toggleSymBtn = createFastTextKey(
            if (!isPage2) "=\\<" else "?123",
            palette.bgFuncKey,
            palette.bgFuncPressed,
            14f
        ) {
            showKeyboardPage(if (!isPage2) KeyboardPage.SYM2 else KeyboardPage.SYM1)
        }
        row3.addView(toggleSymBtn, keyParams(if (isSplit) 1.35f else 1.45f, ViewGroup.LayoutParams.MATCH_PARENT))

        val chars3 = if (!isPage2) "*\"':;!?" else "%©®™✓[]"
        for (i in chars3.indices) {
            if (isSplit && i == 4) {
                row3.addView(View(context), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.4f))
            }
            val ch = chars3[i]
            val btn = createFastTextKey(ch.toString(), palette.bgKey, palette.bgKeyPressed, 17f) {
                commitTextRouted(ch.toString())
            }
            row3.addView(btn, keyParams(1f, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        val bsBtn = createBackspaceKey()
        row3.addView(bsBtn, keyParams(if (isSplit) 1.35f else 1.45f, ViewGroup.LayoutParams.MATCH_PARENT))
        container.addView(row3, weightedRowParams())

        val row4 = createRowLayout()
        val btnAbc = createPillKeyButton("ABC", palette.bgPill, palette.bgPillPressed, palette.fgPill, 13.5f) {
            showKeyboardPage(KeyboardPage.ABC)
        }
        val leftChar = if (!isPage2) "," else "<"
        val rightChar = if (!isPage2) "." else ">"
        val btnLeft = createFastTextKey(leftChar, palette.bgFuncKey, palette.bgFuncPressed, 18f) {
            commitTextRouted(leftChar)
        }
        val btnNumpad = createFastTextKey("12\n34", palette.bgFuncKey, palette.bgFuncPressed, 10f) {
            showKeyboardPage(KeyboardPage.NUMPAD)
        }
        val spaceBtn = createFastTextKey(" ", palette.bgKey, palette.bgKeyPressed, 13f) {
            commitTextRouted(" ")
        }
        spaceBtn.contentDescription = "Space"
        val btnRight = createFastTextKey(rightChar, palette.bgFuncKey, palette.bgFuncPressed, 18f) {
            commitTextRouted(rightChar)
        }
        val enterBtn = createEnterPillButton()

        if (isSplit) {
            val spaceBtnR = createFastTextKey(" ", palette.bgKey, palette.bgKeyPressed, 13f) {
                commitTextRouted(" ")
            }
            spaceBtnR.contentDescription = "Space"
            row4.addView(btnAbc, keyParams(1.3f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(btnLeft, keyParams(0.9f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(btnNumpad, keyParams(0.95f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(spaceBtn, keyParams(1.85f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(View(context), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.3f))
            row4.addView(spaceBtnR, keyParams(2.15f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(btnRight, keyParams(0.9f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(enterBtn, keyParams(1.45f, ViewGroup.LayoutParams.MATCH_PARENT))
        } else {
            row4.addView(btnAbc, keyParams(1.45f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(btnLeft, keyParams(1.0f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(btnNumpad, keyParams(1.05f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(spaceBtn, keyParams(3.75f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(btnRight, keyParams(1.0f, ViewGroup.LayoutParams.MATCH_PARENT))
            row4.addView(enterBtn, keyParams(1.65f, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        container.addView(row4, weightedRowParams(bottomMarginDp = 0))

        return container
    }

    private fun buildNumpadPage(): LinearLayout {
        val container = createPageContainer()

        val rows = listOf(
            listOf("1", "2", "3", "-"),
            listOf("4", "5", "6", "␣"),
            listOf("7", "8", "9", "⌫")
        )
        for (r in rows) {
            val rowLayout = createRowLayout()
            for (item in r) {
                val view: View = when (item) {
                    "⌫" -> createBackspaceKey()
                    "␣" -> createFastTextKey("Khoảng trắng", palette.bgFuncKey, palette.bgFuncPressed, 12f) {
                        commitTextRouted(" ")
                    }
                    "-" -> createFastTextKey("-", palette.bgFuncKey, palette.bgFuncPressed, 20f) {
                        commitTextRouted("-")
                    }
                    else -> createFastTextKey(item, palette.bgKey, palette.bgKeyPressed, 20f) {
                        commitTextRouted(item)
                    }
                }
                rowLayout.addView(view, keyParams(1f, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            container.addView(rowLayout, weightedRowParams())
        }

        val row4 = createRowLayout()
        val btnAbc = createPillKeyButton("ABC", palette.bgPill, palette.bgPillPressed, palette.fgPill, 13.5f) {
            showKeyboardPage(KeyboardPage.ABC)
        }
        val btnZero = createFastTextKey("0", palette.bgKey, palette.bgKeyPressed, 20f) {
            commitTextRouted("0")
        }
        val btnDot = createFastTextKey(".", palette.bgFuncKey, palette.bgFuncPressed, 20f) {
            commitTextRouted(".")
        }
        val btnEnter = createEnterPillButton()

        row4.addView(btnAbc, keyParams(1f, ViewGroup.LayoutParams.MATCH_PARENT))
        row4.addView(btnZero, keyParams(1f, ViewGroup.LayoutParams.MATCH_PARENT))
        row4.addView(btnDot, keyParams(1f, ViewGroup.LayoutParams.MATCH_PARENT))
        row4.addView(btnEnter, keyParams(1f, ViewGroup.LayoutParams.MATCH_PARENT))
        container.addView(row4, weightedRowParams(bottomMarginDp = 0))

        return container
    }

    private fun createLetterWithSuperscriptKey(baseChar: Char, digitHint: Char): FrameLayout {
        val radius = dp(keyCornerRadiusDp)
        val frame = FrameLayout(context).apply {
            background = GboardStyle.stateRounded(palette.bgKey, palette.bgKeyPressed, radius)
            contentDescription = baseChar.toString()
        }

        val letterTv = TextView(context).apply {
            text = baseChar.toString()
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, keyFontSizeSp.toFloat())
            typeface = keyTypeface
            gravity = Gravity.CENTER
            if (!palette.keyBordersEnabled && (!palette.isLight || palette.hasBackgroundImage)) {
                setShadowLayer(4f, 0f, 1.5f, Color.argb(180, 0, 0, 0))
            }
        }
        frame.addView(letterTv, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val digitTv = TextView(context).apply {
            text = digitHint.toString()
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = keyTypeface
            setPadding(0, dp(2), dp(4), 0)
            if (!palette.keyBordersEnabled && (!palette.isLight || palette.hasBackgroundImage)) {
                setShadowLayer(3f, 0f, 1f, Color.argb(160, 0, 0, 0))
            }
        }
        frame.addView(digitTv, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.END
        ))

        abcLetterViews.add(letterTv to baseChar)
        fontSizeResizableKeys.add(letterTv to 0f)
        keySpecs[frame] = KeySpec.Letter(baseChar, digitHint)
        return frame
    }

    private fun createSimpleLetterKey(baseChar: Char): FrameLayout {
        val radius = dp(keyCornerRadiusDp)
        val frame = FrameLayout(context).apply {
            background = GboardStyle.stateRounded(palette.bgKey, palette.bgKeyPressed, radius)
            contentDescription = baseChar.toString()
        }
        val tv = TextView(context).apply {
            text = baseChar.toString()
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, keyFontSizeSp.toFloat())
            typeface = keyTypeface
            gravity = Gravity.CENTER
            if (!palette.keyBordersEnabled && (!palette.isLight || palette.hasBackgroundImage)) {
                setShadowLayer(4f, 0f, 1.5f, Color.argb(180, 0, 0, 0))
            }
        }
        frame.addView(tv, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        abcLetterViews.add(tv to baseChar)
        fontSizeResizableKeys.add(tv to 0f)
        keySpecs[frame] = KeySpec.Letter(baseChar, null)
        return frame
    }

    private fun createFastTextKey(
        label: String,
        bgColor: Int,
        pressedColor: Int,
        textSizeSp: Float,
        popupLabel: String? = if (label.length == 1 && !label[0].isWhitespace()) label else null,
        onTap: () -> Unit
    ): TextView {
        val isSingleChar = label.length == 1 && !label[0].isWhitespace()
        val scaledSize = if (isSingleChar) {
            (keyFontSizeSp - (19f - textSizeSp)).coerceIn(12f, 25f)
        } else {
            textSizeSp
        }
        return TextView(context).apply {
            text = label
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, scaledSize)
            typeface = keyTypeface
            gravity = Gravity.CENTER
            background = GboardStyle.stateRounded(bgColor, pressedColor, dp(keyCornerRadiusDp))
            if (!palette.keyBordersEnabled && (!palette.isLight || palette.hasBackgroundImage)) {
                setShadowLayer(4f, 0f, 1.5f, Color.argb(180, 0, 0, 0))
            }
            contentDescription = label
            if (isSingleChar) {
                fontSizeResizableKeys.add(this to (textSizeSp - 19f))
            }
            keySpecs[this] = KeySpec.Tap(
                isModifier = false,
                popupLabelProvider = { popupLabel },
                onTap = onTap
            )
        }
    }

    private fun createSpacebarKey(initialLabel: String): TextView {
        val radius = dp(keyCornerRadiusDp)
        return TextView(context).apply {
            text = initialLabel
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = keyTypeface
            maxLines = 1
            isSingleLine = true
            setPadding(dp(6), 0, dp(6), 0)
            gravity = Gravity.CENTER
            background = GboardStyle.stateRounded(palette.bgKey, palette.bgKeyPressed, radius)
            contentDescription = "Space"
            keySpecs[this] = KeySpec.Space
        }
    }

    private fun createPillKeyButton(
        label: String,
        bgColor: Int,
        pressedColor: Int,
        fgColor: Int,
        textSizeSp: Float,
        onClick: () -> Unit
    ): TextView {
        val pillRadius = dp(keyCornerRadiusDp.coerceAtLeast(18))
        return TextView(context).apply {
            text = label
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            setTypeface(keyTypeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GboardStyle.stateRounded(bgColor, pressedColor, pillRadius)
            stateListAnimator = null
            elevation = 0f
            translationZ = 0f
            setPadding(0, 0, 0, 0)
            contentDescription = label
            keySpecs[this] = KeySpec.Tap(isModifier = true, popupLabelProvider = null, onTap = onClick)
        }
    }

    private fun createIconKeyButton(
        iconType: GboardIcons.Type,
        fgColor: Int,
        bgColor: Int,
        pressedColor: Int,
        desc: String,
        onClick: () -> Unit
    ): ImageButton {
        return ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(iconType, fgColor, dp(20)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.stateRounded(bgColor, pressedColor, dp(keyCornerRadiusDp))
            stateListAnimator = null
            elevation = 0f
            contentDescription = desc
            keySpecs[this] = KeySpec.Tap(
                isModifier = iconType == GboardIcons.Type.SHIFT,
                popupLabelProvider = null,
                onTap = onClick
            )
        }
    }

    private fun createEnterPillButton(): ImageButton {
        val pillRadius = dp(keyCornerRadiusDp.coerceAtLeast(18))
        return ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.ENTER, palette.fgPill, dp(20)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.stateRounded(palette.bgEnterPill, palette.bgEnterPressed, pillRadius)
            stateListAnimator = null
            elevation = 0f
            contentDescription = "Enter"
            keySpecs[this] = KeySpec.Tap(isModifier = false, popupLabelProvider = null) {
                performEnterKey()
            }
        }
    }

    private fun createBackspaceKey(): ImageButton {
        return ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.BACKSPACE, palette.textPrimary, dp(20)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.stateRounded(palette.bgFuncKey, palette.bgFuncPressed, dp(keyCornerRadiusDp))
            stateListAnimator = null
            elevation = 0f
            contentDescription = "Backspace"
            keySpecs[this] = KeySpec.Backspace
        }
    }

    // ------------------------------------------------------------------------
    // Unified Multi-Touch Page Event Dispatcher
    // ------------------------------------------------------------------------

    private inner class TouchDispatchLinearLayout(ctx: Context) : LinearLayout(ctx) {
        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

        override fun onTouchEvent(event: MotionEvent): Boolean {
            return handlePageTouchEvent(this, event)
        }
    }

    private fun findKeyAt(page: ViewGroup, x: Float, y: Float): View? {
        var bestRow: ViewGroup? = null
        var bestRowDistY = Float.MAX_VALUE
        for (i in 0 until page.childCount) {
            val row = page.getChildAt(i) as? ViewGroup ?: continue
            if (row.visibility != View.VISIBLE || row.height <= 0) continue
            val top = row.top.toFloat()
            val bottom = row.bottom.toFloat()
            val distY = when {
                y < top -> top - y
                y > bottom -> y - bottom
                else -> 0f
            }
            if (distY < bestRowDistY) {
                bestRowDistY = distY
                bestRow = row
                if (distY == 0f) break
            }
        }
        val row = bestRow ?: return null
        val localX = x - row.left
        var bestKey: View? = null
        var bestDistX = Float.MAX_VALUE
        for (j in 0 until row.childCount) {
            val child = row.getChildAt(j)
            if (child.visibility != View.VISIBLE || child.width <= 0) continue
            if (!keySpecs.containsKey(child)) continue
            val left = child.left.toFloat()
            val right = child.right.toFloat()
            val distX = when {
                localX < left -> left - localX
                localX > right -> localX - right
                else -> 0f
            }
            if (distX < bestDistX) {
                bestDistX = distX
                bestKey = child
                if (distX == 0f) break
            }
        }
        return bestKey
    }

    private fun handlePageTouchEvent(page: ViewGroup, event: MotionEvent): Boolean {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        val spaceStepPx = dp(12).toFloat()
        val longPressCancelSlopPx = dp(24).toFloat()
        val topAbortLimitPx = -dp(56).toFloat()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val actionIdx = event.actionIndex
                val pid = event.getPointerId(actionIdx)
                val x = event.getX(actionIdx)
                val y = event.getY(actionIdx)
                val targetView = findKeyAt(page, x, y) ?: return true
                val spec = keySpecs[targetView] ?: return true

                if (spec !is KeySpec.Backspace) {
                    mainHandler.removeCallbacks(backspaceRepeatRunnable)
                }

                flushPriorRolloverPointers(excludeView = targetView)

                activePointers.remove(pid)?.let { old ->
                    old.pendingTask?.let { mainHandler.removeCallbacks(it) }
                    updateViewPressedState(old.view)
                }

                val ptr = ActiveTouchPointer(
                    pointerId = pid,
                    view = targetView,
                    spec = spec,
                    downX = x,
                    downY = y,
                    lastStepX = x
                )
                activePointers[pid] = ptr
                targetView.isPressed = true
                KeyboardFeedbackManager.playKeyFeedback(context, targetView)

                when (spec) {
                    is KeySpec.Letter -> {
                        val curLabel = if (isShiftOn) spec.baseChar.uppercaseChar().toString() else spec.baseChar.toString()
                        showKeyPopup(targetView, curLabel)
                        val hint = spec.digitHint
                        if (hint != null) {
                            val r = Runnable {
                                if (!ptr.committed && !ptr.cancelled) {
                                    ptr.longPressTriggered = true
                                    ptr.pendingTask = null
                                    showKeyPopup(targetView, hint.toString())
                                    KeyboardFeedbackManager.playKeyFeedback(context, targetView)
                                    if (hint.isDigit()) {
                                        onDigitPressed(hint)
                                    } else {
                                        commitTextRouted(hint.toString())
                                    }
                                }
                            }
                            ptr.pendingTask = r
                            mainHandler.postDelayed(r, 340L)
                        }
                    }
                    is KeySpec.Tap -> {
                        val lbl = spec.popupLabelProvider?.invoke()
                        if (lbl != null) {
                            showKeyPopup(targetView, lbl)
                        } else {
                            hideKeyPopupImmediate()
                        }
                    }
                    is KeySpec.Space -> {
                        hideKeyPopupImmediate()
                        val hasCursorTarget = activeInlineOrScratchBuffer() != null || bridge.currentInputConnection() != null
                        val allowSlide = KeyboardPrefs.isSpaceCursorControl(context) && hasCursorTarget
                        if (allowSlide) {
                            val r = Runnable {
                                if (!ptr.committed && !ptr.cancelled) {
                                    ptr.cursorMode = true
                                    ptr.pendingTask = null
                                    (targetView as? TextView)?.text = "◀   Di chuyển con trỏ   ▶"
                                }
                            }
                            ptr.pendingTask = r
                            mainHandler.postDelayed(r, 260L)
                        }
                    }
                    is KeySpec.Backspace -> {
                        hideKeyPopupImmediate()
                        performBackspace()
                        mainHandler.removeCallbacks(backspaceRepeatRunnable)
                        mainHandler.postDelayed(backspaceRepeatRunnable, 380L)
                    }
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val pid = event.getPointerId(i)
                    val ptr = activePointers[pid] ?: continue
                    if (ptr.committed || ptr.cancelled) continue
                    val x = event.getX(i)
                    val y = event.getY(i)

                    when (ptr.spec) {
                        is KeySpec.Space -> {
                            val inlineOrScratch = activeInlineOrScratchBuffer()
                            val allowSlide = KeyboardPrefs.isSpaceCursorControl(context) &&
                                (inlineOrScratch != null || bridge.currentInputConnection() != null)
                            if (allowSlide) {
                                val totalDx = abs(x - ptr.downX)
                                if (!ptr.cursorMode && totalDx > touchSlop * 1.4f) {
                                    ptr.pendingTask?.let { mainHandler.removeCallbacks(it) }
                                    ptr.pendingTask = null
                                    ptr.cursorMode = true
                                    (ptr.view as? TextView)?.text = "◀   Di chuyển con trỏ   ▶"
                                    ptr.lastStepX = x
                                }
                                if (ptr.cursorMode) {
                                    val delta = x - ptr.lastStepX
                                    if (abs(delta) >= spaceStepPx) {
                                        val steps = (abs(delta) / spaceStepPx).toInt().coerceAtMost(4)
                                        if (inlineOrScratch != null) {
                                            inlineOrScratch.moveCursorBy(if (delta > 0) steps else -steps)
                                            refreshActiveBufferDisplay()
                                        } else {
                                            val code = if (delta > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                                            finishHostComposing()
                                            repeat(steps) { bridge.sendDownUpKey(code) }
                                        }
                                        if (KeyboardPrefs.isHapticEnabled(context)) {
                                            KeyboardFeedbackManager.previewHaptic(context, 28, ptr.view)
                                        }
                                        ptr.lastStepX += (if (delta > 0) 1f else -1f) * steps * spaceStepPx
                                    }
                                }
                            }
                        }
                        is KeySpec.Backspace -> {
                            val allowSwipeDelete = KeyboardPrefs.isSwipeDeleteEnabled(context) &&
                                activeInlineOrScratchBuffer() == null &&
                                bridge.currentInputConnection() != null
                            if (allowSwipeDelete) {
                                val dragLeftPx = ptr.downX - x
                                if (!ptr.swipeDeleteMode && dragLeftPx > dp(22)) {
                                    ptr.swipeDeleteMode = true
                                    mainHandler.removeCallbacks(backspaceRepeatRunnable)
                                    finishHostComposing()
                                    val ic = bridge.currentInputConnection()
                                    val ext = ic?.getExtractedText(ExtractedTextRequest(), 0)
                                    ptr.initialCursorEnd = ext?.selectionEnd ?: -1
                                }
                                if (ptr.swipeDeleteMode) {
                                    val targetWords = ((dragLeftPx - dp(16)) / dp(26)).toInt().coerceIn(0, 12)
                                    if (targetWords != ptr.swipeSelectedCount) {
                                        ptr.swipeSelectedCount = targetWords
                                        updateSwipeDeleteSelection(targetWords)
                                    }
                                }
                            }
                        }
                        is KeySpec.Letter, is KeySpec.Tap -> {
                            if (abs(x - ptr.downX) > longPressCancelSlopPx || abs(y - ptr.downY) > longPressCancelSlopPx) {
                                ptr.pendingTask?.let { mainHandler.removeCallbacks(it) }
                                ptr.pendingTask = null
                            }
                            if (y < topAbortLimitPx) {
                                ptr.cancelled = true
                                ptr.pendingTask?.let { mainHandler.removeCallbacks(it) }
                                ptr.pendingTask = null
                                updateViewPressedState(ptr.view)
                                hideKeyPopupImmediate()
                            }
                        }
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val actionIdx = event.actionIndex
                val pid = event.getPointerId(actionIdx)
                val ptr = activePointers.remove(pid) ?: return true
                ptr.pendingTask?.let { mainHandler.removeCallbacks(it) }
                ptr.pendingTask = null
                updateViewPressedState(ptr.view)

                when (val spec = ptr.spec) {
                    is KeySpec.Space -> {
                        (ptr.view as? TextView)?.text = ""
                        if (!ptr.committed && !ptr.cancelled && !ptr.cursorMode) {
                            ptr.committed = true
                            commitTextRouted(" ")
                        }
                    }
                    is KeySpec.Backspace -> {
                        mainHandler.removeCallbacks(backspaceRepeatRunnable)
                        if (ptr.swipeDeleteMode) {
                            ptr.swipeDeleteMode = false
                            val ic = bridge.currentInputConnection()
                            val selected = ic?.getSelectedText(0)
                            if (!selected.isNullOrEmpty()) {
                                ic.commitText("", 1)
                                lastCommittedPrevWord = ""
                                updateSuggestionsStrip()
                                refreshAutoCapitalizeState()
                            } else if (ptr.initialCursorEnd >= 0) {
                                ic?.setSelection(ptr.initialCursorEnd, ptr.initialCursorEnd)
                            }
                        }
                    }
                    is KeySpec.Letter -> {
                        if (!ptr.committed && !ptr.cancelled && !ptr.longPressTriggered) {
                            ptr.committed = true
                            onLetterPressed(spec.baseChar)
                        }
                    }
                    is KeySpec.Tap -> {
                        if (!ptr.committed && !ptr.cancelled) {
                            ptr.committed = true
                            spec.onTap()
                        }
                    }
                }

                if (activePointers.isEmpty()) {
                    scheduleHideKeyPopup(52L)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                clearActiveTouches()
                hideKeyPopupImmediate()
                return true
            }

            else -> return false
        }
    }

    private fun flushPriorRolloverPointers(excludeView: View) {
        if (activePointers.isEmpty()) return
        for (prior in activePointers.values) {
            if (prior.committed || prior.cancelled || prior.view === excludeView) continue
            val flushable = when (val spec = prior.spec) {
                is KeySpec.Letter -> !prior.longPressTriggered
                is KeySpec.Tap -> !spec.isModifier
                is KeySpec.Space -> !prior.cursorMode
                is KeySpec.Backspace -> false
            }
            if (!flushable) continue

            prior.pendingTask?.let { mainHandler.removeCallbacks(it) }
            prior.pendingTask = null
            prior.committed = true
            updateViewPressedState(prior.view)

            when (val spec = prior.spec) {
                is KeySpec.Letter -> onLetterPressed(spec.baseChar)
                is KeySpec.Tap -> spec.onTap()
                is KeySpec.Space -> {
                    (prior.view as? TextView)?.text = ""
                    commitTextRouted(" ")
                }
                is KeySpec.Backspace -> Unit
            }
        }
    }

    private fun updateViewPressedState(view: View) {
        val stillHeld = activePointers.values.any { !it.committed && !it.cancelled && it.view === view }
        view.isPressed = stillHeld
    }

    private fun clearActiveTouches() {
        mainHandler.removeCallbacks(backspaceRepeatRunnable)
        if (activePointers.isEmpty()) return
        for (ptr in activePointers.values) {
            ptr.pendingTask?.let { mainHandler.removeCallbacks(it) }
            ptr.pendingTask = null
            ptr.view.isPressed = false
            if (ptr.spec is KeySpec.Space) {
                (ptr.view as? TextView)?.text = ""
            }
            if (ptr.spec is KeySpec.Backspace && ptr.swipeDeleteMode) {
                ptr.swipeDeleteMode = false
                val ic = bridge.currentInputConnection()
                val ext = ic?.getExtractedText(ExtractedTextRequest(), 0)
                if (ext != null) {
                    ic.setSelection(ext.selectionEnd, ext.selectionEnd)
                }
            }
        }
        activePointers.clear()
    }

    private fun updateSwipeDeleteSelection(wordCount: Int) {
        val ic = bridge.currentInputConnection() ?: return
        val ext = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return
        val end = ext.selectionEnd.coerceAtLeast(0)
        if (wordCount <= 0) {
            ic.setSelection(end, end)
            return
        }
        val text = ext.text?.toString() ?: return
        var pos = end.coerceAtMost(text.length)
        var wordsSeen = 0
        while (pos > 0 && wordsSeen < wordCount) {
            while (pos > 0 && text[pos - 1].isWhitespace()) pos--
            while (pos > 0 && !text[pos - 1].isWhitespace()) pos--
            wordsSeen++
        }
        ic.setSelection(pos, end)
    }

    private fun showKeyPopup(anchor: View, label: String) {
        if (!KeyboardPrefs.isKeyPopupEnabled(context) || !::keyPopupBubble.isInitialized || !::rootContainer.isInitialized) return
        if (label.isBlank() || rootContainer.width <= 0) return

        mainHandler.removeCallbacks(hideKeyPopupRunnable)

        var relLeft = 0
        var relTop = 0
        var cur: View? = anchor
        while (cur != null && cur !== rootContainer) {
            relLeft += cur.left
            relTop += cur.top
            cur = cur.parent as? View
        }

        val pw = (anchor.width * 1.18f).toInt().coerceAtLeast(dp(42))
        val ph = dp(52)
        if (abs(cachedPopupWidthPx - pw) > dp(4)) {
            cachedPopupWidthPx = pw
            val lp = keyPopupBubble.layoutParams as? FrameLayout.LayoutParams ?: FrameLayout.LayoutParams(pw, ph)
            lp.width = pw
            lp.height = ph
            keyPopupBubble.layoutParams = lp
        }

        val bubbleW = cachedPopupWidthPx
        val left = (relLeft + (anchor.width - bubbleW) / 2)
            .coerceIn(dp(4), (rootContainer.width - bubbleW - dp(4)).coerceAtLeast(dp(4)))
        val top = (relTop - ph + dp(6)).coerceAtLeast(dp(2))

        keyPopupBubble.translationX = left.toFloat()
        keyPopupBubble.translationY = top.toFloat()
        keyPopupBubble.text = label
        if (!popupVisible) {
            keyPopupBubble.visibility = View.VISIBLE
            popupVisible = true
        }
    }

    private fun scheduleHideKeyPopup(delayMs: Long = 52L) {
        if (!::keyPopupBubble.isInitialized) return
        mainHandler.removeCallbacks(hideKeyPopupRunnable)
        if (delayMs <= 0L) {
            hideKeyPopupImmediate()
        } else {
            mainHandler.postDelayed(hideKeyPopupRunnable, delayMs)
        }
    }

    private fun hideKeyPopupImmediate() {
        mainHandler.removeCallbacks(hideKeyPopupRunnable)
        if (::keyPopupBubble.isInitialized && popupVisible) {
            keyPopupBubble.visibility = View.GONE
            popupVisible = false
        }
    }

    private fun updateLetterKeyCases() {
        for ((tv, ch) in abcLetterViews) {
            tv.text = if (isShiftOn) ch.uppercaseChar().toString() else ch.toString()
        }
        btnShiftKey?.let { shift ->
            shift.background = if (isShiftOn) shiftOnBg else shiftOffBg
            shift.setImageDrawable(if (isShiftOn) shiftOnIcon else shiftOffIcon)
        }
    }

    // ------------------------------------------------------------------------
    // Input Routing (Host InputConnection vs Inline Panel vs Overlay Scratch)
    // ------------------------------------------------------------------------

    private fun onLetterPressed(baseLower: Char) {
        suggestionsDismissedForToken = false
        justEndedSentencePunct = false

        val typedChar = if (isShiftOn) baseLower.uppercaseChar() else baseLower
        if (isShiftOn) {
            isShiftOn = false
            manualShiftOverride = false
            updateLetterKeyCases()
        }

        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            inlineBuffer.appendLetter(typedChar, isVietnameseMode)
            refreshActiveBufferDisplay()
            return
        }

        val ic = bridge.currentInputConnection() ?: return
        if (!isVietnameseMode) {
            finishHostComposing()
            ic.commitText(typedChar.toString(), 1)
            cachedEnWord = if (justCommittedSeparator || cachedEnWord.length >= 24) {
                typedChar.toString()
            } else {
                cachedEnWord + typedChar
            }
            justCommittedSeparator = false
        } else if (!telexSession.isEmpty() || justCommittedSeparator) {
            justCommittedSeparator = false
            val converted = telexSession.step(typedChar)
            pendingComposingUpdates++
            ic.setComposingText(converted, 1)
        } else {
            val existingWord = extractTrailingWordAtEnd(ic)
            if (existingWord != null) {
                telexSession.attachWord(existingWord)
                val converted = telexSession.step(typedChar)
                pendingComposingUpdates++
                ic.beginBatchEdit()
                ic.deleteSurroundingText(existingWord.length, 0)
                ic.setComposingText(converted, 1)
                ic.endBatchEdit()
            } else {
                val converted = telexSession.step(typedChar)
                pendingComposingUpdates++
                ic.setComposingText(converted, 1)
            }
            justCommittedSeparator = false
        }
        updateSuggestionsStrip()
    }

    private fun onDigitPressed(digit: Char) {
        justEndedSentencePunct = false
        cachedEnWord = ""
        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            inlineBuffer.appendDigit(digit)
            refreshActiveBufferDisplay()
            return
        }

        val ic = bridge.currentInputConnection() ?: return
        val hadComposing = !telexSession.isEmpty()
        if (hadComposing) {
            ic.beginBatchEdit()
            pendingComposingUpdates++
            ic.finishComposingText()
            telexSession.clear()
            ic.commitText(digit.toString(), 1)
            ic.endBatchEdit()
        } else {
            ic.commitText(digit.toString(), 1)
        }
        justCommittedSeparator = true
        updateSuggestionsStrip()
    }

    private fun commitTextRouted(text: String) {
        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            inlineBuffer.appendLiteral(text)
            refreshActiveBufferDisplay()
            return
        }

        val ic = bridge.currentInputConnection() ?: return
        val isWordSeparator = text == " " || text == "." || text == "," || text == "?" || text == "!"
        val activeWord = when {
            !isWordSeparator -> null
            isVietnameseMode && !telexSession.isEmpty() -> telexSession.currentText
            !isVietnameseMode && cachedEnWord.isNotEmpty() -> cachedEnWord
            justCommittedSeparator -> null
            else -> resolveCurrentHostWord(ic)
        }

        val hadComposing = !telexSession.isEmpty()
        if (hadComposing) {
            ic.beginBatchEdit()
            pendingComposingUpdates++
            ic.finishComposingText()
            telexSession.clear()
        }

        cachedEnWord = ""
        if (!activeWord.isNullOrEmpty() && isWordSeparator) {
            lastCommittedPrevWord = activeWord
        } else if (text.trim().isEmpty()) {
            lastCommittedPrevWord = lastCommittedPrevWord.ifEmpty {
                if (justCommittedSeparator) "" else findTrailingWord(ic.getTextBeforeCursor(24, 0)?.toString()?.trimEnd() ?: "") ?: ""
            }
        } else if (!isWordSeparator) {
            lastCommittedPrevWord = ""
        }

        ic.commitText(text, 1)
        if (hadComposing) {
            ic.endBatchEdit()
        }

        val wasSentencePunct = justEndedSentencePunct
        justEndedSentencePunct = (text == "." || text == "!" || text == "?")
        val needAutoCapIpc = text.endsWith('\n') ||
            (text == " " && (wasSentencePunct || !justCommittedSeparator && activeWord.isNullOrEmpty()))

        justCommittedSeparator = true
        suggestionsDismissedForToken = false
        if (needAutoCapIpc) {
            refreshAutoCapitalizeState()
        } else if (KeyboardPrefs.isAutoCapitalize(context) && isShiftOn && !manualShiftOverride) {
            isShiftOn = false
            updateLetterKeyCases()
        }
        updateSuggestionsStrip()
    }

    private fun performBackspace() {
        justEndedSentencePunct = false
        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            inlineBuffer.backspace(isVietnameseMode)
            refreshActiveBufferDisplay()
            return
        }

        val ic = bridge.currentInputConnection() ?: return

        if (isVietnameseMode && !telexSession.isEmpty()) {
            val converted = telexSession.backspace()
            pendingComposingUpdates++
            if (converted.isNotEmpty()) {
                ic.setComposingText(converted, 1)
            } else {
                ic.setComposingText("", 1)
                ic.finishComposingText()
            }
            updateSuggestionsStrip()
            return
        }

        if (!isVietnameseMode && cachedEnWord.isNotEmpty()) {
            cachedEnWord = cachedEnWord.dropLast(1)
        }

        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            cachedEnWord = ""
            justCommittedSeparator = false
            updateSuggestionsStrip()
            return
        }

        val before = ic.getTextBeforeCursor(20, 0)?.toString() ?: ""
        if (before.isEmpty()) {
            ic.deleteSurroundingText(1, 0)
            cachedEnWord = ""
            justCommittedSeparator = false
            lastCommittedPrevWord = ""
            refreshAutoCapitalizeState()
            updateSuggestionsStrip()
            return
        }

        val deleteLen = if (before.length >= 2 &&
            Character.isLowSurrogate(before.last()) &&
            Character.isHighSurrogate(before[before.length - 2])
        ) {
            2
        } else {
            1
        }

        if (isVietnameseMode) {
            val remaining = before.substring(0, before.length - deleteLen)
            val trailingWord = findTrailingWord(remaining)
            val after = ic.getTextAfterCursor(1, 0)?.toString() ?: ""
            val nextCharIsLetter = after.isNotEmpty() && after[0].isLetter()
            if (trailingWord != null && !nextCharIsLetter) {
                telexSession.attachWord(trailingWord)
                pendingComposingUpdates++
                ic.beginBatchEdit()
                ic.deleteSurroundingText(deleteLen + trailingWord.length, 0)
                ic.setComposingText(trailingWord, 1)
                ic.endBatchEdit()
                justCommittedSeparator = false
                updateSuggestionsStrip()
                return
            }
            justCommittedSeparator = remaining.isEmpty() || !remaining.last().isLetter()
        }

        ic.deleteSurroundingText(deleteLen, 0)
        val remaining = before.substring(0, (before.length - deleteLen).coerceAtLeast(0))
        if (remaining.isEmpty() || remaining.last().isWhitespace()) {
            lastCommittedPrevWord = ""
            cachedEnWord = ""
        } else if (!isVietnameseMode && cachedEnWord.isEmpty()) {
            cachedEnWord = findTrailingWord(remaining) ?: ""
        }
        refreshAutoCapitalizeState()
        updateSuggestionsStrip()
    }

    private fun extractTrailingWordAtEnd(ic: InputConnection): String? {
        return try {
            val after = ic.getTextAfterCursor(1, 0)?.toString() ?: ""
            if (after.isNotEmpty() && after[0].isLetter()) return null
            val before = ic.getTextBeforeCursor(16, 0)?.toString() ?: return null
            findTrailingWord(before)
        } catch (_: Throwable) {
            null
        }
    }

    private fun findTrailingWord(text: String): String? {
        if (text.isEmpty()) return null
        var start = text.length
        while (start > 0 && text[start - 1].isLetter()) {
            start--
        }
        val len = text.length - start
        if (len in 1..10) {
            return text.substring(start)
        }
        return null
    }

    private fun performEnterKey() {
        justEndedSentencePunct = false
        cachedEnWord = ""
        if (featurePanels.isInlineTarget(inputTarget)) {
            featurePanels.handleInlineEnter(inputTarget)
            return
        }
        if (bridge.isOverlayMode) {
            overlayScratchBuffer.appendLiteral("\n")
            refreshOverlayScratchBar()
            return
        }

        val ic = bridge.currentInputConnection() ?: return
        finishHostComposing()
        justCommittedSeparator = true

        val editorInfo = bridge.currentEditorInfo()
        val imeOptions = editorInfo?.imeOptions ?: 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        val isMultiLine = ((editorInfo?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val noActionFlag = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0

        if (!isMultiLine && !noActionFlag &&
            (action == EditorInfo.IME_ACTION_SEND ||
                action == EditorInfo.IME_ACTION_SEARCH ||
                action == EditorInfo.IME_ACTION_GO ||
                action == EditorInfo.IME_ACTION_DONE ||
                action == EditorInfo.IME_ACTION_NEXT)
        ) {
            ic.performEditorAction(action)
        } else {
            bridge.sendDownUpKey(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun finishCurrentComposing() {
        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            inlineBuffer.finishComposing()
            refreshActiveBufferDisplay()
        } else {
            finishHostComposing()
        }
    }

    private fun finishHostComposing() {
        if (!telexSession.isEmpty()) {
            try {
                pendingComposingUpdates++
                bridge.currentInputConnection()?.finishComposingText()
            } catch (_: Throwable) {
            }
            telexSession.clear()
        }
    }

    // ------------------------------------------------------------------------
    // Panel Visibility & HostCallbacks Implementation
    // ------------------------------------------------------------------------

    private fun syncActivePanelField() {
        activePanel = if (activeLowerPanel != KeyboardFeaturePanels.PanelMode.NONE) {
            activeLowerPanel
        } else {
            activeTopPanel
        }
    }

    private fun defaultInputTargetForTopPanel(top: KeyboardFeaturePanels.PanelMode): KeyboardFeaturePanels.InputTarget {
        return when (top) {
            KeyboardFeaturePanels.PanelMode.TRANSLATE -> KeyboardFeaturePanels.InputTarget.INLINE_TRANSLATE
            KeyboardFeaturePanels.PanelMode.AI_CHAT -> KeyboardFeaturePanels.InputTarget.INLINE_AI
            KeyboardFeaturePanels.PanelMode.NOTEBOOK -> KeyboardFeaturePanels.InputTarget.INLINE_NOTEBOOK
            KeyboardFeaturePanels.PanelMode.BROWSER -> {
                if (featurePanels.browserPanel.currentSubView == KeyboardBrowserPanel.SubView.SEARCH_HOME) {
                    KeyboardFeaturePanels.InputTarget.INLINE_BROWSER
                } else {
                    KeyboardFeaturePanels.InputTarget.HOST_APP
                }
            }
            else -> KeyboardFeaturePanels.InputTarget.HOST_APP
        }
    }

    private fun isTopPanelMode(mode: KeyboardFeaturePanels.PanelMode): Boolean {
        return mode == KeyboardFeaturePanels.PanelMode.TRANSLATE ||
            mode == KeyboardFeaturePanels.PanelMode.AI_CHAT ||
            mode == KeyboardFeaturePanels.PanelMode.NOTEBOOK ||
            mode == KeyboardFeaturePanels.PanelMode.BROWSER
    }

    private fun applyPanelVisibility() {
        if (!isInputViewBuilt || !::rootContainer.isInitialized) return
        val isResize = activeLowerPanel == KeyboardFeaturePanels.PanelMode.RESIZE
        if (::topPanelSlot.isInitialized && !isPanelDragSession) {
            val lp = topPanelSlot.layoutParams
            if (isResize && !bridge.isOverlayMode) {
                topPanelSlot.visibility = View.INVISIBLE
                val headroom = dp(KeyboardPrefs.MAX_BOTTOM_OFFSET_DP + 140)
                if (lp != null && lp.height != headroom) {
                    lp.height = headroom
                    topPanelSlot.layoutParams = lp
                }
            } else {
                topPanelSlot.visibility = View.VISIBLE
                if (lp != null && lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    topPanelSlot.layoutParams = lp
                }
            }
        }
        if (!isResize) {
            isResizeDragActive = false
            resetResizeVisualTransform()
        }

        translatePanel.visibility =
            if (activeTopPanel == KeyboardFeaturePanels.PanelMode.TRANSLATE) View.VISIBLE else View.GONE
        aiPanel.visibility =
            if (activeTopPanel == KeyboardFeaturePanels.PanelMode.AI_CHAT) View.VISIBLE else View.GONE
        notebookPanel.visibility =
            if (activeTopPanel == KeyboardFeaturePanels.PanelMode.NOTEBOOK) View.VISIBLE else View.GONE
        if (::browserPanel.isInitialized) {
            browserPanel.visibility =
                if (activeTopPanel == KeyboardFeaturePanels.PanelMode.BROWSER) View.VISIBLE else View.GONE
        }
        resizeOverlayView.visibility =
            if (isResize) View.VISIBLE else View.GONE

        val showTranslateLangPicker = activeTopPanel == KeyboardFeaturePanels.PanelMode.TRANSLATE &&
            featurePanels.isTranslateLangPickerOpen()

        val showLowerReplacement = activeLowerPanel == KeyboardFeaturePanels.PanelMode.HUB_GRID ||
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.EMOJI ||
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.CLIPBOARD ||
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.TEXT_EDIT ||
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.SOUND_HAPTIC ||
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.FONT_SIZE ||
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.MODE ||
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.LANGUAGE ||
            showTranslateLangPicker

        keyboardDeckContainer.visibility = if (showLowerReplacement) View.GONE else View.VISIBLE
        hubPanel.visibility =
            if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.HUB_GRID) View.VISIBLE else View.GONE
        emojiPanel.visibility =
            if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.EMOJI) View.VISIBLE else View.GONE
        clipboardPanel.visibility =
            if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.CLIPBOARD) View.VISIBLE else View.GONE
        textEditPanel.visibility =
            if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.TEXT_EDIT) View.VISIBLE else View.GONE
        if (::soundHapticPanel.isInitialized) {
            soundHapticPanel.visibility =
                if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.SOUND_HAPTIC) View.VISIBLE else View.GONE
        }
        if (::fontSizePanel.isInitialized) {
            fontSizePanel.visibility =
                if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.FONT_SIZE) View.VISIBLE else View.GONE
        }
        if (::modePanel.isInitialized) {
            modePanel.visibility =
                if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.MODE) View.VISIBLE else View.GONE
        }
        if (::languagePanel.isInitialized) {
            languagePanel.visibility =
                if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.LANGUAGE) View.VISIBLE else View.GONE
        }
        if (::translateLangPickerPanel.isInitialized) {
            translateLangPickerPanel.visibility =
                if (showTranslateLangPicker) View.VISIBLE else View.GONE
        }

        applyRootBackground()

        if (isResize) {
            showKeyboardPage(KeyboardPage.ABC)
            resizeOverlayHelper?.updateHeightBadge()
        }
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.EMOJI) {
            featurePanels.renderEmojiGrid()
        }
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.CLIPBOARD) {
            captureCurrentClipboard()
            featurePanels.renderClipboardList()
        }
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.SOUND_HAPTIC) {
            featurePanels.refreshSoundHapticState()
        }
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.FONT_SIZE) {
            featurePanels.refreshFontSizeState()
        }
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.MODE) {
            featurePanels.refreshModeState()
        }
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.LANGUAGE) {
            featurePanels.refreshLanguageState()
        }
        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.HUB_GRID) {
            featurePanels.refreshHubStates()
        }
        if (activeTopPanel == KeyboardFeaturePanels.PanelMode.AI_CHAT) {
            featurePanels.refreshAiState()
        }
        if (activeTopPanel == KeyboardFeaturePanels.PanelMode.NOTEBOOK) {
            featurePanels.refreshNotebookState()
        }
        if (activeTopPanel == KeyboardFeaturePanels.PanelMode.BROWSER) {
            featurePanels.refreshBrowserState()
        }
        updateToolbarIndicators()
        featurePanels.refreshInlineDisplays(inputTarget)
        refreshOverlayScratchBar()
    }

    override fun onCloseLowerPanel() {
        val prevLower = activeLowerPanel
        val returnToHub = lowerPanelReturnToHub && prevLower != KeyboardFeaturePanels.PanelMode.HUB_GRID
        lowerPanelReturnToHub = false
        activeLowerPanel = if (returnToHub) {
            KeyboardFeaturePanels.PanelMode.HUB_GRID
        } else {
            KeyboardFeaturePanels.PanelMode.NONE
        }
        if (prevLower == KeyboardFeaturePanels.PanelMode.FONT_SIZE) {
            themeSignature = KeyboardPrefs.getThemeSignature(context)
        }
        syncActivePanelField()
        if (!featurePanels.isInlineTarget(inputTarget) || activeTopPanel == KeyboardFeaturePanels.PanelMode.NONE) {
            inputTarget = defaultInputTargetForTopPanel(activeTopPanel)
        }
        applyPanelVisibility()
    }

    override fun onCompleteLowerPanelAction() {
        lowerPanelReturnToHub = false
        onCloseLowerPanel()
    }

    override fun onCloseTopPanel() {
        val prevTop = activeTopPanel
        if (prevTop == KeyboardFeaturePanels.PanelMode.NONE) {
            onCloseLowerPanel()
            return
        }
        activeTopPanel = KeyboardFeaturePanels.PanelMode.NONE
        if (prevTop == KeyboardFeaturePanels.PanelMode.AI_CHAT) {
            featurePanels.resetAiTransientState()
        } else if (prevTop == KeyboardFeaturePanels.PanelMode.TRANSLATE) {
            featurePanels.resetTranslateTransientState()
        } else if (prevTop == KeyboardFeaturePanels.PanelMode.BROWSER) {
            featurePanels.onBrowserPanelClosed()
        }
        syncActivePanelField()
        inputTarget = KeyboardFeaturePanels.InputTarget.HOST_APP
        applyPanelVisibility()
    }

    override fun onOpenPanel(mode: KeyboardFeaturePanels.PanelMode) {
        clearActiveTouches()
        hideKeyPopupImmediate()
        finishCurrentComposing()
        cachedEnWord = ""

        val prevTop = activeTopPanel
        val prevLower = activeLowerPanel
        if (prevLower == KeyboardFeaturePanels.PanelMode.FONT_SIZE && mode != KeyboardFeaturePanels.PanelMode.FONT_SIZE) {
            themeSignature = KeyboardPrefs.getThemeSignature(context)
        }

        if (mode == KeyboardFeaturePanels.PanelMode.NONE) {
            activeTopPanel = KeyboardFeaturePanels.PanelMode.NONE
            activeLowerPanel = KeyboardFeaturePanels.PanelMode.NONE
            lowerPanelReturnToHub = false
            if (prevTop == KeyboardFeaturePanels.PanelMode.AI_CHAT) featurePanels.resetAiTransientState()
            if (prevTop == KeyboardFeaturePanels.PanelMode.TRANSLATE) featurePanels.resetTranslateTransientState()
            if (prevTop == KeyboardFeaturePanels.PanelMode.BROWSER) featurePanels.onBrowserPanelClosed()
            inputTarget = KeyboardFeaturePanels.InputTarget.HOST_APP
        } else if (isTopPanelMode(mode)) {
            activeTopPanel = mode
            activeLowerPanel = KeyboardFeaturePanels.PanelMode.NONE
            lowerPanelReturnToHub = false
            if (prevTop == KeyboardFeaturePanels.PanelMode.AI_CHAT && mode != KeyboardFeaturePanels.PanelMode.AI_CHAT) {
                featurePanels.resetAiTransientState()
            }
            if (prevTop == KeyboardFeaturePanels.PanelMode.TRANSLATE && mode != KeyboardFeaturePanels.PanelMode.TRANSLATE) {
                featurePanels.resetTranslateTransientState()
            }
            if (prevTop == KeyboardFeaturePanels.PanelMode.BROWSER && mode != KeyboardFeaturePanels.PanelMode.BROWSER) {
                featurePanels.onBrowserPanelClosed()
            }
            if (mode == KeyboardFeaturePanels.PanelMode.TRANSLATE && prevTop != KeyboardFeaturePanels.PanelMode.TRANSLATE) {
                featurePanels.onTranslatePanelOpened()
            }
            if (mode == KeyboardFeaturePanels.PanelMode.BROWSER && prevTop != KeyboardFeaturePanels.PanelMode.BROWSER) {
                featurePanels.onBrowserPanelOpened()
            }
            inputTarget = defaultInputTargetForTopPanel(mode)
        } else {
            val keepTopOpen = activeTopPanel != KeyboardFeaturePanels.PanelMode.NONE &&
                (mode == KeyboardFeaturePanels.PanelMode.CLIPBOARD ||
                    mode == KeyboardFeaturePanels.PanelMode.EMOJI ||
                    mode == KeyboardFeaturePanels.PanelMode.TEXT_EDIT ||
                    mode == KeyboardFeaturePanels.PanelMode.LANGUAGE ||
                    mode == KeyboardFeaturePanels.PanelMode.HUB_GRID)
            if (!keepTopOpen && activeTopPanel != KeyboardFeaturePanels.PanelMode.NONE) {
                if (prevTop == KeyboardFeaturePanels.PanelMode.AI_CHAT) featurePanels.resetAiTransientState()
                if (prevTop == KeyboardFeaturePanels.PanelMode.TRANSLATE) featurePanels.resetTranslateTransientState()
                if (prevTop == KeyboardFeaturePanels.PanelMode.BROWSER) featurePanels.onBrowserPanelClosed()
                activeTopPanel = KeyboardFeaturePanels.PanelMode.NONE
            }
            if (mode == KeyboardFeaturePanels.PanelMode.HUB_GRID && prevLower != KeyboardFeaturePanels.PanelMode.HUB_GRID) {
                featurePanels.resetHubScroll()
            }
            lowerPanelReturnToHub = when {
                mode == KeyboardFeaturePanels.PanelMode.HUB_GRID -> false
                prevLower == KeyboardFeaturePanels.PanelMode.HUB_GRID -> true
                prevLower == KeyboardFeaturePanels.PanelMode.NONE -> false
                else -> lowerPanelReturnToHub
            }
            activeLowerPanel = mode
            inputTarget = if (keepTopOpen) {
                if (featurePanels.isInlineTarget(inputTarget)) inputTarget else defaultInputTargetForTopPanel(activeTopPanel)
            } else {
                KeyboardFeaturePanels.InputTarget.HOST_APP
            }
        }
        syncActivePanelField()
        applyPanelVisibility()
    }

    override fun getActiveTopPanel(): KeyboardFeaturePanels.PanelMode = activeTopPanel

    override fun getActiveLowerPanel(): KeyboardFeaturePanels.PanelMode = activeLowerPanel

    override fun onSetInputTarget(target: KeyboardFeaturePanels.InputTarget) {
        clearActiveTouches()
        finishCurrentComposing()
        cachedEnWord = ""
        inputTarget = target
        featurePanels.refreshInlineDisplays(inputTarget)
        refreshOverlayScratchBar()
    }

    override fun onToggleNumberRow() {
        showNumberRow = !showNumberRow
        KeyboardPrefs.setShowNumberRow(context, showNumberRow)
        rebuildAbcPage()
        updateToolbarIndicators()
    }

    override fun isShowNumberRow(): Boolean = showNumberRow

    override fun onToggleViEn() {
        onSetVietnameseMode(!isVietnameseMode)
    }

    override fun onSetVietnameseMode(enabled: Boolean) {
        if (isVietnameseMode == enabled) return
        finishCurrentComposing()
        cachedEnWord = ""
        isVietnameseMode = enabled
        KeyboardPrefs.setVietnameseEnabled(context, isVietnameseMode)
        updateToolbarIndicators()
        updateSuggestionsStrip()
    }

    override fun isVietnameseMode(): Boolean = isVietnameseMode

    override fun onOpenSettings() {
        onOpenDestination("settings")
    }

    override fun onOpenDestination(destination: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(MainActivity.EXTRA_DESTINATION, destination)
        }
        context.startActivity(intent)
    }

    private fun resolveCurrentHostWord(ic: InputConnection): String? {
        if (isVietnameseMode && !telexSession.isEmpty()) {
            return telexSession.currentText
        }
        if (!isVietnameseMode && cachedEnWord.isNotEmpty()) {
            return cachedEnWord
        }
        val before = ic.getTextBeforeCursor(24, 0)?.toString() ?: return null
        return findTrailingWord(before)
    }

    private fun refreshAutoCapitalizeState() {
        if (!KeyboardPrefs.isAutoCapitalize(context)) return
        if (inputTarget != KeyboardFeaturePanels.InputTarget.HOST_APP) return
        val ic = bridge.currentInputConnection() ?: return
        val before = runCatching { ic.getTextBeforeCursor(24, 0)?.toString() }.getOrNull() ?: ""
        val shouldCap = TypingIntelligenceEngine.shouldAutoCapitalize(before, bridge.currentEditorInfo())
        if (shouldCap != isShiftOn) {
            isShiftOn = shouldCap
            updateLetterKeyCases()
        }
    }

    private fun updateSuggestionsStrip() {
        if (!isInputViewBuilt) return
        val nextWordOn = KeyboardPrefs.isNextWordSuggestions(context)
        val emojiOn = KeyboardPrefs.isEmojiSuggestions(context)
        if ((!nextWordOn && !emojiOn) ||
            currentPage == KeyboardPage.NUMPAD ||
            TypingIntelligenceEngine.shouldSuppressSuggestions(bridge.currentEditorInfo()) ||
            bridge.isOverlayMode && inputTarget == KeyboardFeaturePanels.InputTarget.HOST_APP
        ) {
            activeSuggestions = emptyList()
            updateToolbarCenterMode()
            return
        }

        val ic = bridge.currentInputConnection()
        val curWord = when {
            inputTarget != KeyboardFeaturePanels.InputTarget.HOST_APP -> ""
            isVietnameseMode && !telexSession.isEmpty() -> telexSession.currentText
            !isVietnameseMode && cachedEnWord.isNotEmpty() -> cachedEnWord
            justCommittedSeparator -> ""
            ic != null -> {
                val before = runCatching { ic.getTextBeforeCursor(24, 0)?.toString() }.getOrNull() ?: ""
                findTrailingWord(before) ?: ""
            }
            else -> ""
        }

        val prevWord = if (curWord.isNotEmpty()) {
            ""
        } else {
            lastCommittedPrevWord.ifEmpty {
                if (justCommittedSeparator) {
                    ""
                } else {
                    val beforeTrim = ic?.let {
                        runCatching { it.getTextBeforeCursor(32, 0)?.toString()?.trimEnd() }.getOrNull()
                    } ?: ""
                    findTrailingWord(beforeTrim) ?: ""
                }
            }
        }

        activeSuggestions = TypingIntelligenceEngine.predictSuggestions(
            currentWord = curWord,
            previousWord = prevWord,
            isVietnamese = isVietnameseMode,
            nextWordEnabled = nextWordOn,
            emojiEnabled = emojiOn
        )
        renderSuggestionChips()
        updateToolbarCenterMode()
    }

    private fun renderSuggestionChips() {
        if (!::suggestionChipsRow.isInitialized || suggestionSlotViews.size < 3) return
        val items = activeSuggestions
        val count = items.size.coerceAtMost(3)
        for (i in 0 until 3) {
            val tv = suggestionSlotViews[i]
            if (i < count) {
                val chip = items[i]
                tv.text = chip.text
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (chip.isEmoji) 17f else 15.5f)
                if (tv.visibility != View.VISIBLE) tv.visibility = View.VISIBLE
            } else if (tv.visibility != View.GONE) {
                tv.visibility = View.GONE
            }
            if (i > 0 && i - 1 < suggestionDividerViews.size) {
                val div = suggestionDividerViews[i - 1]
                val divVis = if (i < count) View.VISIBLE else View.GONE
                if (div.visibility != divVis) div.visibility = divVis
            }
        }
    }

    private fun applySuggestionChip(chip: TypingIntelligenceEngine.SuggestionChip, anchorView: View? = null) {
        KeyboardFeedbackManager.playKeyFeedback(context, anchorView)
        if (chip.isEmoji) {
            KeyboardPrefs.recordRecentEmoji(context, chip.text)
            commitTextRouted(chip.text)
            return
        }

        val ic = bridge.currentInputConnection() ?: return
        val curWord = resolveCurrentHostWord(ic)
        finishHostComposing()
        cachedEnWord = ""

        if (!curWord.isNullOrEmpty()) {
            val before = runCatching { ic.getTextBeforeCursor(curWord.length + 2, 0)?.toString() }.getOrNull() ?: ""
            ic.beginBatchEdit()
            if (before.endsWith(curWord)) {
                ic.deleteSurroundingText(curWord.length, 0)
            }
            ic.commitText(chip.text + " ", 1)
            ic.endBatchEdit()
        } else {
            val before = runCatching { ic.getTextBeforeCursor(2, 0)?.toString() }.getOrNull() ?: ""
            val needsSpace = before.isNotEmpty() && !before.last().isWhitespace()
            val prefix = if (needsSpace) " " else ""
            ic.commitText(prefix + chip.text + " ", 1)
        }
        lastCommittedPrevWord = chip.text.split(" ").lastOrNull() ?: chip.text
        justCommittedSeparator = true
        justEndedSentencePunct = false
        suggestionsDismissedForToken = false
        refreshAutoCapitalizeState()
        updateSuggestionsStrip()
    }

    private fun updateToolbarCenterMode() {
        if (!::toolbarSlotsRow.isInitialized || !::suggestionStripRow.isInitialized) return

        val panelTitle = panelToolbarTitle(activeLowerPanel)
        if (panelTitle != null) {
            suggestionStripRow.animate().cancel()
            toolbarSlotsRow.animate().cancel()
            suggestionStripRow.visibility = View.GONE
            suggestionStripRow.alpha = 1f
            toolbarSlotsRow.visibility = View.GONE
            toolbarSlotsRow.alpha = 1f
            if (::toolbarPanelTitleView.isInitialized) {
                toolbarPanelTitleView.text = panelTitle
                toolbarPanelTitleView.visibility = View.VISIBLE
            }
            if (::btnRightQuickPin.isInitialized) {
                btnRightQuickPin.visibility = View.GONE
            }
            lastSuggestionStripShown = null
            return
        }

        if (::toolbarPanelTitleView.isInitialized) {
            toolbarPanelTitleView.visibility = View.GONE
        }
        if (::btnRightQuickPin.isInitialized) {
            btnRightQuickPin.visibility = View.VISIBLE
        }

        val showSuggestions = activeTopPanel == KeyboardFeaturePanels.PanelMode.NONE &&
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.NONE &&
            (KeyboardPrefs.isNextWordSuggestions(context) || KeyboardPrefs.isEmojiSuggestions(context)) &&
            !suggestionsDismissedForToken &&
            activeSuggestions.isNotEmpty()

        val prev = lastSuggestionStripShown
        lastSuggestionStripShown = showSuggestions
        if (prev == showSuggestions &&
            (suggestionStripRow.visibility == View.VISIBLE) == showSuggestions
        ) {
            return
        }

        suggestionStripRow.animate().cancel()
        toolbarSlotsRow.animate().cancel()

        if (showSuggestions) {
            toolbarSlotsRow.visibility = View.GONE
            toolbarSlotsRow.alpha = 1f
            suggestionStripRow.visibility = View.VISIBLE
            if (prev == false) {
                suggestionStripRow.alpha = 0f
                suggestionStripRow.animate().alpha(1f).setDuration(70L).start()
            } else {
                suggestionStripRow.alpha = 1f
            }
        } else {
            suggestionStripRow.visibility = View.GONE
            suggestionStripRow.alpha = 1f
            toolbarSlotsRow.visibility = View.VISIBLE
            if (prev == true) {
                toolbarSlotsRow.alpha = 0f
                toolbarSlotsRow.animate().alpha(1f).setDuration(70L).start()
            } else {
                toolbarSlotsRow.alpha = 1f
            }
        }
    }

    override fun onCommitToHost(text: String) {
        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            inlineBuffer.finishComposing()
            inlineBuffer.appendLiteral(text)
            refreshActiveBufferDisplay()
            return
        }
        finishHostComposing()
        cachedEnWord = ""
        justEndedSentencePunct = false
        bridge.currentInputConnection()?.commitText(text, 1)
        justCommittedSeparator = true
    }

    override fun onCommitEmoji(emoji: String) {
        commitTextRouted(emoji)
    }

    override fun onBackspaceAction() {
        performBackspace()
    }

    override fun onReplaceHostText(text: String) {
        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            inlineBuffer.clear()
            if (text.isNotEmpty()) inlineBuffer.appendLiteral(text)
            refreshActiveBufferDisplay()
            return
        }
        val ic = bridge.currentInputConnection() ?: return
        finishHostComposing()
        try {
            val before = ic.getTextBeforeCursor(4000, 0)?.toString() ?: ""
            val selected = ic.getSelectedText(0)?.toString() ?: ""
            val after = ic.getTextAfterCursor(4000, 0)?.toString() ?: ""
            ic.beginBatchEdit()
            if (selected.isNotEmpty()) ic.commitText("", 1)
            if (before.isNotEmpty() || after.isNotEmpty()) {
                ic.deleteSurroundingText(before.length, after.length)
            }
            if (text.isNotEmpty()) ic.commitText(text, 1)
            ic.endBatchEdit()
            cachedEnWord = ""
            justEndedSentencePunct = false
            justCommittedSeparator = false
        } catch (_: Throwable) {
        }
    }

    override fun onReadHostText(): String {
        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            inlineBuffer.finishComposing()
            return inlineBuffer.fullText()
        }
        val ic = bridge.currentInputConnection() ?: return ""
        finishHostComposing()
        return try {
            val before = ic.getTextBeforeCursor(4000, 0)?.toString() ?: ""
            val selected = ic.getSelectedText(0)?.toString() ?: ""
            val after = ic.getTextAfterCursor(4000, 0)?.toString() ?: ""
            before + selected + after
        } catch (_: Throwable) {
            ""
        }
    }

    override fun onReadAndClearHostText(): String {
        val text = onReadHostText()
        if (text.isNotEmpty()) {
            onReplaceHostText("")
        }
        return text
    }

    override fun onSendKeyEvent(keyCode: Int) {
        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> inlineBuffer.moveCursorBy(-1)
                KeyEvent.KEYCODE_DPAD_RIGHT -> inlineBuffer.moveCursorBy(1)
                KeyEvent.KEYCODE_DPAD_UP -> inlineBuffer.moveCursorVertical(-1)
                KeyEvent.KEYCODE_DPAD_DOWN -> inlineBuffer.moveCursorVertical(1)
                KeyEvent.KEYCODE_MOVE_HOME -> inlineBuffer.moveCursorHome()
                KeyEvent.KEYCODE_MOVE_END -> inlineBuffer.moveCursorEnd()
                KeyEvent.KEYCODE_DEL -> inlineBuffer.backspace(isVietnameseMode)
                KeyEvent.KEYCODE_ENTER -> if (featurePanels.isInlineTarget(inputTarget)) {
                    featurePanels.handleInlineEnter(inputTarget)
                    return
                } else {
                    inlineBuffer.appendLiteral("\n")
                }
            }
            refreshActiveBufferDisplay()
            return
        }
        finishHostComposing()
        cachedEnWord = ""
        justEndedSentencePunct = false
        justCommittedSeparator = false
        bridge.sendDownUpKey(keyCode)
    }

    override fun onContextMenuAction(actionId: Int) {
        val inlineBuffer = activeInlineOrScratchBuffer()
        if (inlineBuffer != null) {
            when (actionId) {
                android.R.id.copy -> {
                    inlineBuffer.finishComposing()
                    val t = inlineBuffer.fullText()
                    if (t.isNotEmpty()) copyTextToClipboard(t, showToast = true)
                }
                android.R.id.cut -> {
                    inlineBuffer.finishComposing()
                    val t = inlineBuffer.fullText()
                    if (t.isNotEmpty()) {
                        copyTextToClipboard(t, showToast = true)
                        inlineBuffer.clear()
                        refreshActiveBufferDisplay()
                    }
                }
                android.R.id.paste -> {
                    val clipText = try {
                        clipboardManager.primaryClip?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(context)?.toString()
                    } catch (_: Throwable) {
                        null
                    }
                    if (!clipText.isNullOrEmpty()) {
                        inlineBuffer.appendLiteral(clipText)
                        refreshActiveBufferDisplay()
                    }
                }
            }
            return
        }
        finishHostComposing()
        cachedEnWord = ""
        justEndedSentencePunct = false
        justCommittedSeparator = false
        bridge.currentInputConnection()?.performContextMenuAction(actionId)
    }

    override fun onStartFeatureDrag(
        featureId: String,
        fromToolbarIndex: Int,
        rawX: Float,
        rawY: Float,
        sourceView: View
    ) {
        dragController?.startDrag(featureId, fromToolbarIndex, rawX, rawY, sourceView)
    }

    override fun onUpdateFeatureDrag(rawX: Float, rawY: Float) {
        dragController?.updateDrag(rawX, rawY)
    }

    override fun onEndFeatureDrag(rawX: Float, rawY: Float) {
        dragController?.endDrag(rawX, rawY)
    }

    override fun onCancelFeatureDrag() {
        dragController?.cancelDrag()
    }

    override fun onUpdateLiveTranslationComposing(text: String) {
        val ic = bridge.currentInputConnection() ?: return
        finishHostComposing()
        try {
            pendingComposingUpdates++
            if (text.isEmpty()) {
                ic.setComposingText("", 1)
                ic.finishComposingText()
            } else {
                ic.setComposingText(text, 1)
            }
        } catch (_: Throwable) {
        }
    }

    override fun onCommitLiveTranslation(text: String) {
        val ic = bridge.currentInputConnection()
        if (ic == null) {
            if (text.isNotEmpty()) {
                copyTextToClipboard(text, showToast = false)
                Toast.makeText(context, "Đã dịch & chép: $text", Toast.LENGTH_SHORT).show()
            }
            return
        }
        finishHostComposing()
        try {
            pendingComposingUpdates++
            ic.beginBatchEdit()
            ic.setComposingText(text, 1)
            ic.finishComposingText()
            ic.endBatchEdit()
            cachedEnWord = ""
            justCommittedSeparator = true
        } catch (_: Throwable) {
        }
    }

    override fun onFinishLiveTranslationComposing() {
        try {
            pendingComposingUpdates++
            bridge.currentInputConnection()?.finishComposingText()
        } catch (_: Throwable) {
        }
    }

    override fun onTranslateLangPickerVisibilityChanged(open: Boolean) {
        applyPanelVisibility()
    }

    override fun onFontSizeChanged(sp: Int) {
        keyFontSizeSp = sp.coerceIn(KeyboardPrefs.MIN_FONT_SIZE_SP, KeyboardPrefs.MAX_FONT_SIZE_SP)
        for ((tv, baseDelta) in fontSizeResizableKeys) {
            val scaled = (keyFontSizeSp + baseDelta).coerceIn(12f, 25f)
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, scaled)
        }
    }

    override fun onKeyboardModeChanged(mode: String) {
        val prevSplit = keyboardMode == KeyboardPrefs.MODE_SPLIT
        val nextSplit = mode == KeyboardPrefs.MODE_SPLIT
        if (KeyboardPrefs.getKeyboardMode(context) != mode) {
            KeyboardPrefs.setKeyboardMode(context, mode)
        }
        keyboardMode = mode
        oneHandedSide = KeyboardPrefs.getOneHandedSide(context)
        if (prevSplit != nextSplit) {
            rebuildAbcPage()
        }
        applyKeyboardModeVisuals()
        applyKeyboardGeometry()
        applyRootBackground()
        updateToolbarIndicators()
        featurePanels.refreshModeState()
    }

    override fun onTogglePinKeyboard() {
        val nextPinned = !KeyboardPrefs.isKeyboardPinned(context)
        if (nextPinned) {
            KeyboardPrefs.setKeyboardPinned(context, true)
            KeyboardQuickTileService.requestTileUpdate(context)
            Toast.makeText(
                context,
                "Đã ghim bàn phím — sẽ luôn hiện trên màn hình cho tới khi bỏ ghim",
                Toast.LENGTH_SHORT
            ).show()
            if (!bridge.isOverlayMode &&
                bridge.currentEditorInfo()?.packageName == context.packageName &&
                QuickShowImeActivity.isHostActive()
            ) {
                QuickShowImeActivity.handoffToMessengerAfterPin()
            }
        } else {
            KeyboardService.cancelPendingPinnedShow()
            PinnedKeyboardOverlayService.hideOverlay(context)
            Toast.makeText(context, "Đã bỏ ghim bàn phím", Toast.LENGTH_SHORT).show()
        }
        updateToolbarIndicators()
        if (::featurePanels.isInitialized) {
            featurePanels.refreshHubStates()
        }
    }

    override fun isKeyboardPinned(): Boolean = KeyboardPrefs.isKeyboardPinned(context)

    override fun onDismissKeyboardForScreenTool() {
        resetToDefaultDeckState()
        bridge.hideKeyboardForScreenTool()
    }

    override fun onSetPanelDragSession(isDragging: Boolean, maxPanelHeightPx: Int) {
        if (!::topPanelSlot.isInitialized) return
        val lp = topPanelSlot.layoutParams ?: return
        if (isDragging) {
            val activeChild = when (activeTopPanel) {
                KeyboardFeaturePanels.PanelMode.AI_CHAT -> if (::aiPanel.isInitialized) aiPanel else null
                KeyboardFeaturePanels.PanelMode.NOTEBOOK -> if (::notebookPanel.isInitialized) notebookPanel else null
                KeyboardFeaturePanels.PanelMode.BROWSER -> if (::browserPanel.isInitialized) browserPanel else null
                else -> null
            }
            val currentH = activeChild?.height ?: topPanelSlot.height
            val targetH = maxPanelHeightPx.coerceAtLeast(currentH)
            dragRestingTopOffsetPx = (targetH - currentH).coerceAtLeast(0)
            isPanelDragSession = true
            if (lp.height != targetH) {
                lp.height = targetH
                topPanelSlot.layoutParams = lp
            }
        } else {
            isPanelDragSession = false
            dragRestingTopOffsetPx = 0
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                topPanelSlot.layoutParams = lp
            }
        }
    }

    fun applyComputeInsets(outInsets: InputMethodService.Insets) {
        if (!::rootContainer.isInitialized) return
        if (isPanelDragSession && ::topPanelSlot.isInitialized) {
            val activeChild = when (activeTopPanel) {
                KeyboardFeaturePanels.PanelMode.AI_CHAT -> if (::aiPanel.isInitialized) aiPanel else null
                KeyboardFeaturePanels.PanelMode.NOTEBOOK -> if (::notebookPanel.isInitialized) notebookPanel else null
                KeyboardFeaturePanels.PanelMode.BROWSER -> if (::browserPanel.isInitialized) browserPanel else null
                else -> null
            } ?: return

            val rootTopInWindow = outInsets.visibleTopInsets
            val childHeight = activeChild.height.coerceAtLeast(1)
            val visualOffsetInRoot = (topPanelSlot.top + (topPanelSlot.height - childHeight))
                .coerceIn(0, rootContainer.height.coerceAtLeast(0))
            val visualTopInWindow = rootTopInWindow + visualOffsetInRoot

            outInsets.contentTopInsets = rootTopInWindow + dragRestingTopOffsetPx
            outInsets.visibleTopInsets = visualTopInWindow
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.set(
                0,
                visualTopInWindow,
                rootContainer.width.coerceAtLeast(1),
                rootTopInWindow + rootContainer.height.coerceAtLeast(1)
            )
            return
        }

        if (activeLowerPanel == KeyboardFeaturePanels.PanelMode.RESIZE && ::keyboardBodyStack.isInitialized && rootContainer.width > 0) {
            val rootTopInWindow = outInsets.visibleTopInsets
            val stackTop = rootTopInWindow + keyboardBodyHostRow.top.coerceAtLeast(0) + keyboardBodyStack.top.coerceAtLeast(0)
            outInsets.contentTopInsets = stackTop
            outInsets.visibleTopInsets = stackTop
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
            if (isResizeDragActive) {
                outInsets.touchableRegion.set(
                    0,
                    rootTopInWindow,
                    rootContainer.width.coerceAtLeast(1),
                    rootTopInWindow + rootContainer.height.coerceAtLeast(1)
                )
            } else {
                outInsets.touchableRegion.set(
                    keyboardBodyStack.left.coerceAtLeast(0),
                    stackTop,
                    keyboardBodyStack.right.coerceAtLeast(1),
                    rootTopInWindow + keyboardBodyHostRow.top.coerceAtLeast(0) + keyboardBodyStack.bottom.coerceAtLeast(1)
                )
            }
            return
        }

        val effectiveFloating = keyboardMode == KeyboardPrefs.MODE_FLOATING ||
            bottomOffsetDp > 0 || leftInsetDp > 0 || rightInsetDp > 0
        if (effectiveFloating && ::keyboardBodyStack.isInitialized && rootContainer.width > 0) {
            val rootTopInWindow = outInsets.visibleTopInsets
            val stackTop = keyboardBodyHostRow.top.coerceAtLeast(0) + keyboardBodyStack.top.coerceAtLeast(0)
            val topEdge = if (activeTopPanel != KeyboardFeaturePanels.PanelMode.NONE &&
                ::topPanelSlot.isInitialized && topPanelSlot.height > 0
            ) {
                topPanelSlot.top
            } else {
                stackTop
            }
            outInsets.contentTopInsets = rootTopInWindow + stackTop
            outInsets.visibleTopInsets = rootTopInWindow + topEdge.coerceAtLeast(0)
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.set(
                keyboardBodyStack.left.coerceAtLeast(0),
                rootTopInWindow + topEdge.coerceAtLeast(0),
                keyboardBodyStack.right.coerceAtLeast(1),
                rootTopInWindow + keyboardBodyHostRow.top.coerceAtLeast(0) + keyboardBodyStack.bottom.coerceAtLeast(1)
            )
        }
    }

    internal fun applyResizeVisualTransform(
        startGeom: KeyboardResizeOverlay.Geometry,
        previewGeom: KeyboardResizeOverlay.Geometry
    ) {
        if (!::keyboardBodyStack.isInitialized) return
        val baseW = resizeBaseWidthPx.takeIf { it > 0 } ?: keyboardBodyStack.width.coerceAtLeast(dp(180))
        val baseH = resizeBaseHeightPx.takeIf { it > 0 } ?: keyboardBodyStack.height.coerceAtLeast(dp(160))
        val parentW = (if (::keyboardBodyHostRow.isInitialized && keyboardBodyHostRow.width > 0) keyboardBodyHostRow.width else mainKeyboardColumn.width)
            .takeIf { it > 0 }
            ?: (baseW + dp(startGeom.leftInsetDp) + dp(startGeom.rightInsetDp))
        val targetW = (parentW - dp(previewGeom.leftInsetDp) - dp(previewGeom.rightInsetDp)).coerceAtLeast(dp(160))
        val toolbarH = if (::toolbarContainer.isInitialized && toolbarContainer.height > 0) toolbarContainer.height else dp(44)
        val targetH = toolbarH + computeDeckHeightPx(previewGeom.heightDp)

        val sx = (targetW.toFloat() / baseW.toFloat()).coerceIn(0.45f, 1.5f)
        val sy = (targetH.toFloat() / baseH.toFloat()).coerceIn(0.55f, 1.6f)

        keyboardBodyStack.pivotX = 0f
        keyboardBodyStack.pivotY = baseH.toFloat()
        keyboardBodyStack.scaleX = sx
        keyboardBodyStack.scaleY = sy
        keyboardBodyStack.translationX = dp(previewGeom.leftInsetDp - startGeom.leftInsetDp).toFloat()
        keyboardBodyStack.translationY = -dp(previewGeom.bottomOffsetDp - startGeom.bottomOffsetDp).toFloat()
        resizeOverlayHelper?.applyVisualScaleCompensation(sx, sy)
    }

    internal fun resetResizeVisualTransform() {
        if (!::keyboardBodyStack.isInitialized) return
        keyboardBodyStack.scaleX = 1f
        keyboardBodyStack.scaleY = 1f
        keyboardBodyStack.translationX = 0f
        keyboardBodyStack.translationY = 0f
        resizeOverlayHelper?.applyVisualScaleCompensation(1f, 1f)
    }

    private fun captureCurrentClipboard() {
        if (isDestroyed || !::clipboardManager.isInitialized || !::clipboardStore.isInitialized) return
        try {
            if (!clipboardManager.hasPrimaryClip()) return
            val clip = clipboardManager.primaryClip ?: return
            if (clip.itemCount <= 0) return
            val text = clip.getItemAt(0).coerceToText(context)?.toString() ?: return
            if (clipboardStore.add(text) && activeLowerPanel == KeyboardFeaturePanels.PanelMode.CLIPBOARD && ::featurePanels.isInitialized) {
                featurePanels.renderClipboardList()
            }
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------------------
    // Layout & Mode Helpers
    // ------------------------------------------------------------------------

    private fun buildOneHandedGutter(isLeftGutter: Boolean): LinearLayout {
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(12), dp(6), dp(12))
        }
        val btnRestore = Button(context).apply {
            text = "⤢"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            background = GboardStyle.circleState(palette.bgTile, palette.bgTilePressed, palette.borderSubtle, dp(1))
            minHeight = dp(42)
            minimumHeight = dp(42)
            minWidth = dp(42)
            minimumWidth = dp(42)
            setPadding(0, 0, 0, 0)
            contentDescription = "Khôi phục bàn phím đầy đủ"
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                KeyboardPrefs.setKeyboardMode(context, KeyboardPrefs.MODE_STANDARD)
                onKeyboardModeChanged(KeyboardPrefs.MODE_STANDARD)
            }
        }
        val btnFlip = Button(context).apply {
            text = if (isLeftGutter) "◀" else "▶"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = GboardStyle.circleState(palette.bgTile, palette.bgTilePressed, palette.borderSubtle, dp(1))
            minHeight = dp(42)
            minimumHeight = dp(42)
            minWidth = dp(42)
            minimumWidth = dp(42)
            setPadding(0, 0, 0, 0)
            contentDescription = if (isLeftGutter) "Chuyển sang tay trái" else "Chuyển sang tay phải"
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                val targetSide = if (isLeftGutter) "left" else "right"
                KeyboardPrefs.setOneHandedSide(context, targetSide)
                onKeyboardModeChanged(KeyboardPrefs.MODE_ONE_HANDED)
            }
        }
        col.addView(btnRestore, LinearLayout.LayoutParams(dp(42), dp(42)).apply { bottomMargin = dp(12) })
        col.addView(btnFlip, LinearLayout.LayoutParams(dp(42), dp(42)))
        return col
    }

    private fun buildFloatingHandleBar(): LinearLayout {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(2), dp(12), dp(6))
        }
        val gripWrap = FrameLayout(context).apply {
            contentDescription = "Kéo để di chuyển bàn phím nổi"
        }
        gripWrap.addView(View(context).apply {
            background = GboardStyle.rounded(palette.textSecondary, dp(2))
        }, FrameLayout.LayoutParams(dp(44), dp(4), Gravity.CENTER))

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        var downRawX = 0f
        var downRawY = 0f
        var startBottomDp = 0
        var startShiftX = 0f
        var dragging = false
        gripWrap.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startBottomDp = bottomOffsetDp
                    startShiftX = keyboardBodyStack.translationX
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downRawX
                    val dy = downRawY - ev.rawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
                        val maxShift = dp(24).toFloat()
                        keyboardBodyStack.translationX = (startShiftX + dx).coerceIn(-maxShift, maxShift)
                        bottomOffsetDp = (startBottomDp + (dy / density).toInt()).coerceIn(12, KeyboardPrefs.MAX_BOTTOM_OFFSET_DP)
                        applyKeyboardGeometry()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        KeyboardPrefs.setKeyboardBottomOffsetDp(context, bottomOffsetDp)
                    }
                    dragging = false
                    true
                }
                else -> false
            }
        }

        val btnDock = Button(context).apply {
            text = "⤓"
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = GboardStyle.circleState(Color.TRANSPARENT, palette.bgTilePressed)
            stateListAnimator = null
            elevation = 0f
            minHeight = dp(28)
            minimumHeight = dp(28)
            minWidth = dp(28)
            minimumWidth = dp(28)
            setPadding(0, 0, 0, 0)
            contentDescription = "Gắn lại bàn phím tiêu chuẩn"
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                KeyboardPrefs.setKeyboardMode(context, KeyboardPrefs.MODE_STANDARD)
                onKeyboardModeChanged(KeyboardPrefs.MODE_STANDARD)
            }
        }
        bar.addView(View(context), LinearLayout.LayoutParams(dp(28), dp(28)))
        bar.addView(gripWrap, LinearLayout.LayoutParams(0, dp(24), 1f))
        bar.addView(btnDock, LinearLayout.LayoutParams(dp(28), dp(28)))
        return bar
    }

    private fun applyKeyboardModeVisuals() {
        val isOneHanded = keyboardMode == KeyboardPrefs.MODE_ONE_HANDED
        val isFloating = keyboardMode == KeyboardPrefs.MODE_FLOATING
        if (::oneHandedLeftGutter.isInitialized && ::oneHandedRightGutter.isInitialized) {
            oneHandedLeftGutter.visibility = if (isOneHanded && oneHandedSide == "right") View.VISIBLE else View.GONE
            oneHandedRightGutter.visibility = if (isOneHanded && oneHandedSide == "left") View.VISIBLE else View.GONE
        }
        if (::floatingHandleBar.isInitialized) {
            floatingHandleBar.visibility = if (isFloating) View.VISIBLE else View.GONE
        }
        if (!isFloating && ::keyboardBodyStack.isInitialized) {
            keyboardBodyStack.translationX = 0f
        }
    }

    private fun applyKeyboardGeometry() {
        if (!::mainKeyboardColumn.isInitialized || !::keyboardBodyStack.isInitialized) return
        val isFloating = keyboardMode == KeyboardPrefs.MODE_FLOATING
        val effectiveBottomDp = if (isFloating) bottomOffsetDp.coerceAtLeast(32) else bottomOffsetDp
        val effectiveLeftDp = if (isFloating) leftInsetDp.coerceAtLeast(16) else leftInsetDp
        val effectiveRightDp = if (isFloating) rightInsetDp.coerceAtLeast(16) else rightInsetDp

        val bottomPadPx = navBottomInsetPx + dp(effectiveBottomDp)
        if (mainKeyboardColumn.paddingBottom != bottomPadPx) {
            mainKeyboardColumn.setPadding(0, 0, 0, bottomPadPx)
        }
        val lp = keyboardBodyStack.layoutParams as? LinearLayout.LayoutParams ?: return
        val leftPx = dp(effectiveLeftDp)
        val rightPx = dp(effectiveRightDp)
        if (lp.leftMargin != leftPx || lp.rightMargin != rightPx) {
            lp.leftMargin = leftPx
            lp.rightMargin = rightPx
            keyboardBodyStack.layoutParams = lp
        }
        applyRootBackground()
    }

    private fun applyRootBackground() {
        if (!::rootContainer.isInitialized) return
        val isFloatingOrInset = keyboardMode == KeyboardPrefs.MODE_FLOATING ||
            bottomOffsetDp > 0 || leftInsetDp > 0 || rightInsetDp > 0
        val hasSideFrame = keyboardMode == KeyboardPrefs.MODE_FLOATING ||
            keyboardMode == KeyboardPrefs.MODE_ONE_HANDED ||
            leftInsetDp > 0 || rightInsetDp > 0
        val useStackBg = isFloatingOrInset ||
            keyboardMode == KeyboardPrefs.MODE_ONE_HANDED ||
            activeLowerPanel == KeyboardFeaturePanels.PanelMode.RESIZE
        val bgKey = "$useStackBg|$hasSideFrame|${palette.bgCanvas}|${palette.borderSubtle}|${cachedBgScrimDrawable != null}"
        if (lastRootBgKey == bgKey && rootContainer.background != null) {
            return
        }
        lastRootBgKey = bgKey
        val bgDrawable = cachedBgScrimDrawable
        if (useStackBg) {
            rootContainer.setBackgroundColor(Color.TRANSPARENT)
            if (::keyboardBodyStack.isInitialized) {
                keyboardBodyStack.background = when {
                    bgDrawable != null -> bgDrawable
                    hasSideFrame -> cachedFloatingBgDrawable
                        ?: GboardStyle.rounded(palette.bgCanvas, 0, palette.borderSubtle, dp(1)).also {
                            cachedFloatingBgDrawable = it
                        }
                    else -> ColorDrawable(palette.bgCanvas)
                }
            }
        } else {
            if (bgDrawable != null) {
                rootContainer.background = bgDrawable
            } else {
                rootContainer.setBackgroundColor(palette.bgCanvas)
            }
            if (::keyboardBodyStack.isInitialized) {
                keyboardBodyStack.background = null
            }
        }
    }

    private fun createPageContainer(): LinearLayout {
        return TouchDispatchLinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(4), dp(4), dp(4), dp(20))
        }
    }

    private class CenterCropScrimDrawable(
        private val bitmap: Bitmap,
        private val darkScrimAlpha: Int
    ) : Drawable() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val srcRect = Rect()
        private val dstRectF = RectF()
        private val scrimColor = Color.argb(darkScrimAlpha, 0, 0, 0)

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty || bitmap.isRecycled) return
            val vw = b.width().toFloat()
            val vh = b.height().toFloat()
            val bw = bitmap.width.toFloat()
            val bh = bitmap.height.toFloat()
            if (bw <= 0f || bh <= 0f) return

            val viewRatio = vw / vh
            val bmpRatio = bw / bh
            if (bmpRatio > viewRatio) {
                val cropW = bh * viewRatio
                val left = ((bw - cropW) / 2f).toInt()
                srcRect.set(left, 0, (left + cropW).toInt().coerceAtMost(bitmap.width), bitmap.height)
            } else {
                val cropH = bw / viewRatio
                val top = ((bh - cropH) / 2f).toInt()
                srcRect.set(0, top, bitmap.width, (top + cropH).toInt().coerceAtMost(bitmap.height))
            }
            dstRectF.set(b)
            canvas.drawBitmap(bitmap, srcRect, dstRectF, paint)
            canvas.drawColor(scrimColor)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }

    private fun createRowLayout(): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
    }

    private fun rowParams(bottomMarginDp: Int = 6): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(bottomMarginDp)
        }
    }

    private fun weightedRowParams(bottomMarginDp: Int = 6): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply {
            bottomMargin = dp(bottomMarginDp)
        }
    }

    private fun keyParams(weight: Float, heightPx: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, heightPx, weight).apply {
            marginStart = dp(2)
            marginEnd = dp(2)
        }
    }

    private fun registerResizable(view: View, factor: Float) {
        resizableAbcKeyTargets.add(view to factor)
    }

    private fun dp(value: Int): Int = GboardStyle.dp(context, value)
}
