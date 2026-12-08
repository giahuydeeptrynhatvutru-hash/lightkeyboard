package com.example

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class KeyboardFeaturePanels(
    private val context: Context,
    private val clipboardStore: ClipboardStore,
    private val host: HostCallbacks
) {

    enum class PanelMode {
        NONE,
        HUB_GRID,
        CLIPBOARD,
        TEXT_EDIT,
        SOUND_HAPTIC,
        FONT_SIZE,
        MODE,
        LANGUAGE,
        RESIZE,
        TRANSLATE,
        AI_CHAT,
        NOTEBOOK,
        BROWSER,
        EMOJI
    }

    enum class InputTarget {
        HOST_APP,
        INLINE_TRANSLATE,
        INLINE_AI,
        INLINE_AI_INSTRUCTIONS,
        INLINE_AI_RENAME,
        INLINE_NOTEBOOK,
        INLINE_BROWSER,
        INLINE_BROWSER_WEB
    }

    data class FeatureDescriptor(
        val id: String,
        val hubLabel: String,
        val toolbarLabel: String,
        val iconType: GboardIcons.Type,
        val isPillOnToolbar: Boolean = false
    )

    companion object {
        val ALL_FEATURES: List<FeatureDescriptor> = listOf(
            FeatureDescriptor("theme", "Chủ đề", "Chủ đề", GboardIcons.Type.THEME),
            FeatureDescriptor("font", "Nét chữ", "Nét chữ", GboardIcons.Type.FONT),
            FeatureDescriptor("clipboard", "Bảng nhớ tạm", "Ghim", GboardIcons.Type.CLIPBOARD),
            FeatureDescriptor("touch_copy", "Chạm để chép", "Chạm chép", GboardIcons.Type.TOUCH_COPY),
            FeatureDescriptor("text_edit", "Chỉnh sửa văn bản", "Sửa", GboardIcons.Type.TEXT_EDIT),
            FeatureDescriptor("mode", "Chế độ", "Chế độ", GboardIcons.Type.KEYBOARD),
            FeatureDescriptor("pin_keyboard", "Ghim bàn phím", "Ghim phím", GboardIcons.Type.PIN),
            FeatureDescriptor("vi_en", "Ngôn ngữ", "Ngôn ngữ", GboardIcons.Type.LANGUAGE),
            FeatureDescriptor("number_row", "Hàng số", "Số", GboardIcons.Type.NUMBER_ROW),
            FeatureDescriptor("sound_haptic", "Âm thanh & Rung", "Âm thanh", GboardIcons.Type.SOUND_HAPTIC),
            FeatureDescriptor("emoji", "Emoji", "Emoji", GboardIcons.Type.EMOJI),
            FeatureDescriptor("resize", "Kích cỡ", "Cỡ", GboardIcons.Type.RESIZE),
            FeatureDescriptor("font_size", "Cỡ chữ", "Cỡ chữ", GboardIcons.Type.FONT_SIZE),
            FeatureDescriptor("translate", "Dịch", "Dịch", GboardIcons.Type.TRANSLATE, isPillOnToolbar = true),
            FeatureDescriptor("ai", "Gemini", "Gemini", GboardIcons.Type.AI_SPARK, isPillOnToolbar = true),
            FeatureDescriptor("notebook", "NotebookLM", "NotebookLM", GboardIcons.Type.NOTEBOOK, isPillOnToolbar = true),
            FeatureDescriptor("browser", "Trình duyệt", "Trình duyệt", GboardIcons.Type.BROWSER, isPillOnToolbar = true),
            FeatureDescriptor("settings", "Cài đặt", "Cài đặt", GboardIcons.Type.SETTINGS)
        )

        fun descriptorFor(id: String): FeatureDescriptor? = ALL_FEATURES.firstOrNull { it.id == id }

        fun hubDisplayInfo(id: String, isVietnamese: Boolean): Pair<String, GboardIcons.Type>? {
            val desc = descriptorFor(id) ?: return null
            return desc.toolbarLabel to desc.iconType
        }
    }

    interface HostCallbacks {
        fun onCloseLowerPanel()
        fun onCompleteLowerPanelAction() = onCloseLowerPanel()
        fun onCloseTopPanel()
        fun onOpenPanel(mode: PanelMode)
        fun onSetInputTarget(target: InputTarget)
        fun getActiveTopPanel(): PanelMode = PanelMode.NONE
        fun getActiveLowerPanel(): PanelMode = PanelMode.NONE
        fun onToggleNumberRow()
        fun isShowNumberRow(): Boolean
        fun onToggleViEn()
        fun onSetVietnameseMode(enabled: Boolean) {
            if (enabled != isVietnameseMode()) {
                onToggleViEn()
            }
        }
        fun isVietnameseMode(): Boolean
        fun onOpenSettings()
        fun onOpenDestination(destination: String) {
            onOpenSettings()
        }
        fun onCommitToHost(text: String)
        fun onCommitEmoji(emoji: String)
        fun onBackspaceAction()
        fun onReplaceHostText(text: String)
        fun onReadHostText(): String
        fun onReadAndClearHostText(): String
        fun onSendKeyEvent(keyCode: Int)
        fun onContextMenuAction(actionId: Int)
        fun onStartFeatureDrag(featureId: String, fromToolbarIndex: Int, rawX: Float, rawY: Float, sourceView: View)
        fun onUpdateFeatureDrag(rawX: Float, rawY: Float)
        fun onEndFeatureDrag(rawX: Float, rawY: Float)
        fun onCancelFeatureDrag()
        fun onSetPanelDragSession(isDragging: Boolean, maxPanelHeightPx: Int) {}
        fun onUpdateLiveTranslationComposing(text: String) {}
        fun onCommitLiveTranslation(text: String) {}
        fun onFinishLiveTranslationComposing() {}
        fun onTranslateLangPickerVisibilityChanged(open: Boolean) {}
        fun onFontSizeChanged(sp: Int) {}
        fun onKeyboardModeChanged(mode: String) {}
        fun onTogglePinKeyboard() {}
        fun isKeyboardPinned(): Boolean = false
        fun onDismissKeyboardForScreenTool() {}
    }

    private data class ChatMessage(
        val role: String,
        val text: String,
        val isError: Boolean = false,
        val isNotebook: Boolean = false
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    var palette: KeyboardTheme.Palette = KeyboardTheme.resolve(context)

    val aiPanel = KeyboardAiPanel(
        context = context,
        clipboardStore = clipboardStore,
        getPalette = { palette },
        host = host
    )
    val notebookHelper = KeyboardNotebookHelper(
        context = context,
        clipboardStore = clipboardStore,
        getPalette = { palette },
        host = host
    )
    val browserPanel = KeyboardBrowserPanel(
        context = context,
        clipboardStore = clipboardStore,
        getPalette = { palette },
        host = host
    )

    // Inline buffers (Vietnamese Telex only)
    val translateBuffer = InlineTextBuffer()
    val aiBuffer: InlineTextBuffer get() = aiPanel.promptBuffer

    // Hub tile references for dynamic active/pinned badges & drag-to-swap
    private data class HubTileRef(
        val iconCard: FrameLayout,
        val iconView: ImageView,
        val labelTv: TextView?,
        val iconType: GboardIcons.Type
    )

    private var hubPanelContainer: LinearLayout? = null
    private var hubScrollView: ScrollView? = null
    private var hubGrid: GridLayout? = null
    private val hubTileRefs = linkedMapOf<String, HubTileRef>()
    private val hubVisibleTiles = linkedMapOf<String, LinearLayout>()
    private var lastHubSignature: String? = null

    // Clipboard UI
    private lateinit var clipboardListContainer: LinearLayout

    // Sound & Haptic inline panel UI
    private var isRefreshingSoundHaptic = false
    private lateinit var inlineSoundSwitch: LightToggleView
    private lateinit var inlineSoundIcon: ImageView
    private lateinit var inlineSoundSeekBar: SeekBar
    private lateinit var inlineHapticSwitch: LightToggleView
    private lateinit var inlineHapticIcon: ImageView
    private lateinit var inlineHapticSeekBar: SeekBar

    // Font Size inline panel UI
    private var isRefreshingFontSize = false
    private lateinit var inlineFontSizeIcon: ImageView
    private lateinit var inlineFontSizeSeekBar: SeekBar
    private var fontSizePreviewBanner: ThemePreviewWidget.LivePreviewBanner? = null

    // Keyboard Mode inline panel UI
    private data class ModeOptionRefs(
        val modeId: String,
        val card: LinearLayout,
        val icon: ImageView,
        val label: TextView
    )
    private val modeOptionRefs = mutableListOf<ModeOptionRefs>()
    private var modeSideRow: LinearLayout? = null
    private var btnModeLeftSide: Button? = null
    private var btnModeRightSide: Button? = null

    // Language Picker inline panel UI (Tiếng Việt / English)
    private data class LanguageOptionRefs(
        val isVietnamese: Boolean,
        val card: LinearLayout,
        val codeBadge: TextView,
        val title: TextView,
        val subtitle: TextView,
        val checkIcon: ImageView
    )
    private val languageOptionRefs = mutableListOf<LanguageOptionRefs>()

    // Emoji UI & state
    private var activeEmojiCategoryId: String = "smileys"
    private lateinit var emojiGridContainer: GridLayout
    private val emojiTabButtons = mutableMapOf<String, Button>()

    // Translate UI & state
    private enum class TranslateLangTarget { SOURCE, TARGET }
    private val pinnedTranslateLanguages = listOf(
        "Tiếng Việt",
        "Tiếng Anh",
        "Tiếng Trung",
        "Tiếng Nhật",
        "Tiếng Hàn",
        "Tiếng Thái",
        "Tiếng Pháp",
        "Tiếng Afrikaans"
    )
    private val extraTranslateLanguages = listOf(
        "Tiếng Ả Rập",
        "Tiếng Ba Lan",
        "Tiếng Bồ Đào Nha",
        "Tiếng Đan Mạch",
        "Tiếng Đức",
        "Tiếng Hà Lan",
        "Tiếng Hindi",
        "Tiếng Hy Lạp",
        "Tiếng Indonesia",
        "Tiếng Malaysia",
        "Tiếng Na Uy",
        "Tiếng Nga",
        "Tiếng Phần Lan",
        "Tiếng Séc",
        "Tiếng Tây Ban Nha",
        "Tiếng Thổ Nhĩ Kỳ",
        "Tiếng Thụy Điển",
        "Tiếng Ý"
    )
    private var srcLang = normalizeSrcLang(
        KeyboardPrefs.prefs(context).getString(KeyboardPrefs.KEY_TRANSLATE_SRC, "Tiếng Việt") ?: "Tiếng Việt"
    )
    private var dstLang = normalizeDstLang(
        KeyboardPrefs.prefs(context).getString(KeyboardPrefs.KEY_TRANSLATE_DST, "Tiếng Anh") ?: "Tiếng Anh"
    )
    private var lastTranslation = ""
    private var lastObservedTranslateInput = ""
    private var lastTranslatedSourceText = ""
    private var isTranslating = false
    private var translateRequestSeq = 0
    private var translateCancelHandle: GeminiClient.CancelHandle? = null
    private var activeTranslateLangTarget: TranslateLangTarget? = null
    private var isTranslatePanelOpen = false
    private var isTranslateMissingKeyWarned = false
    private val translationCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 64
    }
    private val translateDebounceRunnable = Runnable {
        val current = translateBuffer.fullText().trim()
        if (current.isNotEmpty() && isTranslatePanelOpen) {
            executeLiveTranslation(current, commitOnComplete = false)
        }
    }

    private lateinit var btnSrcLang: Button
    private lateinit var btnDstLang: Button
    private lateinit var translateInputScroll: MaxHeightScrollView
    private lateinit var translateInputDisplay: TextView
    private lateinit var translateInputBox: LinearLayout
    private lateinit var btnClearTranslateInput: ImageButton
    private var lastTranslateEditSig: String = ""
    private var translateLangPickerPanel: FrameLayout? = null
    private var translateLangPickerTitle: TextView? = null
    private var translateLangPickerList: LinearLayout? = null
    private var translateLangPickerScroll: ScrollView? = null

    private var inlineTarget = InputTarget.HOST_APP
    private var isCaretVisible = true
    private val caretBlinkRunnable = object : Runnable {
        override fun run() {
            if (!isInlineTarget(inlineTarget)) {
                return
            }
            isCaretVisible = !isCaretVisible
            renderInlineTexts()
            mainHandler.postDelayed(this, 530L)
        }
    }

    private fun dp(v: Int): Int = GboardStyle.dp(context, v)

    fun isInlineTarget(target: InputTarget): Boolean = target != InputTarget.HOST_APP

    fun bufferForTarget(target: InputTarget): InlineTextBuffer? {
        return when (target) {
            InputTarget.HOST_APP -> null
            InputTarget.INLINE_TRANSLATE -> translateBuffer
            InputTarget.INLINE_AI -> aiPanel.promptBuffer
            InputTarget.INLINE_AI_INSTRUCTIONS -> aiPanel.instructionsBuffer
            InputTarget.INLINE_AI_RENAME -> aiPanel.renameBuffer
            InputTarget.INLINE_NOTEBOOK -> notebookHelper.promptBuffer
            InputTarget.INLINE_BROWSER -> browserPanel.searchBuffer
            InputTarget.INLINE_BROWSER_WEB -> browserPanel.webFieldBuffer
        }
    }

    fun handleInlineEnter(target: InputTarget) {
        when (target) {
            InputTarget.INLINE_TRANSLATE -> runTranslation()
            InputTarget.INLINE_AI,
            InputTarget.INLINE_AI_INSTRUCTIONS,
            InputTarget.INLINE_AI_RENAME -> aiPanel.handleEnterKeyForTarget(target)
            InputTarget.INLINE_NOTEBOOK -> notebookHelper.sendMessage()
            InputTarget.INLINE_BROWSER -> browserPanel.submitSearchOrUrl()
            InputTarget.INLINE_BROWSER_WEB -> browserPanel.handleWebEnterKey()
            InputTarget.HOST_APP -> Unit
        }
    }

    fun reloadPalette() {
        palette = KeyboardTheme.resolve(context)
        lastHubSignature = null
    }

    fun isFeatureCurrentlyActive(featureId: String): Boolean {
        val activeTop = host.getActiveTopPanel()
        val activeLower = host.getActiveLowerPanel()
        return when (featureId) {
            "number_row" -> host.isShowNumberRow()
            "pin_keyboard" -> host.isKeyboardPinned()
            "mode" -> KeyboardPrefs.getKeyboardMode(context) != KeyboardPrefs.MODE_STANDARD || activeLower == PanelMode.MODE
            "vi_en" -> activeLower == PanelMode.LANGUAGE
            "emoji" -> activeLower == PanelMode.EMOJI
            "clipboard" -> activeLower == PanelMode.CLIPBOARD
            "text_edit" -> activeLower == PanelMode.TEXT_EDIT
            "sound_haptic" -> activeLower == PanelMode.SOUND_HAPTIC
            "font_size" -> activeLower == PanelMode.FONT_SIZE
            "resize" -> activeLower == PanelMode.RESIZE
            "translate" -> activeTop == PanelMode.TRANSLATE
            "ai" -> activeTop == PanelMode.AI_CHAT
            "notebook" -> activeTop == PanelMode.NOTEBOOK
            "browser" -> activeTop == PanelMode.BROWSER
            "touch_copy" -> TouchCopyAccessibilityService.isPickModeActive ||
                TouchCopyAccessibilityService.instance?.activeResultOverlay != null
            else -> false
        }
    }

    fun triggerFeatureAction(featureId: String) {
        val activeTop = host.getActiveTopPanel()
        val activeLower = host.getActiveLowerPanel()
        when (featureId) {
            "resize" -> if (activeLower == PanelMode.RESIZE) host.onCloseLowerPanel() else host.onOpenPanel(PanelMode.RESIZE)
            "mode" -> if (activeLower == PanelMode.MODE) host.onCloseLowerPanel() else host.onOpenPanel(PanelMode.MODE)
            "vi_en" -> if (activeLower == PanelMode.LANGUAGE) host.onCloseLowerPanel() else host.onOpenPanel(PanelMode.LANGUAGE)
            "pin_keyboard" -> {
                host.onTogglePinKeyboard()
                refreshHubStates()
            }
            "number_row" -> {
                host.onToggleNumberRow()
                refreshHubStates()
            }
            "emoji" -> if (activeLower == PanelMode.EMOJI) host.onCloseLowerPanel() else host.onOpenPanel(PanelMode.EMOJI)
            "clipboard" -> if (activeLower == PanelMode.CLIPBOARD) host.onCloseLowerPanel() else host.onOpenPanel(PanelMode.CLIPBOARD)
            "touch_copy" -> {
                if (TouchCopyAccessibilityService.isPickModeActive ||
                    TouchCopyAccessibilityService.instance?.activeResultOverlay != null
                ) {
                    TouchCopyAccessibilityService.instance?.cancelAndClearUi()
                    refreshHubStates()
                } else if (TouchCopyAccessibilityService.isServiceEnabled(context)) {
                    host.onCloseLowerPanel()
                    host.onDismissKeyboardForScreenTool()
                    mainHandler.postDelayed({
                        TouchCopyAccessibilityService.startPickMode(context)
                    }, 80L)
                } else {
                    TouchCopyAccessibilityService.openPermissionGuide(context)
                }
            }
            "text_edit" -> if (activeLower == PanelMode.TEXT_EDIT) host.onCloseLowerPanel() else host.onOpenPanel(PanelMode.TEXT_EDIT)
            "translate" -> if (activeTop == PanelMode.TRANSLATE) host.onCloseTopPanel() else host.onOpenPanel(PanelMode.TRANSLATE)
            "ai" -> if (activeTop == PanelMode.AI_CHAT) host.onCloseTopPanel() else host.onOpenPanel(PanelMode.AI_CHAT)
            "notebook" -> if (activeTop == PanelMode.NOTEBOOK) host.onCloseTopPanel() else host.onOpenPanel(PanelMode.NOTEBOOK)
            "browser" -> if (activeTop == PanelMode.BROWSER) host.onCloseTopPanel() else host.onOpenPanel(PanelMode.BROWSER)
            "theme" -> host.onOpenDestination("theme")
            "font" -> host.onOpenDestination("font")
            "font_size" -> if (activeLower == PanelMode.FONT_SIZE) host.onCloseLowerPanel() else host.onOpenPanel(PanelMode.FONT_SIZE)
            "sound_haptic" -> if (activeLower == PanelMode.SOUND_HAPTIC) host.onCloseLowerPanel() else host.onOpenPanel(PanelMode.SOUND_HAPTIC)
            "settings" -> host.onOpenDestination("settings")
        }
    }

    // ------------------------------------------------------------------------
    // 1. Gboard-Style 4-Column Scrollable Function Hub Drawer
    // ------------------------------------------------------------------------

    fun buildHubPanel(): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(8), dp(2), dp(8), 0)
            clipToPadding = false
        }
        hubPanelContainer = panel

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            clipToPadding = false
            clipChildren = false
            setPadding(dp(2), dp(4), dp(2), dp(18))
        }
        hubScrollView = scroll

        val grid = GridLayout(context).apply {
            columnCount = 4
            useDefaultMargins = false
            clipToPadding = false
            clipChildren = false
        }
        hubGrid = grid
        scroll.addView(
            grid,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        panel.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        refreshHubStates()
        return panel
    }

    fun resetHubScroll() {
        hubScrollView?.scrollTo(0, 0)
    }

    fun getHubVisibleTiles(): Map<String, View> = hubVisibleTiles

    fun getHubScrollView(): ScrollView? = hubScrollView

    fun getHubGrid(): GridLayout? = hubGrid

    fun setHubTilePlaceholderMode(featureId: String, isPlaceholder: Boolean, showOutline: Boolean = true) {
        val tile = hubVisibleTiles[featureId] ?: return
        val iconCard = tile.getChildAt(0) as? FrameLayout
        val iconView = iconCard?.getChildAt(0) as? ImageView
        val labelTv = tile.getChildAt(1) as? TextView
        if (isPlaceholder) {
            iconView?.alpha = 0f
            labelTv?.alpha = 0f
            if (iconCard != null) {
                if (showOutline) {
                    val fillColor = Color.argb(
                        30,
                        Color.red(palette.accent),
                        Color.green(palette.accent),
                        Color.blue(palette.accent)
                    )
                    iconCard.background = GboardStyle.rounded(
                        fillColor,
                        dp(14),
                        palette.accentSoft,
                        dp(1)
                    )
                } else {
                    iconCard.background = null
                }
            }
        } else {
            iconView?.alpha = 1f
            labelTv?.alpha = 1f
            val isActive = isFeatureCurrentlyActive(featureId)
            val iconType = descriptorFor(featureId)?.iconType ?: GboardIcons.Type.SETTINGS
            if (iconCard != null && iconView != null) {
                applyHubCardStyle(iconCard, iconView, iconType, isActive)
            }
        }
    }

    fun restoreHubTileAppearances() {
        for (id in hubVisibleTiles.keys) {
            setHubTilePlaceholderMode(id, isPlaceholder = false)
        }
    }

    private fun hubCardColors(isActive: Boolean): Triple<Int, Int, Int> {
        val baseFill = when {
            palette.bgKey != Color.TRANSPARENT -> palette.bgKey
            palette.hasBackgroundImage -> Color.argb(156, 28, 32, 42)
            else -> palette.bgTile
        }
        val basePressed = if (palette.bgKey != Color.TRANSPARENT) palette.bgKeyPressed else palette.bgTilePressed
        return if (isActive) {
            Triple(palette.bgPill, palette.bgPillPressed, palette.accentSoft)
        } else {
            val border = when {
                palette.isLight && !palette.hasBackgroundImage -> palette.borderSubtle
                palette.hasBackgroundImage && palette.bgKey == Color.TRANSPARENT -> Color.argb(64, 255, 255, 255)
                else -> 0
            }
            Triple(baseFill, basePressed, border)
        }
    }

    private fun applyHubCardStyle(
        card: FrameLayout,
        iconView: ImageView,
        iconType: GboardIcons.Type,
        isActive: Boolean
    ) {
        val (fill, pressed, border) = hubCardColors(isActive)
        val strokePx = if (border != 0) dp(1) else 0
        card.background = GboardStyle.stateRounded(fill, pressed, dp(14), border, strokePx)
        val tint = if (isActive) palette.fgPill else palette.textPrimary
        iconView.setImageDrawable(GboardIcons.drawable(iconType, tint, dp(22)))
    }

    private fun rebuildHubGrid() {
        val grid = hubGrid ?: return
        val pinnedList = KeyboardPrefs.getToolbarItems(context)
        val rightPin = KeyboardPrefs.getRightQuickPinItem(context)
        val orderedIds = KeyboardPrefs.getHubOrder(context)
        val hubSig = "${pinnedList.joinToString(",")}|$rightPin|${orderedIds.joinToString(",")}|${palette.bgCanvas}|${palette.accent}|${palette.isLight}"
        if (hubSig == lastHubSignature && grid.childCount > 0) {
            return
        }
        lastHubSignature = hubSig

        val prevScrollY = hubScrollView?.scrollY ?: 0
        grid.removeAllViews()
        hubVisibleTiles.clear()
        hubTileRefs.clear()

        val pinnedIds = buildSet {
            addAll(pinnedList)
            if (rightPin.isNotEmpty()) add(rightPin)
        }
        val visibleIds = orderedIds.filter { id ->
            id !in pinnedIds && descriptorFor(id) != null
        }

        val rowsNeeded = ((visibleIds.size + 3) / 4).coerceAtLeast(1)
        grid.rowCount = rowsNeeded

        val cellMarginH = dp(5)
        val cellMarginV = dp(5)

        for (id in visibleIds) {
            val desc = descriptorFor(id) ?: continue
            val label = desc.hubLabel
            val iconType = desc.iconType

            val created = createHubTile(
                label = label,
                iconType = iconType,
                draggableFeatureId = id
            ) {
                triggerFeatureAction(id)
            }
            val tile = created.first
            val iconCard = created.second
            val iconView = created.third
            val labelTv = tile.getChildAt(1) as? TextView

            hubTileRefs[id] = HubTileRef(iconCard, iconView, labelTv, iconType)
            hubVisibleTiles[id] = tile

            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(cellMarginH, cellMarginV, cellMarginH, cellMarginV)
            }
            grid.addView(tile, lp)
        }

        val spacerCount = (rowsNeeded * 4 - visibleIds.size).coerceAtLeast(0)
        repeat(spacerCount) {
            val spacer = View(context)
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(76)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(cellMarginH, cellMarginV, cellMarginH, cellMarginV)
            }
            grid.addView(spacer, lp)
        }

        if (prevScrollY > 0) {
            hubScrollView?.post { hubScrollView?.scrollTo(0, prevScrollY) }
        }
    }

    fun setDragHintMode(isDraggingFromToolbar: Boolean, isDraggingAny: Boolean, canPinToToolbar: Boolean = true) {
        // Hint text intentionally omitted per user preference for a cleaner Hub grid.
    }

    private fun createHubTile(
        label: String,
        iconType: GboardIcons.Type,
        draggableFeatureId: String?,
        onClick: () -> Unit
    ): Triple<LinearLayout, FrameLayout, ImageView> {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        val cardHeightPx = dp(48)
        val iconBoxPx = dp(24)

        lateinit var iconCardRef: FrameLayout
        lateinit var iconViewRef: ImageView

        val tile = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
            background = null
            clipChildren = false
            clipToPadding = false
            isClickable = true
            isFocusable = true
            contentDescription = label

            iconCardRef = FrameLayout(context).apply {
                isDuplicateParentStateEnabled = true
                iconViewRef = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                }
                addView(
                    iconViewRef,
                    FrameLayout.LayoutParams(iconBoxPx, iconBoxPx, Gravity.CENTER)
                )
            }
            applyHubCardStyle(iconCardRef, iconViewRef, iconType, isActive = false)
            addView(
                iconCardRef,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, cardHeightPx)
            )

            addView(TextView(context).apply {
                text = label
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                includeFontPadding = false
                setLineSpacing(0f, 0.96f)
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                if (palette.hasBackgroundImage || !palette.isLight) {
                    setShadowLayer(3f, 0f, 1f, Color.argb(145, 0, 0, 0))
                }
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(5)
            })

            if (draggableFeatureId == null) {
                setOnClickListener {
                    KeyboardFeedbackManager.playKeyFeedback(context, it)
                    onClick()
                }
            } else {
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
                                host.onStartFeatureDrag(
                                    featureId = draggableFeatureId,
                                    fromToolbarIndex = -1,
                                    rawX = downRawX,
                                    rawY = downRawY,
                                    sourceView = v
                                )
                            }
                            longPressTask = r
                            mainHandler.postDelayed(r, 230L)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (dragging) {
                                host.onUpdateFeatureDrag(event.rawX, event.rawY)
                                true
                            } else {
                                if (abs(event.rawX - downRawX) > touchSlop || abs(event.rawY - downRawY) > touchSlop) {
                                    longPressTask?.let { mainHandler.removeCallbacks(it) }
                                    longPressTask = null
                                    v.isPressed = false
                                    movedOut = true
                                    false
                                } else {
                                    true
                                }
                            }
                        }
                        MotionEvent.ACTION_UP -> {
                            v.isPressed = false
                            longPressTask?.let { mainHandler.removeCallbacks(it) }
                            longPressTask = null
                            if (dragging) {
                                dragging = false
                                host.onEndFeatureDrag(event.rawX, event.rawY)
                            } else if (!movedOut) {
                                KeyboardFeedbackManager.playKeyFeedback(context, v)
                                onClick()
                            }
                            true
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            v.isPressed = false
                            longPressTask?.let { mainHandler.removeCallbacks(it) }
                            longPressTask = null
                            if (dragging) {
                                dragging = false
                                host.onCancelFeatureDrag()
                            }
                            true
                        }
                        else -> false
                    }
                }
            }
        }
        return Triple(tile, iconCardRef, iconViewRef)
    }

    fun refreshHubStates() {
        rebuildHubGrid()
        for ((featureId, ref) in hubTileRefs) {
            val isActive = isFeatureCurrentlyActive(featureId)
            applyHubCardStyle(ref.iconCard, ref.iconView, ref.iconType, isActive = isActive)
        }
    }

    // ------------------------------------------------------------------------
    // 2. Text Editing Pad (No inner back arrow; locked to deck height)
    // ------------------------------------------------------------------------

    fun buildTextEditPanel(): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(10), dp(6), dp(10), dp(20))
        }

        val grid = GridLayout(context).apply {
            columnCount = 4
            rowCount = 3
        }
        val actions = listOf(
            "Đầu dòng" to { host.onSendKeyEvent(KeyEvent.KEYCODE_MOVE_HOME) },
            "↑" to { host.onSendKeyEvent(KeyEvent.KEYCODE_DPAD_UP) },
            "Cuối dòng" to { host.onSendKeyEvent(KeyEvent.KEYCODE_MOVE_END) },
            "Chọn hết" to { host.onContextMenuAction(android.R.id.selectAll) },
            "←" to { host.onSendKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT) },
            "↓" to { host.onSendKeyEvent(KeyEvent.KEYCODE_DPAD_DOWN) },
            "→" to { host.onSendKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT) },
            "Sao chép" to { host.onContextMenuAction(android.R.id.copy) },
            "Cắt" to { host.onContextMenuAction(android.R.id.cut) },
            "Dán" to { host.onContextMenuAction(android.R.id.paste) },
            "⌫ Xoá" to { host.onSendKeyEvent(KeyEvent.KEYCODE_DEL) },
            "Xong" to { host.onCloseLowerPanel() }
        )

        for ((label, action) in actions) {
            val isPrimary = label == "Xong"
            val btn = Button(context).apply {
                text = label
                isAllCaps = false
                setTextColor(if (isPrimary) palette.fgPill else palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                includeFontPadding = false
                setPadding(dp(2), 0, dp(2), 0)
                setTypeface(typeface, if (isPrimary) Typeface.BOLD else Typeface.NORMAL)
                background = GboardStyle.stateRounded(
                    if (isPrimary) palette.bgPill else palette.bgKey,
                    if (isPrimary) palette.bgPillPressed else palette.bgKeyPressed,
                    dp(12)
                )
                minHeight = 0
                minimumHeight = 0
                setOnClickListener {
                    KeyboardFeedbackManager.playKeyFeedback(context, it)
                    action()
                }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            grid.addView(btn, lp)
        }
        panel.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return panel
    }

    // ------------------------------------------------------------------------
    // 3. Emoji Picker Panel (No inner back arrow; stretches cleanly to deck height)
    // ------------------------------------------------------------------------

    fun buildEmojiPanel(): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(8), dp(4), dp(8), dp(20))
        }

        // Top category strip: [Tabs...] [Backspace] (Use toolbar X to close)
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
        }

        val tabScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        val tabRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        emojiTabButtons.clear()
        for (cat in EmojiCatalog.categories) {
            val btn = Button(context).apply {
                text = cat.icon
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                minHeight = 0
                minimumHeight = 0
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(8), dp(2), dp(8), dp(2))
                contentDescription = cat.title
                setOnClickListener {
                    activeEmojiCategoryId = cat.id
                    renderEmojiGrid()
                }
            }
            emojiTabButtons[cat.id] = btn
            tabRow.addView(btn, LinearLayout.LayoutParams(dp(38), dp(34)).apply { marginEnd = dp(4) })
        }
        tabScroll.addView(tabRow)
        topBar.addView(tabScroll, LinearLayout.LayoutParams(0, dp(36), 1f))

        val btnBs = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.BACKSPACE, palette.textPrimary, dp(19)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.stateRounded(palette.bgFuncKey, palette.bgFuncPressed, dp(10))
            contentDescription = "Backspace"
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                host.onBackspaceAction()
            }
        }
        topBar.addView(btnBs, LinearLayout.LayoutParams(dp(42), dp(34)).apply { marginStart = dp(6) })
        panel.addView(topBar)

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
        }
        emojiGridContainer = GridLayout(context).apply {
            columnCount = 7
        }
        scroll.addView(emojiGridContainer)
        panel.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        renderEmojiGrid()
        return panel
    }

    fun renderEmojiGrid() {
        if (!::emojiGridContainer.isInitialized) return
        for ((id, btn) in emojiTabButtons) {
            val active = id == activeEmojiCategoryId
            btn.background = GboardStyle.stateRounded(
                if (active) palette.accent else Color.TRANSPARENT,
                palette.bgTilePressed,
                dp(10)
            )
        }

        emojiGridContainer.removeAllViews()
        val list = if (activeEmojiCategoryId == "recent") {
            val recents = KeyboardPrefs.getRecentEmojis(context)
            if (recents.isEmpty()) EmojiCatalog.defaultRecentFallback else recents
        } else {
            EmojiCatalog.categories.firstOrNull { it.id == activeEmojiCategoryId }?.emojis
                ?: EmojiCatalog.defaultRecentFallback
        }

        for (emoji in list) {
            val tv = TextView(context).apply {
                text = emoji
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                gravity = Gravity.CENTER
                background = GboardStyle.stateRounded(Color.TRANSPARENT, palette.bgTilePressed, dp(10))
                isClickable = true
                isFocusable = true
                contentDescription = emoji
                setOnClickListener {
                    KeyboardFeedbackManager.playKeyFeedback(context, it)
                    KeyboardPrefs.recordRecentEmoji(context, emoji)
                    host.onCommitEmoji(emoji)
                }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(44)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            }
            emojiGridContainer.addView(tv, lp)
        }
    }

    // ------------------------------------------------------------------------
    // 4. Clipboard Panel (No inner back arrow; locked height)
    // ------------------------------------------------------------------------

    fun buildClipboardPanel(): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(10), dp(4), dp(10), dp(20))
        }

        panel.addView(TextView(context).apply {
            text = "Chạm để dán hoặc ghim lên đầu"
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(dp(4), dp(2), dp(4), dp(6))
        })

        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = true }
        clipboardListContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(clipboardListContainer)
        panel.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return panel
    }

    fun renderClipboardList() {
        if (!::clipboardListContainer.isInitialized) return
        clipboardListContainer.removeAllViews()
        if (clipboardStore.items.isEmpty()) {
            clipboardListContainer.addView(TextView(context).apply {
                text = "Chưa có văn bản được sao chép.\nSao chép bất kỳ nội dung nào để tự động lưu tại đây."
                setTextColor(palette.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(36), dp(16), dp(36))
            })
            return
        }

        for ((index, item) in clipboardStore.items.withIndex()) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GboardStyle.rounded(
                    fillColor = palette.bgTile,
                    radiusPx = dp(12),
                    strokeColor = if (item.pinned) palette.accentSoft else palette.borderSubtle,
                    strokePx = dp(1)
                )
                setPadding(dp(12), dp(8), dp(8), dp(8))
            }

            val tvText = TextView(context).apply {
                text = item.text
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(4), dp(8), dp(4))
                setOnClickListener {
                    host.onCommitToHost(item.text)
                    host.onCompleteLowerPanelAction()
                }
            }
            row.addView(tvText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val btnPin = ImageButton(context).apply {
                setImageDrawable(
                    GboardIcons.drawable(
                        GboardIcons.Type.PIN,
                        if (item.pinned) palette.fgPill else palette.textPrimary,
                        dp(18)
                    )
                )
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                background = GboardStyle.stateRounded(
                    if (item.pinned) palette.bgPill else palette.bgFuncKey,
                    palette.bgTilePressed,
                    dp(10)
                )
                contentDescription = if (item.pinned) "Bỏ ghim" else "Ghim"
                setOnClickListener {
                    clipboardStore.togglePin(index)
                    renderClipboardList()
                }
            }
            row.addView(btnPin, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(6) })

            val btnDelete = Button(context).apply {
                text = "✕"
                setTextColor(GboardStyle.errorText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                background = GboardStyle.stateRounded(palette.bgFuncKey, GboardStyle.errorBg, dp(10))
                minHeight = 0
                minimumHeight = 0
                minWidth = 0
                minimumWidth = 0
                setPadding(0, 0, 0, 0)
                contentDescription = "Xoá mục clipboard"
                setOnClickListener {
                    clipboardStore.deleteAt(index)
                    renderClipboardList()
                }
            }
            row.addView(btnDelete, LinearLayout.LayoutParams(dp(38), dp(38)))

            clipboardListContainer.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
            )
        }
    }

    // ------------------------------------------------------------------------
    // 4B. Inline Sound & Haptic Panel (Âm thanh & Rung)
    // ------------------------------------------------------------------------

    fun buildSoundHapticPanel(): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(12), dp(8), dp(12), dp(16))
        }

        // Centered two-slider content (title "Âm thanh & Rung" moves up onto blurred toolbar bar)
        val contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(4))
        }

        val activeTint = palette.accent
        val mutedColor = Color.argb(110, Color.red(palette.textSecondary), Color.green(palette.textSecondary), Color.blue(palette.textSecondary))
        val trackInactiveBg = if (palette.isLight) Color.argb(48, 15, 23, 42) else Color.argb(72, 255, 255, 255)
        val thumbOnIcon = Color.WHITE

        // Row 1: Âm lượng khi nhấn phím
        val soundHeaderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(4))
        }
        soundHeaderRow.addView(TextView(context).apply {
            text = "Âm lượng khi nhấn phím"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        inlineSoundSwitch = LightToggleView(context).apply {
            activeTrackColor = Color.argb(120, Color.red(activeTint), Color.green(activeTint), Color.blue(activeTint))
            activeBorderColor = activeTint
            activeThumbColor = activeTint
            inactiveTrackColor = if (palette.isLight) Color.argb(35, 15, 23, 42) else Color.parseColor("#2B3147")
            inactiveBorderColor = if (palette.isLight) Color.argb(75, 15, 23, 42) else Color.parseColor("#64748B")
            inactiveThumbColor = if (palette.isLight) Color.parseColor("#94A3B8") else Color.parseColor("#CBD5E1")
            contentDescription = "Âm lượng khi nhấn phím"
            onCheckedChanged = { checked ->
                if (!isRefreshingSoundHaptic) {
                    KeyboardPrefs.setSoundEnabled(context, checked)
                    if (checked) {
                        if (KeyboardPrefs.getSoundVolumePct(context) <= 0) {
                            KeyboardPrefs.setSoundVolumePct(context, KeyboardPrefs.DEFAULT_SOUND_VOLUME_PCT)
                        }
                        KeyboardFeedbackManager.previewSound(context, KeyboardPrefs.getSoundPreset(context))
                    }
                    refreshSoundHapticState()
                }
            }
        }
        soundHeaderRow.addView(inlineSoundSwitch)
        contentCol.addView(soundHeaderRow)

        val soundSliderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(14))
        }
        inlineSoundIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Biểu tượng âm lượng"
        }
        soundSliderRow.addView(inlineSoundIcon, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(8) })

        var lastSoundPreviewMs = 0L
        inlineSoundSeekBar = SeekBar(context).apply {
            max = 100
            contentDescription = "Thanh chỉnh âm lượng khi nhấn phím"
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && !isRefreshingSoundHaptic) {
                        KeyboardPrefs.setSoundVolumePct(context, progress)
                        if (KeyboardPrefs.isSoundEnabled(context) && progress > 0) {
                            val now = System.currentTimeMillis()
                            if (now - lastSoundPreviewMs >= 110L) {
                                lastSoundPreviewMs = now
                                KeyboardFeedbackManager.previewSoundWithVolume(
                                    context,
                                    KeyboardPrefs.getSoundPreset(context),
                                    progress
                                )
                            }
                        }
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    lastSoundPreviewMs = 0L
                }
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    if (KeyboardPrefs.isSoundEnabled(context)) {
                        val vol = KeyboardPrefs.getSoundVolumePct(context)
                        if (vol > 0) {
                            KeyboardFeedbackManager.previewSoundWithVolume(
                                context,
                                KeyboardPrefs.getSoundPreset(context),
                                vol
                            )
                        }
                    }
                }
            })
        }
        soundSliderRow.addView(inlineSoundSeekBar, LinearLayout.LayoutParams(0, dp(36), 1f))
        contentCol.addView(soundSliderRow)

        // Row 2: Thời gian rung khi nhấn phím
        val hapticHeaderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(4))
        }
        hapticHeaderRow.addView(TextView(context).apply {
            text = "Thời gian rung khi nhấn phím"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        inlineHapticSwitch = LightToggleView(context).apply {
            activeTrackColor = Color.argb(120, Color.red(activeTint), Color.green(activeTint), Color.blue(activeTint))
            activeBorderColor = activeTint
            activeThumbColor = activeTint
            inactiveTrackColor = if (palette.isLight) Color.argb(35, 15, 23, 42) else Color.parseColor("#2B3147")
            inactiveBorderColor = if (palette.isLight) Color.argb(75, 15, 23, 42) else Color.parseColor("#64748B")
            inactiveThumbColor = if (palette.isLight) Color.parseColor("#94A3B8") else Color.parseColor("#CBD5E1")
            contentDescription = "Thời gian rung khi nhấn phím"
            onCheckedChanged = { checked ->
                if (!isRefreshingSoundHaptic) {
                    KeyboardPrefs.setHapticEnabled(context, checked)
                    if (checked) {
                        KeyboardFeedbackManager.previewHapticDuration(
                            context,
                            KeyboardPrefs.getHapticDurationMs(context),
                            this
                        )
                    }
                    refreshSoundHapticState()
                }
            }
        }
        hapticHeaderRow.addView(inlineHapticSwitch)
        contentCol.addView(hapticHeaderRow)

        val hapticSliderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(4))
        }
        inlineHapticIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Biểu tượng thời gian rung"
        }
        hapticSliderRow.addView(inlineHapticIcon, LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(8) })

        val durationRange = KeyboardPrefs.MAX_HAPTIC_DURATION_MS - KeyboardPrefs.MIN_HAPTIC_DURATION_MS
        var lastHapticPreviewMs = 0L
        inlineHapticSeekBar = SeekBar(context).apply {
            max = durationRange
            contentDescription = "Thanh chỉnh thời gian rung khi nhấn phím"
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && !isRefreshingSoundHaptic) {
                        val ms = (KeyboardPrefs.MIN_HAPTIC_DURATION_MS + progress)
                            .coerceIn(KeyboardPrefs.MIN_HAPTIC_DURATION_MS, KeyboardPrefs.MAX_HAPTIC_DURATION_MS)
                        KeyboardPrefs.setHapticDurationMs(context, ms)
                        if (KeyboardPrefs.isHapticEnabled(context)) {
                            val now = System.currentTimeMillis()
                            if (now - lastHapticPreviewMs >= 65L) {
                                lastHapticPreviewMs = now
                                KeyboardFeedbackManager.previewHapticDuration(context, ms, seekBar)
                            }
                        }
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    lastHapticPreviewMs = 0L
                }
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    if (KeyboardPrefs.isHapticEnabled(context)) {
                        KeyboardFeedbackManager.previewHapticDuration(
                            context,
                            KeyboardPrefs.getHapticDurationMs(context),
                            seekBar
                        )
                    }
                }
            })
        }
        hapticSliderRow.addView(inlineHapticSeekBar, LinearLayout.LayoutParams(0, dp(36), 1f))
        contentCol.addView(hapticSliderRow)

        panel.addView(contentCol, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        refreshSoundHapticState()
        return panel
    }

    fun refreshSoundHapticState() {
        if (!::inlineSoundSwitch.isInitialized) return
        isRefreshingSoundHaptic = true
        try {
            val activeTint = palette.accent
            val mutedTint = Color.argb(
                115,
                Color.red(palette.textSecondary),
                Color.green(palette.textSecondary),
                Color.blue(palette.textSecondary)
            )
            val trackBgTint = if (palette.isLight) Color.argb(48, 15, 23, 42) else Color.argb(72, 255, 255, 255)

            val soundOn = KeyboardPrefs.isSoundEnabled(context)
            val volPct = KeyboardPrefs.getSoundVolumePct(context)
            inlineSoundSwitch.setChecked(soundOn, animate = false, notify = false)
            inlineSoundIcon.setImageDrawable(
                GboardIcons.drawable(
                    GboardIcons.Type.SOUND_HAPTIC,
                    if (soundOn) activeTint else mutedTint,
                    dp(22)
                )
            )
            inlineSoundSeekBar.progress = volPct
            inlineSoundSeekBar.isEnabled = soundOn
            inlineSoundSeekBar.alpha = if (soundOn) 1f else 0.55f
            val soundTintList = ColorStateList.valueOf(if (soundOn) activeTint else mutedTint)
            inlineSoundSeekBar.progressTintList = soundTintList
            inlineSoundSeekBar.thumbTintList = soundTintList
            inlineSoundSeekBar.progressBackgroundTintList = ColorStateList.valueOf(trackBgTint)

            val hapticOn = KeyboardPrefs.isHapticEnabled(context)
            val durationMs = KeyboardPrefs.getHapticDurationMs(context)
            inlineHapticSwitch.setChecked(hapticOn, animate = false, notify = false)
            inlineHapticIcon.setImageDrawable(
                GboardIcons.drawable(
                    GboardIcons.Type.HAPTIC_PHONE,
                    if (hapticOn) activeTint else mutedTint,
                    dp(22)
                )
            )
            inlineHapticSeekBar.progress = (durationMs - KeyboardPrefs.MIN_HAPTIC_DURATION_MS)
                .coerceIn(0, KeyboardPrefs.MAX_HAPTIC_DURATION_MS - KeyboardPrefs.MIN_HAPTIC_DURATION_MS)
            inlineHapticSeekBar.isEnabled = hapticOn
            inlineHapticSeekBar.alpha = if (hapticOn) 1f else 0.55f
            val hapticTintList = ColorStateList.valueOf(if (hapticOn) activeTint else mutedTint)
            inlineHapticSeekBar.progressTintList = hapticTintList
            inlineHapticSeekBar.thumbTintList = hapticTintList
            inlineHapticSeekBar.progressBackgroundTintList = ColorStateList.valueOf(trackBgTint)
        } finally {
            isRefreshingSoundHaptic = false
        }
    }

    // ------------------------------------------------------------------------
    // 4C. Inline Font Size Panel (Cỡ chữ + Mini Keyboard Live Preview)
    // ------------------------------------------------------------------------

    fun buildFontSizePanel(): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(12), dp(6), dp(12), dp(14))
        }

        // Compact live mini keyboard preview (title "Cỡ chữ" shown on top blurred toolbar bar)
        val previewWrapper = FrameLayout(context).apply {
            setPadding(dp(8), dp(2), dp(8), dp(6))
        }
        val banner = ThemePreviewWidget.LivePreviewBanner(context, compact = true).also {
            it.bindCurrent()
            fontSizePreviewBanner = it
        }
        previewWrapper.addView(banner.rootFrame, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
        panel.addView(previewWrapper, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        // Slider row matching Sound & Haptic style: [Aa]  ----●----
        val sliderRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }

        inlineFontSizeIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Biểu tượng cỡ chữ"
        }
        sliderRow.addView(inlineFontSizeIcon, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) })

        val spRange = KeyboardPrefs.MAX_FONT_SIZE_SP - KeyboardPrefs.MIN_FONT_SIZE_SP
        inlineFontSizeSeekBar = SeekBar(context).apply {
            max = spRange
            contentDescription = "Thanh chỉnh cỡ chữ bàn phím"
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && !isRefreshingFontSize) {
                        val sp = (KeyboardPrefs.MIN_FONT_SIZE_SP + progress)
                            .coerceIn(KeyboardPrefs.MIN_FONT_SIZE_SP, KeyboardPrefs.MAX_FONT_SIZE_SP)
                        KeyboardPrefs.setKeyFontSizeSp(context, sp)
                        fontSizePreviewBanner?.updateFontSizeOnly(sp)
                        host.onFontSizeChanged(sp)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    KeyboardFeedbackManager.playKeyFeedback(context, seekBar)
                }
            })
        }
        sliderRow.addView(inlineFontSizeSeekBar, LinearLayout.LayoutParams(0, dp(36), 1f))
        panel.addView(sliderRow)

        refreshFontSizeState()
        return panel
    }

    fun refreshFontSizeState() {
        if (!::inlineFontSizeSeekBar.isInitialized) return
        isRefreshingFontSize = true
        try {
            val activeTint = palette.accent
            val trackBgTint = if (palette.isLight) Color.argb(48, 15, 23, 42) else Color.argb(72, 255, 255, 255)
            val sp = KeyboardPrefs.getKeyFontSizeSp(context)
            inlineFontSizeIcon.setImageDrawable(
                GboardIcons.drawable(GboardIcons.Type.FONT_SIZE, activeTint, dp(22))
            )
            inlineFontSizeSeekBar.progress = (sp - KeyboardPrefs.MIN_FONT_SIZE_SP)
                .coerceIn(0, KeyboardPrefs.MAX_FONT_SIZE_SP - KeyboardPrefs.MIN_FONT_SIZE_SP)
            val tintList = ColorStateList.valueOf(activeTint)
            inlineFontSizeSeekBar.progressTintList = tintList
            inlineFontSizeSeekBar.thumbTintList = tintList
            inlineFontSizeSeekBar.progressBackgroundTintList = ColorStateList.valueOf(trackBgTint)
            fontSizePreviewBanner?.bindCurrent()
        } finally {
            isRefreshingFontSize = false
        }
    }

    // ------------------------------------------------------------------------
    // 4D. Inline Keyboard Mode Panel (Tiêu chuẩn / Nổi / Chia đôi / Một tay)
    // ------------------------------------------------------------------------

    fun buildModePanel(): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(10), dp(6), dp(10), dp(12))
        }

        // Two equal-weight LinearLayout rows prevent GridLayout text clipping
        val rowsCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        modeOptionRefs.clear()
        val modes = listOf(
            Triple(KeyboardPrefs.MODE_STANDARD, "Tiêu chuẩn", GboardIcons.Type.KEYBOARD),
            Triple(KeyboardPrefs.MODE_FLOATING, "Nổi", GboardIcons.Type.MODE_FLOATING),
            Triple(KeyboardPrefs.MODE_SPLIT, "Chia đôi", GboardIcons.Type.MODE_SPLIT),
            Triple(KeyboardPrefs.MODE_ONE_HANDED, "Một tay", GboardIcons.Type.MODE_ONE_HANDED)
        )
        for (rowIdx in 0 until 2) {
            val rowLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            for (colIdx in 0 until 2) {
                val (modeId, title, iconType) = modes[rowIdx * 2 + colIdx]
                lateinit var iconRef: ImageView
                lateinit var labelRef: TextView
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    contentDescription = title
                    isClickable = true
                    isFocusable = true
                    iconRef = ImageView(context).apply {
                        scaleType = ImageView.ScaleType.CENTER_INSIDE
                    }
                    addView(iconRef, LinearLayout.LayoutParams(dp(24), dp(24)).apply {
                        bottomMargin = dp(4)
                    })
                    labelRef = TextView(context).apply {
                        text = title
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        setTypeface(typeface, Typeface.BOLD)
                        includeFontPadding = false
                        gravity = Gravity.CENTER
                        maxLines = 1
                    }
                    addView(labelRef, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ))
                    setOnClickListener {
                        KeyboardFeedbackManager.playKeyFeedback(context, it)
                        KeyboardPrefs.setKeyboardMode(context, modeId)
                        refreshModeState()
                        host.onKeyboardModeChanged(modeId)
                        host.onCompleteLowerPanelAction()
                    }
                }
                modeOptionRefs.add(ModeOptionRefs(modeId, card, iconRef, labelRef))
                rowLayout.addView(card, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (colIdx == 0) marginEnd = dp(8)
                })
            }
            rowsCol.addView(rowLayout, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                if (rowIdx == 0) bottomMargin = dp(8)
            })
        }
        panel.addView(rowsCol, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val sideRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
            visibility = View.GONE
        }
        val btnLeft = Button(context).apply {
            text = "◀  Thu bên trái"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            minHeight = dp(34)
            minimumHeight = dp(34)
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                KeyboardPrefs.setOneHandedSide(context, "left")
                refreshModeState()
                host.onKeyboardModeChanged(KeyboardPrefs.MODE_ONE_HANDED)
            }
        }
        val btnRight = Button(context).apply {
            text = "Thu bên phải  ▶"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            minHeight = dp(34)
            minimumHeight = dp(34)
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                KeyboardPrefs.setOneHandedSide(context, "right")
                refreshModeState()
                host.onKeyboardModeChanged(KeyboardPrefs.MODE_ONE_HANDED)
            }
        }
        sideRow.addView(btnLeft, LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(8) })
        sideRow.addView(btnRight, LinearLayout.LayoutParams(0, dp(34), 1f))
        modeSideRow = sideRow
        btnModeLeftSide = btnLeft
        btnModeRightSide = btnRight
        panel.addView(sideRow)

        refreshModeState()
        return panel
    }

    fun refreshModeState() {
        val currentMode = KeyboardPrefs.getKeyboardMode(context)
        val side = KeyboardPrefs.getOneHandedSide(context)
        for (ref in modeOptionRefs) {
            val active = ref.modeId == currentMode
            val fill = if (active) palette.bgPill else palette.bgTile
            val pressed = if (active) palette.bgPillPressed else palette.bgTilePressed
            val fg = if (active) palette.fgPill else palette.textPrimary
            val stroke = if (active) palette.accentSoft else palette.borderSubtle
            ref.card.background = GboardStyle.stateRounded(fill, pressed, dp(16), stroke, dp(1))
            val iconType = when (ref.modeId) {
                KeyboardPrefs.MODE_FLOATING -> GboardIcons.Type.MODE_FLOATING
                KeyboardPrefs.MODE_SPLIT -> GboardIcons.Type.MODE_SPLIT
                KeyboardPrefs.MODE_ONE_HANDED -> GboardIcons.Type.MODE_ONE_HANDED
                else -> GboardIcons.Type.KEYBOARD
            }
            ref.icon.setImageDrawable(GboardIcons.drawable(iconType, fg, dp(24)))
            ref.label.setTextColor(fg)
        }
        modeSideRow?.visibility = if (currentMode == KeyboardPrefs.MODE_ONE_HANDED) View.VISIBLE else View.GONE
        btnModeLeftSide?.let { btn ->
            val sel = side == "left"
            btn.background = GboardStyle.stateRounded(if (sel) palette.bgPill else palette.bgTile, palette.bgTilePressed, dp(16))
            btn.setTextColor(if (sel) palette.fgPill else palette.textPrimary)
        }
        btnModeRightSide?.let { btn ->
            val sel = side == "right"
            btn.background = GboardStyle.stateRounded(if (sel) palette.bgPill else palette.bgTile, palette.bgTilePressed, dp(16))
            btn.setTextColor(if (sel) palette.fgPill else palette.textPrimary)
        }
    }

    // ------------------------------------------------------------------------
    // 4E. Inline Language Picker Panel (Tiếng Việt / English)
    // ------------------------------------------------------------------------

    fun buildLanguagePanel(): LinearLayout {
        languageOptionRefs.clear()
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(12), dp(12), dp(12), dp(18))
        }

        val optionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val languages = listOf(
            Triple(true, "VN", "Tiếng Việt" to "Gõ Telex có dấu"),
            Triple(false, "EN", "English" to "Bàn phím QWERTY")
        )

        for ((index, entry) in languages.withIndex()) {
            val isVi = entry.first
            val code = entry.second
            val title = entry.third.first
            val subtitle = entry.third.second

            lateinit var codeBadgeRef: TextView
            lateinit var titleRef: TextView
            lateinit var subtitleRef: TextView
            lateinit var checkRef: ImageView

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                contentDescription = title
                isClickable = true
                isFocusable = true

                val topRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                codeBadgeRef = TextView(context).apply {
                    text = code
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTypeface(typeface, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    setPadding(dp(8), dp(3), dp(8), dp(3))
                }
                topRow.addView(codeBadgeRef, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ))
                topRow.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                checkRef = ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                }
                topRow.addView(checkRef, LinearLayout.LayoutParams(dp(20), dp(20)))
                addView(topRow, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) })

                titleRef = TextView(context).apply {
                    text = title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTypeface(typeface, Typeface.BOLD)
                    includeFontPadding = false
                    maxLines = 1
                }
                addView(titleRef, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4) })

                subtitleRef = TextView(context).apply {
                    text = subtitle
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    includeFontPadding = false
                    maxLines = 2
                }
                addView(subtitleRef, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ))

                setOnClickListener {
                    KeyboardFeedbackManager.playKeyFeedback(context, it)
                    host.onSetVietnameseMode(isVi)
                    refreshLanguageState()
                    refreshHubStates()
                    host.onCompleteLowerPanelAction()
                }
            }

            languageOptionRefs.add(
                LanguageOptionRefs(
                    isVietnamese = isVi,
                    card = card,
                    codeBadge = codeBadgeRef,
                    title = titleRef,
                    subtitle = subtitleRef,
                    checkIcon = checkRef
                )
            )
            optionsRow.addView(card, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (index == 0) marginEnd = dp(10)
            })
        }

        panel.addView(optionsRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        refreshLanguageState()
        return panel
    }

    fun refreshLanguageState() {
        val currentIsVi = host.isVietnameseMode()
        for (ref in languageOptionRefs) {
            val active = ref.isVietnamese == currentIsVi
            val fill = if (active) palette.bgPill else palette.bgTile
            val pressed = if (active) palette.bgPillPressed else palette.bgTilePressed
            val fg = if (active) palette.fgPill else palette.textPrimary
            val subFg = if (active) palette.fgPill else palette.textSecondary
            val stroke = if (active) palette.accentSoft else palette.borderSubtle
            val strokePx = if (active) dp(2) else dp(1)

            ref.card.background = GboardStyle.stateRounded(fill, pressed, dp(16), stroke, strokePx)
            ref.title.setTextColor(fg)
            ref.subtitle.setTextColor(subFg)
            ref.subtitle.alpha = if (active) 0.88f else 1f
            ref.codeBadge.setTextColor(if (active) palette.bgPill else palette.textPrimary)
            ref.codeBadge.background = GboardStyle.rounded(
                if (active) palette.fgPill else palette.bgCanvas,
                dp(8),
                if (active) 0 else palette.borderSubtle,
                if (active) 0 else dp(1)
            )
            if (active) {
                ref.checkIcon.visibility = View.VISIBLE
                ref.checkIcon.setImageDrawable(GboardIcons.drawable(GboardIcons.Type.CHECK, fg, dp(18)))
            } else {
                ref.checkIcon.visibility = View.INVISIBLE
                ref.checkIcon.setImageDrawable(null)
            }
        }
    }

    // ------------------------------------------------------------------------
    // 5. Gboard-Style Real-Time Inline Translate Panel + Language Picker
    // ------------------------------------------------------------------------

    private fun normalizeSrcLang(lang: String): String {
        return if (lang == "Tự phát hiện") "Phát hiện ngôn ngữ" else lang
    }

    private fun normalizeDstLang(lang: String): String {
        return if (lang == "Tự phát hiện" || lang == "Phát hiện ngôn ngữ") "Tiếng Anh" else lang
    }

    fun isTranslateLangPickerOpen(): Boolean = activeTranslateLangTarget != null

    fun buildTranslatePanel(): LinearLayout {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (palette.hasBackgroundImage) Color.TRANSPARENT else palette.bgCanvas)
            setPadding(dp(10), dp(6), dp(10), dp(6))
        }

        // Row 1: [←]    [ Tiếng Việt ]  ⇄  [ Tiếng Anh ]    (balanced spacer)
        val langRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }

        val btnBack = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.BACK_ARROW, palette.textPrimary, dp(20)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, palette.bgTilePressed)
            contentDescription = "Đóng dịch"
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                host.onCloseTopPanel()
            }
        }
        langRow.addView(btnBack, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(4) })

        val pillCenterRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        btnSrcLang = createTranslateLangPill(srcLang) {
            toggleTranslateLangPicker(TranslateLangTarget.SOURCE)
        }
        pillCenterRow.addView(btnSrcLang, LinearLayout.LayoutParams(0, dp(36), 1f))

        val btnSwap = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.SWAP, palette.textPrimary, dp(18)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, palette.bgTilePressed)
            contentDescription = "Đảo chiều ngôn ngữ"
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                if (srcLang == "Phát hiện ngôn ngữ") {
                    srcLang = dstLang
                    dstLang = if (srcLang == "Tiếng Việt") "Tiếng Anh" else "Tiếng Việt"
                } else {
                    val tmp = srcLang
                    srcLang = dstLang
                    dstLang = tmp
                }
                saveTranslateLangs()
                updateTranslateLabels()
                closeTranslateLangPicker()
                triggerImmediateTranslationIfNeeded()
            }
        }
        pillCenterRow.addView(btnSwap, LinearLayout.LayoutParams(dp(36), dp(36)).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        })

        btnDstLang = createTranslateLangPill(dstLang) {
            toggleTranslateLangPicker(TranslateLangTarget.TARGET)
        }
        pillCenterRow.addView(btnDstLang, LinearLayout.LayoutParams(0, dp(36), 1f))

        langRow.addView(pillCenterRow, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        langRow.addView(View(context), LinearLayout.LayoutParams(dp(20), dp(36)))
        panel.addView(langRow)

        // Row 2: Single rounded pill input field matching Gboard Translate video
        translateInputBox = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(8), dp(8))
            minimumHeight = dp(42)
            setOnClickListener {
                closeTranslateLangPicker()
                host.onSetInputTarget(InputTarget.INLINE_TRANSLATE)
            }
        }

        translateInputScroll = MaxHeightScrollView(context, dp(88))
        translateInputDisplay = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = Int.MAX_VALUE
            ellipsize = null
            setPadding(0, dp(2), dp(4), dp(2))
        }
        InlineTextBuffer.attachInteractivePromptBehavior(
            scrollView = translateInputScroll,
            displayView = translateInputDisplay,
            buffer = translateBuffer,
            isFocusedProvider = { inlineTarget == InputTarget.INLINE_TRANSLATE },
            onActivateAndTap = {
                closeTranslateLangPicker()
                host.onSetInputTarget(InputTarget.INLINE_TRANSLATE)
            },
            onCursorChanged = {
                refreshInlineDisplays(InputTarget.INLINE_TRANSLATE)
            }
        )
        translateInputScroll.addView(translateInputDisplay, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        translateInputBox.addView(translateInputScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        })

        btnClearTranslateInput = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.CLOSE, palette.textSecondary, dp(16)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, palette.bgTilePressed)
            contentDescription = "Xoá nội dung dịch"
            visibility = View.GONE
            setOnClickListener {
                KeyboardFeedbackManager.playKeyFeedback(context, it)
                clearTranslateBufferAndLiveComposing()
            }
        }
        translateInputBox.addView(btnClearTranslateInput, LinearLayout.LayoutParams(dp(28), dp(28)))

        panel.addView(translateInputBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        return panel
    }

    fun buildTranslateLangPickerPanel(): FrameLayout {
        val overlay = FrameLayout(context).apply {
            setBackgroundColor(if (palette.hasBackgroundImage) Color.argb(120, 0, 0, 0) else palette.bgCanvas)
            setPadding(dp(18), dp(4), dp(18), dp(14))
            isClickable = true
            isFocusable = true
            setOnClickListener { closeTranslateLangPicker() }
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GboardStyle.rounded(palette.bgSurface, dp(18), palette.borderSubtle, dp(1))
            setPadding(dp(14), dp(12), dp(14), dp(10))
            elevation = dp(6).toFloat()
            isClickable = true
        }

        val titleTv = TextView(context).apply {
            text = "Dịch từ"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), dp(10))
        }
        translateLangPickerTitle = titleTv
        card.addView(titleTv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
        }
        translateLangPickerScroll = scroll
        val listCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        translateLangPickerList = listCol
        scroll.addView(listCol, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        card.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        overlay.addView(card, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        translateLangPickerPanel = overlay
        return overlay
    }

    private fun toggleTranslateLangPicker(target: TranslateLangTarget) {
        if (activeTranslateLangTarget == target) {
            closeTranslateLangPicker()
            return
        }
        activeTranslateLangTarget = target
        renderTranslateLangPickerList()
        updateTranslateLabels()
        host.onTranslateLangPickerVisibilityChanged(true)
    }

    fun closeTranslateLangPicker() {
        if (activeTranslateLangTarget == null) return
        activeTranslateLangTarget = null
        updateTranslateLabels()
        host.onTranslateLangPickerVisibilityChanged(false)
    }

    private fun renderTranslateLangPickerList() {
        val target = activeTranslateLangTarget ?: return
        val listCol = translateLangPickerList ?: return
        val selected = if (target == TranslateLangTarget.SOURCE) srcLang else dstLang
        translateLangPickerTitle?.text = if (target == TranslateLangTarget.SOURCE) "Dịch từ" else "Dịch sang"
        listCol.removeAllViews()

        val pinnedPool = buildList {
            add(selected)
            for (lang in pinnedTranslateLanguages) {
                if (lang != selected) add(lang)
            }
            if (target == TranslateLangTarget.SOURCE && "Phát hiện ngôn ngữ" != selected) {
                add(minOf(2, size), "Phát hiện ngôn ngữ")
            }
        }
        val extraPool = extraTranslateLanguages.filter { it !in pinnedPool }

        fun addLangRow(langName: String) {
            val isSelected = langName == selected
            val displayText = if (langName == "Phát hiện ngôn ngữ") "Phát hiện ngôn ngữ ✨" else langName
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GboardStyle.stateRounded(
                    if (isSelected) palette.bgTile else Color.TRANSPARENT,
                    palette.bgTilePressed,
                    dp(20)
                )
                setPadding(dp(14), dp(11), dp(14), dp(11))
                contentDescription = langName
                setOnClickListener {
                    KeyboardFeedbackManager.playKeyFeedback(context, it)
                    if (target == TranslateLangTarget.SOURCE) {
                        srcLang = langName
                        if (srcLang != "Phát hiện ngôn ngữ" && srcLang == dstLang) {
                            dstLang = pinnedTranslateLanguages.firstOrNull { it != srcLang } ?: "Tiếng Anh"
                        }
                    } else {
                        dstLang = langName
                        if (dstLang == srcLang) {
                            srcLang = "Phát hiện ngôn ngữ"
                        }
                    }
                    saveTranslateLangs()
                    updateTranslateLabels()
                    closeTranslateLangPicker()
                    triggerImmediateTranslationIfNeeded()
                }
            }
            if (isSelected) {
                row.addView(ImageView(context).apply {
                    setImageDrawable(GboardIcons.drawable(GboardIcons.Type.CHECK, palette.textPrimary, dp(18)))
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) })
            }
            row.addView(TextView(context).apply {
                text = displayText
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                setTypeface(typeface, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            listCol.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(2) })
        }

        for (lang in pinnedPool) {
            addLangRow(lang)
        }
        listCol.addView(View(context).apply {
            setBackgroundColor(palette.borderSubtle)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(6)
            bottomMargin = dp(6)
        })
        for (lang in extraPool) {
            addLangRow(lang)
        }
        translateLangPickerScroll?.post { translateLangPickerScroll?.scrollTo(0, 0) }
    }

    fun onTranslatePanelOpened() {
        isTranslatePanelOpen = true
        activeTranslateLangTarget = null
        isTranslateMissingKeyWarned = false
        lastObservedTranslateInput = translateBuffer.fullText()
        updateTranslateLabels()
        host.onTranslateLangPickerVisibilityChanged(false)
        if (KeyboardPrefs.getApiKey(context).isNotEmpty()) {
            GeminiClient.prewarmConnection()
        }
    }

    fun resetTranslateTransientState() {
        isTranslatePanelOpen = false
        mainHandler.removeCallbacks(translateDebounceRunnable)
        translateCancelHandle?.cancel()
        translateCancelHandle = null
        translateRequestSeq++
        isTranslating = false
        activeTranslateLangTarget = null
        host.onTranslateLangPickerVisibilityChanged(false)
        host.onFinishLiveTranslationComposing()
        translateBuffer.clear()
        lastObservedTranslateInput = ""
        lastTranslatedSourceText = ""
        lastTranslation = ""
        updateTranslateLabels()
    }

    private fun clearTranslateBufferAndLiveComposing() {
        mainHandler.removeCallbacks(translateDebounceRunnable)
        translateCancelHandle?.cancel()
        translateCancelHandle = null
        translateRequestSeq++
        isTranslating = false
        translateBuffer.clear()
        lastObservedTranslateInput = ""
        lastTranslatedSourceText = ""
        lastTranslation = ""
        host.onUpdateLiveTranslationComposing("")
        renderInlineTexts()
    }

    private fun handleTranslateBufferChange(newRawText: String) {
        if (newRawText == lastObservedTranslateInput) return
        lastObservedTranslateInput = newRawText
        val trimmed = newRawText.trim()
        mainHandler.removeCallbacks(translateDebounceRunnable)
        if (trimmed.isEmpty()) {
            translateCancelHandle?.cancel()
            translateCancelHandle = null
            translateRequestSeq++
            isTranslating = false
            lastTranslatedSourceText = ""
            lastTranslation = ""
            host.onUpdateLiveTranslationComposing("")
            return
        }
        val boundaryHit = newRawText.endsWith(" ") ||
            newRawText.endsWith(".") ||
            newRawText.endsWith(",") ||
            newRawText.endsWith("?") ||
            newRawText.endsWith("!")
        val delayMs = if (boundaryHit) 85L else 210L
        mainHandler.postDelayed(translateDebounceRunnable, delayMs)
    }

    private fun triggerImmediateTranslationIfNeeded() {
        val current = translateBuffer.fullText().trim()
        if (current.isEmpty()) return
        mainHandler.removeCallbacks(translateDebounceRunnable)
        executeLiveTranslation(current, commitOnComplete = false)
    }

    fun runTranslation() {
        translateBuffer.finishComposing()
        var textToTranslate = translateBuffer.fullText().trim()
        var commitToHostNow = false
        if (textToTranslate.isEmpty()) {
            textToTranslate = host.onReadHostText().trim()
            if (textToTranslate.isEmpty()) {
                host.onSendKeyEvent(KeyEvent.KEYCODE_ENTER)
                return
            }
            commitToHostNow = true
        } else if (lastTranslation.isNotEmpty() && lastTranslatedSourceText == textToTranslate) {
            host.onCommitLiveTranslation(lastTranslation)
            translateBuffer.clear()
            lastObservedTranslateInput = ""
            lastTranslatedSourceText = ""
            lastTranslation = ""
            renderInlineTexts()
            return
        } else {
            commitToHostNow = true
        }
        mainHandler.removeCallbacks(translateDebounceRunnable)
        executeLiveTranslation(textToTranslate, commitOnComplete = commitToHostNow)
    }

    internal fun cacheKeyForTranslation(src: String, dst: String, text: String): String = "$src|$dst|$text"

    internal fun putCachedTranslation(src: String, dst: String, sourceText: String, translatedText: String) {
        synchronized(translationCache) {
            translationCache[cacheKeyForTranslation(src, dst, sourceText)] = translatedText
        }
    }

    internal fun getCachedTranslation(src: String, dst: String, sourceText: String): String? {
        synchronized(translationCache) {
            return translationCache[cacheKeyForTranslation(src, dst, sourceText)]
        }
    }

    private fun executeLiveTranslation(sourceSnapshot: String, commitOnComplete: Boolean) {
        val cached = getCachedTranslation(srcLang, dstLang, sourceSnapshot)
        if (!cached.isNullOrEmpty()) {
            lastTranslation = cached
            lastTranslatedSourceText = sourceSnapshot
            if (commitOnComplete) {
                host.onCommitLiveTranslation(cached)
                translateBuffer.clear()
                lastObservedTranslateInput = ""
                lastTranslatedSourceText = ""
                lastTranslation = ""
                renderInlineTexts()
            } else if (translateBuffer.fullText().trim() == sourceSnapshot) {
                host.onUpdateLiveTranslationComposing(cached)
            }
            return
        }

        val apiKey = KeyboardPrefs.getApiKey(context)
        if (apiKey.isEmpty()) {
            if (!isTranslateMissingKeyWarned || commitOnComplete) {
                isTranslateMissingKeyWarned = true
                Toast.makeText(context, "Chưa có Gemini API key. Mở app LightKeyboard để nhập key.", Toast.LENGTH_LONG).show()
            }
            return
        }

        translateCancelHandle?.cancel()
        val cancelHandle = GeminiClient.CancelHandle()
        translateCancelHandle = cancelHandle
        val reqSeq = ++translateRequestSeq
        isTranslating = true

        val apiSourceLang = if (srcLang == "Phát hiện ngôn ngữ") "Tự phát hiện" else srcLang
        val srcSnap = srcLang
        val dstSnap = dstLang
        Thread {
            val result = GeminiClient.translateFast(
                apiKey = apiKey,
                text = sourceSnapshot,
                sourceLang = apiSourceLang,
                targetLang = dstSnap,
                cancelHandle = cancelHandle
            )
            mainHandler.post {
                if (reqSeq != translateRequestSeq || !isTranslatePanelOpen) {
                    return@post
                }
                isTranslating = false
                result.fold(
                    onSuccess = { translated ->
                        val cleanOut = translated.trim()
                        if (cleanOut.isEmpty()) return@fold
                        putCachedTranslation(srcSnap, dstSnap, sourceSnapshot, cleanOut)
                        lastTranslation = cleanOut
                        lastTranslatedSourceText = sourceSnapshot
                        if (commitOnComplete) {
                            host.onCommitLiveTranslation(cleanOut)
                            translateBuffer.clear()
                            lastObservedTranslateInput = ""
                            lastTranslatedSourceText = ""
                            lastTranslation = ""
                            renderInlineTexts()
                        } else if (translateBuffer.fullText().trim() == sourceSnapshot) {
                            host.onUpdateLiveTranslationComposing(cleanOut)
                        }
                    },
                    onFailure = { err ->
                        if (!cancelHandle.isCancelled && commitOnComplete) {
                            Toast.makeText(context, err.message ?: "Lỗi dịch văn bản", Toast.LENGTH_LONG).show()
                        }
                    }
                )
            }
        }.apply { isDaemon = true }.start()
    }

    private fun saveTranslateLangs() {
        KeyboardPrefs.prefs(context).edit()
            .putString(KeyboardPrefs.KEY_TRANSLATE_SRC, srcLang)
            .putString(KeyboardPrefs.KEY_TRANSLATE_DST, dstLang)
            .apply()
    }

    private fun updateTranslateLabels() {
        if (::btnSrcLang.isInitialized) {
            btnSrcLang.text = srcLang
            val active = activeTranslateLangTarget == TranslateLangTarget.SOURCE
            val fill = if (active) palette.bgPill else palette.bgTile
            val fg = if (active) palette.fgPill else palette.textPrimary
            btnSrcLang.setTextColor(fg)
            btnSrcLang.background = GboardStyle.stateRounded(fill, palette.bgTilePressed, dp(20))
        }
        if (::btnDstLang.isInitialized) {
            btnDstLang.text = dstLang
            val active = activeTranslateLangTarget == TranslateLangTarget.TARGET
            val fill = if (active) palette.bgPill else palette.bgTile
            val fg = if (active) palette.fgPill else palette.textPrimary
            btnDstLang.setTextColor(fg)
            btnDstLang.background = GboardStyle.stateRounded(fill, palette.bgTilePressed, dp(20))
        }
    }

    private fun createTranslateLangPill(label: String, onClick: () -> Unit): Button {
        return Button(context).apply {
            text = label
            isAllCaps = false
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            background = GboardStyle.stateRounded(palette.bgTile, palette.bgTilePressed, dp(20))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { onClick() }
        }
    }

    // ------------------------------------------------------------------------
    // 6. Separated Gemini AI Chat Panel & NotebookLM Panel
    // ------------------------------------------------------------------------

    fun buildAiPanel(): LinearLayout = aiPanel.buildView()

    fun buildNotebookPanel(): LinearLayout = notebookHelper.buildPanel()

    fun buildBrowserPanel(): LinearLayout = browserPanel.buildPanel()

    fun refreshAiState() {
        aiPanel.refreshState()
    }

    fun resetAiTransientState() {
        aiPanel.resetTransientStateToChat()
    }

    fun refreshNotebookState() {
        notebookHelper.refreshUi()
    }

    fun onBrowserPanelOpened() {
        browserPanel.onPanelOpened()
    }

    fun onBrowserPanelClosed() {
        browserPanel.onPanelClosedOrHidden()
    }

    fun refreshBrowserState() {
        browserPanel.refreshState()
    }

    fun destroyBrowserPanel() {
        browserPanel.destroy()
    }

    fun stopInlineCursorBlink() {
        mainHandler.removeCallbacks(caretBlinkRunnable)
        isCaretVisible = true
    }

    fun refreshInlineDisplays(currentTarget: InputTarget) {
        inlineTarget = currentTarget
        mainHandler.removeCallbacks(caretBlinkRunnable)
        isCaretVisible = true
        renderInlineTexts()
        if (isInlineTarget(currentTarget)) {
            mainHandler.postDelayed(caretBlinkRunnable, 530L)
        }
    }

    private fun renderInlineTexts() {
        val density = context.resources.displayMetrics.density
        if (::translateInputDisplay.isInitialized) {
            val focused = inlineTarget == InputTarget.INLINE_TRANSLATE
            val rawTranslateText = translateBuffer.fullText()
            if (isTranslatePanelOpen && inlineTarget == InputTarget.INLINE_TRANSLATE) {
                handleTranslateBufferChange(rawTranslateText)
            }
            if (::btnClearTranslateInput.isInitialized) {
                btnClearTranslateInput.visibility = if (rawTranslateText.isNotEmpty()) View.VISIBLE else View.GONE
            }
            translateInputBox.background = GboardStyle.rounded(
                fillColor = palette.bgTile,
                radiusPx = dp(22),
                strokeColor = if (focused) palette.accentSoft else palette.borderSubtle,
                strokePx = dp(1)
            )
            val trEditSig = "${rawTranslateText.length}|${translateBuffer.caretIndex()}|$focused"
            translateInputDisplay.text = translateBuffer.toDisplaySpannable(
                hint = "Nhập văn bản để dịch",
                isFocused = focused,
                textColor = palette.textPrimary,
                hintColor = palette.textSecondary,
                caretColor = palette.accentSoft,
                caretVisible = isCaretVisible,
                density = density
            )
            if (trEditSig != lastTranslateEditSig) {
                lastTranslateEditSig = trEditSig
                if (::translateInputScroll.isInitialized) {
                    InlineTextBuffer.scrollToCursorLine(translateInputScroll, translateInputDisplay, translateBuffer)
                }
            }
        }

        aiPanel.renderInlineTexts(inlineTarget, isCaretVisible)
        notebookHelper.renderInlineText(
            focused = inlineTarget == InputTarget.INLINE_NOTEBOOK,
            caretVisible = isCaretVisible
        )
        browserPanel.renderInlineTexts(inlineTarget, isCaretVisible)
    }

    private fun createPillChip(label: String, bgColor: Int, fgColor: Int, onClick: () -> Unit): Button {
        return Button(context).apply {
            text = label
            isAllCaps = false
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            background = GboardStyle.stateRounded(bgColor, palette.bgTilePressed, dp(20))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { onClick() }
        }
    }

    private fun createSmallActionChip(label: String, bgColor: Int, fgColor: Int, onClick: () -> Unit): Button {
        return Button(context).apply {
            text = label
            isAllCaps = false
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            background = GboardStyle.stateRounded(bgColor, palette.bgTilePressed, dp(16))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setOnClickListener { onClick() }
        }
    }
}
