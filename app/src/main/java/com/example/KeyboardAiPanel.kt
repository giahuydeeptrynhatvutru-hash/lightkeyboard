package com.example

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class KeyboardAiPanel(
    private val context: Context,
    private val clipboardStore: ClipboardStore,
    private val getPalette: () -> KeyboardTheme.Palette,
    private val host: KeyboardFeaturePanels.HostCallbacks
) {

    enum class SubView {
        CHAT,
        OVERVIEW,
        SETTINGS
    }

    val promptBuffer = InlineTextBuffer()
    val instructionsBuffer = InlineTextBuffer()
    val renameBuffer = InlineTextBuffer()

    var currentSubView: SubView = SubView.CHAT
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeDotAnimators = mutableListOf<Animator>()

    private var activeConvoId: String = ""
    private var isPlusTrayOpen = false
    private var isClipboardPickerOpen = false
    private var selectedOverviewActionConvoId: String? = null
    private var renamingConvoId: String? = null
    private var settingsReturnView: SubView = SubView.CHAT

    private var isAiLoading = false
    private var loadingConvoId: String? = null
    private var activeCancelHandle: GeminiClient.CancelHandle? = null

    private var panelHeightDp = KeyboardPrefs.getAiHeightDp(context)
    private var dragStartRawY = 0f
    private var dragStartBodyPx = 0

    private var inlineTarget = KeyboardFeaturePanels.InputTarget.HOST_APP
    private var isCaretVisible = true
    private var lastRenderedChatKey: String? = null
    private var lastPendingAttKey: String? = null
    private var lastPlusTrayShown: Boolean? = null
    private var cachedIconColor: Int = Int.MIN_VALUE
    private var cachedInsertIcon: Drawable? = null
    private var cachedCopyIcon: Drawable? = null
    private var cachedRegenIcon: Drawable? = null
    private var cachedChatMenuIcon: Drawable? = null
    private var cachedBackChevronIcon: Drawable? = null

    // Views
    private lateinit var rootPanel: LinearLayout
    private lateinit var btnBackHeader: ImageButton
    private lateinit var headerTitlePill: TextView
    private lateinit var btnNewChatHeader: ImageButton
    private lateinit var btnSettingsHeader: ImageButton
    private lateinit var bodyFrame: FrameLayout

    // Chat Sub-View
    private lateinit var chatContainer: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var chatMessagesCol: LinearLayout
    private lateinit var pendingAttachmentsScroll: HorizontalScrollView
    private lateinit var pendingAttachmentsRow: LinearLayout
    private lateinit var clipboardChooserBox: LinearLayout
    private lateinit var clipboardChooserList: LinearLayout
    private lateinit var plusTrayRow: LinearLayout
    private lateinit var composerPill: LinearLayout
    private lateinit var btnPlusLeft: ImageButton
    private lateinit var promptScroll: MaxHeightScrollView
    private lateinit var promptDisplay: TextView
    private lateinit var btnSendStop: ImageButton
    private var lastPromptEditSig: String = ""

    // Overview Sub-View
    private lateinit var overviewScroll: ScrollView
    private lateinit var overviewContainer: LinearLayout
    private lateinit var renameBox: LinearLayout
    private lateinit var renameDisplay: TextView

    // Settings Sub-View
    private lateinit var settingsScroll: ScrollView
    private lateinit var settingsContainer: LinearLayout
    private lateinit var instructionsBox: LinearLayout
    private lateinit var instructionsDisplay: TextView
    private data class SettingsModelRow(
        val modelId: String,
        val row: LinearLayout,
        val label: TextView,
        val check: ImageView
    )
    private val settingsModelRows = mutableListOf<SettingsModelRow>()

    private fun dp(v: Int): Int = GboardStyle.dp(context, v)
    private val pal: KeyboardTheme.Palette get() = getPalette()

    fun buildView(): LinearLayout {
        settingsModelRows.clear()
        panelHeightDp = KeyboardPrefs.getAiHeightDp(context)
        instructionsBuffer.setText(KeyboardPrefs.getAiCustomInstructions(context))

        rootPanel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.bgSurface)
            setPadding(dp(10), dp(4), dp(10), dp(8))
        }

        // 1. Capped Smooth Drag Handle
        val dragStrip = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = dp(24)
            setPadding(0, dp(9), 0, dp(9))
            contentDescription = "Kéo để chỉnh chiều cao khung Gemini"
            setOnTouchListener { v, event ->
                val extraPx = dp(64)
                val minBodyPx = dp(KeyboardPrefs.MIN_AI_HEIGHT_DP) + extraPx
                val maxBodyPx = dp(KeyboardPrefs.maxSafeAiHeightDp(context)) + extraPx
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                        dragStartRawY = event.rawY
                        dragStartBodyPx = (if (bodyFrame.height > 0) bodyFrame.height else (bodyFrame.layoutParams?.height ?: dp(panelHeightDp + 64)))
                            .coerceIn(minBodyPx, maxBodyPx)
                        val chromePx = (rootPanel.height - dragStartBodyPx).coerceAtLeast(dp(84))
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
                        panelHeightDp = ((finalPx / density).roundToInt() - 64)
                            .coerceIn(KeyboardPrefs.MIN_AI_HEIGHT_DP, KeyboardPrefs.maxSafeAiHeightDp(context))
                        KeyboardPrefs.setAiHeightDp(context, panelHeightDp)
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

        // 2. Top Bar: [≡ / <]   Centered Borderless Title   [+ (only Overview)] [⚙]
        val header = FrameLayout(context).apply {
            setPadding(0, 0, 0, dp(4))
        }

        btnBackHeader = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.CHAT_MENU, pal.textPrimary, dp(20)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Đoạn chat"
            setOnClickListener {
                if (currentSubView == SubView.CHAT) {
                    switchSubView(SubView.OVERVIEW)
                } else {
                    handleBackPressed()
                }
            }
        }
        header.addView(btnBackHeader, FrameLayout.LayoutParams(
            dp(36),
            dp(36),
            Gravity.START or Gravity.CENTER_VERTICAL
        ))

        headerTitlePill = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            background = null
            isClickable = false
            isFocusable = false
            setPadding(dp(44), dp(4), dp(44), dp(4))
        }
        header.addView(headerTitlePill, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))

        val rightActions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        btnNewChatHeader = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.PLUS, pal.textPrimary, dp(19)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(pal.bgTile, pal.bgTilePressed)
            contentDescription = "Cuộc trò chuyện mới"
            visibility = View.GONE
            setOnClickListener { startNewConversation() }
        }
        rightActions.addView(btnNewChatHeader, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
            marginEnd = dp(4)
        })

        btnSettingsHeader = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.SETTINGS, pal.textPrimary, dp(19)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Cài đặt Gemini"
            setOnClickListener {
                if (currentSubView == SubView.SETTINGS) {
                    switchSubView(settingsReturnView)
                } else {
                    settingsReturnView = currentSubView
                    instructionsBuffer.setText(KeyboardPrefs.getAiCustomInstructions(context))
                    switchSubView(SubView.SETTINGS)
                }
            }
        }
        rightActions.addView(btnSettingsHeader, LinearLayout.LayoutParams(dp(36), dp(36)))

        header.addView(rightActions, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(36),
            Gravity.END or Gravity.CENTER_VERTICAL
        ))
        rootPanel.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(40)
        ))

        // 3. Body Container
        bodyFrame = FrameLayout(context)
        chatContainer = buildChatSubView()
        overviewScroll = buildOverviewSubView()
        settingsScroll = buildSettingsSubView()

        val match = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        bodyFrame.addView(chatContainer, match)
        bodyFrame.addView(overviewScroll, match)
        bodyFrame.addView(settingsScroll, match)

        rootPanel.addView(bodyFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(panelHeightDp + 64)
        ))

        refreshState()
        return rootPanel
    }

    private fun buildChatSubView(): LinearLayout {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        chatScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            isVerticalFadingEdgeEnabled = false
        }
        chatMessagesCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(2), dp(2), dp(2), dp(6))
        }
        chatScroll.addView(chatMessagesCol)
        container.addView(chatScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        // Pending attachment chips
        pendingAttachmentsScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            setPadding(0, dp(4), 0, dp(2))
        }
        pendingAttachmentsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        pendingAttachmentsScroll.addView(pendingAttachmentsRow)
        container.addView(pendingAttachmentsScroll)

        // Inline Clipboard attachment chooser (when user taps Clipboard in '+' tray)
        clipboardChooserBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GboardStyle.rounded(pal.bgCanvas, dp(12), pal.borderSubtle, dp(1))
            setPadding(dp(8), dp(6), dp(8), dp(6))
            visibility = View.GONE
        }
        val chooserHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(2), dp(4))
        }
        chooserHeader.addView(TextView(context).apply {
            text = "Chọn mục Clipboard để đính kèm"
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        chooserHeader.addView(TextView(context).apply {
            text = "Đóng"
            setTextColor(pal.accentSoft)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(6), dp(2), dp(6), dp(2))
            setOnClickListener {
                isClipboardPickerOpen = false
                renderClipboardChooser()
            }
        })
        clipboardChooserBox.addView(chooserHeader)
        val chooserScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
        }
        clipboardChooserList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        chooserScroll.addView(clipboardChooserList)
        clipboardChooserBox.addView(chooserScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(92)
        ))
        container.addView(clipboardChooserBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(4)
            bottomMargin = dp(4)
        })

        // 3-item Compact Icon-Only '+' Attachment Tray (tucked on the LEFT): Ảnh, Tệp, Clipboard
        plusTrayRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(2), dp(2), dp(2), dp(4))
        }
        plusTrayRow.addView(
            createAttachmentIconButton(GboardIcons.Type.IMAGE, "Ảnh") {
                isPlusTrayOpen = false
                isClipboardPickerOpen = false
                updatePlusTrayVisibility()
                launchAttachmentPicker(AttachmentPickerActivity.KIND_IMAGE)
            },
            LinearLayout.LayoutParams(dp(44), dp(38)).apply { marginEnd = dp(8) }
        )
        plusTrayRow.addView(
            createAttachmentIconButton(GboardIcons.Type.PAPERCLIP, "Tệp") {
                isPlusTrayOpen = false
                isClipboardPickerOpen = false
                updatePlusTrayVisibility()
                launchAttachmentPicker(AttachmentPickerActivity.KIND_FILE)
            },
            LinearLayout.LayoutParams(dp(44), dp(38)).apply { marginEnd = dp(8) }
        )
        plusTrayRow.addView(
            createAttachmentIconButton(GboardIcons.Type.CLIPBOARD, "Clipboard") {
                isPlusTrayOpen = false
                isClipboardPickerOpen = !isClipboardPickerOpen
                updatePlusTrayVisibility()
                renderClipboardChooser()
            },
            LinearLayout.LayoutParams(dp(44), dp(38))
        )
        container.addView(plusTrayRow)

        // Pill Composer Bar: [+] on LEFT + Inline Input + [↑ / ■] on RIGHT
        composerPill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(5), dp(6), dp(5))
            setOnClickListener {
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI)
            }
        }

        btnPlusLeft = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.PLUS, pal.textPrimary, dp(18)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(pal.bgFuncKey, pal.bgFuncPressed)
            contentDescription = "Đính kèm Ảnh, Tệp hoặc Clipboard"
            setOnClickListener {
                isPlusTrayOpen = !isPlusTrayOpen
                if (!isPlusTrayOpen) isClipboardPickerOpen = false
                updatePlusTrayVisibility()
                renderClipboardChooser()
            }
        }
        composerPill.addView(btnPlusLeft, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
            marginEnd = dp(8)
        })

        promptScroll = MaxHeightScrollView(context, dp(96))
        promptDisplay = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = Int.MAX_VALUE
            ellipsize = null
            setPadding(0, dp(4), dp(6), dp(4))
        }
        InlineTextBuffer.attachInteractivePromptBehavior(
            scrollView = promptScroll,
            displayView = promptDisplay,
            buffer = promptBuffer,
            isFocusedProvider = { inlineTarget == KeyboardFeaturePanels.InputTarget.INLINE_AI },
            onActivateAndTap = {
                if (inlineTarget != KeyboardFeaturePanels.InputTarget.INLINE_AI) {
                    host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI)
                }
            },
            onCursorChanged = {
                renderInlineTexts(KeyboardFeaturePanels.InputTarget.INLINE_AI, true)
            }
        )
        promptScroll.addView(promptDisplay, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        composerPill.addView(promptScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        btnSendStop = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Gửi"
            setOnClickListener {
                if (isAiLoading) {
                    stopGeneration()
                } else {
                    sendMessage()
                }
            }
        }
        composerPill.addView(btnSendStop, LinearLayout.LayoutParams(dp(34), dp(34)))
        container.addView(composerPill, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dp(4)
        })

        updateSendButtonState()
        return container
    }

    private fun buildOverviewSubView(): ScrollView {
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            isVerticalFadingEdgeEnabled = false
            visibility = View.GONE
        }
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(6))
        }

        // Inline Rename Bar (revealed only when user chooses Đổi tên after long-press)
        renameBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GboardStyle.rounded(pal.bgCanvas, dp(12), pal.accentSoft, dp(1))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = View.GONE
        }
        renameBox.addView(TextView(context).apply {
            text = "Đổi tên cuộc trò chuyện (gõ trực tiếp từ bàn phím)"
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(0, 0, 0, dp(4))
        })
        val renameRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        renameDisplay = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.START
            background = GboardStyle.rounded(pal.bgTile, dp(10), pal.borderSubtle, dp(1))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener {
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI_RENAME)
            }
        }
        renameRow.addView(renameDisplay, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        })
        renameRow.addView(createCompactPill("Lưu", pal.accent, Color.WHITE) {
            commitRename()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply {
            marginEnd = dp(4)
        })
        renameRow.addView(createCompactPill("Huỷ", pal.bgTile, pal.textSecondary) {
            cancelRename()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)))
        renameBox.addView(renameRow)
        wrapper.addView(renameBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        overviewContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        wrapper.addView(overviewContainer)
        scroll.addView(wrapper)
        return scroll
    }

    private fun buildSettingsSubView(): ScrollView {
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            isVerticalFadingEdgeEnabled = false
            visibility = View.GONE
        }
        settingsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(8))
        }
        scroll.addView(settingsContainer)
        return scroll
    }

    private fun applyBodyHeight() {
        if (!::bodyFrame.isInitialized) return
        val maxSafe = KeyboardPrefs.maxSafeAiHeightDp(context)
        panelHeightDp = KeyboardPrefs.getAiHeightDp(context).coerceIn(KeyboardPrefs.MIN_AI_HEIGHT_DP, maxSafe)
        val lp = bodyFrame.layoutParams ?: return
        val targetPx = dp(panelHeightDp + 64)
        if (lp.height != targetPx) {
            lp.height = targetPx
            bodyFrame.layoutParams = lp
        }
    }

    fun refreshState() {
        if (!::rootPanel.isInitialized) return
        applyBodyHeight()
        val convo = AiChatStore.getOrCreateActiveConversation(context)
        activeConvoId = convo.id
        if (currentSubView == SubView.SETTINGS) {
            instructionsBuffer.setText(KeyboardPrefs.getAiCustomInstructions(context))
        }
        renderSubView()
    }

    fun getCurrentTitleText(): String {
        val convo = AiChatStore.getConversation(context, activeConvoId)
            ?: AiChatStore.getOrCreateActiveConversation(context)
        return convo.title
    }

    fun switchSubView(target: SubView) {
        currentSubView = target
        if (target != SubView.OVERVIEW) {
            selectedOverviewActionConvoId = null
            if (renamingConvoId != null) {
                renamingConvoId = null
                renameBuffer.clear()
            }
        }
        when (target) {
            SubView.CHAT -> host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI)
            SubView.OVERVIEW -> {
                if (renamingConvoId != null) {
                    host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI_RENAME)
                } else {
                    host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
                }
            }
            SubView.SETTINGS -> host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI_INSTRUCTIONS)
        }
        renderSubView()
    }

    fun resetTransientStateToChat() {
        val alreadyCleanChat = currentSubView == SubView.CHAT &&
            settingsReturnView == SubView.CHAT &&
            !isPlusTrayOpen &&
            !isClipboardPickerOpen &&
            selectedOverviewActionConvoId == null &&
            renamingConvoId == null
        if (alreadyCleanChat) {
            return
        }
        currentSubView = SubView.CHAT
        settingsReturnView = SubView.CHAT
        isPlusTrayOpen = false
        isClipboardPickerOpen = false
        selectedOverviewActionConvoId = null
        if (renamingConvoId != null) {
            renamingConvoId = null
            renameBuffer.clear()
        }
        if (::rootPanel.isInitialized) {
            renderSubView()
        }
    }

    private fun handleBackPressed() {
        when (currentSubView) {
            SubView.CHAT, SubView.OVERVIEW -> {
                isPlusTrayOpen = false
                isClipboardPickerOpen = false
                selectedOverviewActionConvoId = null
                renamingConvoId = null
                host.onCloseTopPanel()
            }
            SubView.SETTINGS -> switchSubView(settingsReturnView)
        }
    }

    fun startNewConversation() {
        if (isAiLoading) stopGeneration()
        val created = AiChatStore.createNewConversation(context)
        activeConvoId = created.id
        isPlusTrayOpen = false
        isClipboardPickerOpen = false
        selectedOverviewActionConvoId = null
        renamingConvoId = null
        switchSubView(SubView.CHAT)
    }

    private fun renderSubView() {
        val convo = AiChatStore.getConversation(context, activeConvoId)
            ?: AiChatStore.getOrCreateActiveConversation(context).also { activeConvoId = it.id }

        chatContainer.visibility = if (currentSubView == SubView.CHAT) View.VISIBLE else View.GONE
        overviewScroll.visibility = if (currentSubView == SubView.OVERVIEW) View.VISIBLE else View.GONE
        settingsScroll.visibility = if (currentSubView == SubView.SETTINGS) View.VISIBLE else View.GONE

        // Top Bar adapts cleanly: NO '+' inside CHAT, '+' ONLY in OVERVIEW, '<' close button in OVERVIEW
        btnNewChatHeader.visibility = if (currentSubView == SubView.OVERVIEW) View.VISIBLE else View.GONE
        btnSettingsHeader.visibility = if (currentSubView == SubView.SETTINGS) View.GONE else View.VISIBLE

        when (currentSubView) {
            SubView.CHAT -> {
                ensureCachedPanelIcons()
                btnBackHeader.setImageDrawable(cachedChatMenuIcon)
                btnBackHeader.contentDescription = "Đoạn chat"
                headerTitlePill.setPadding(dp(44), dp(4), dp(44), dp(4))
                headerTitlePill.text = convo.title
                headerTitlePill.background = null
                headerTitlePill.setTextColor(pal.textPrimary)
                renderChatMessages()
                renderPendingAttachments()
                updatePlusTrayVisibility()
                renderClipboardChooser()
            }
            SubView.OVERVIEW -> {
                ensureCachedPanelIcons()
                btnBackHeader.setImageDrawable(cachedBackChevronIcon)
                btnBackHeader.contentDescription = "Đóng Gemini"
                headerTitlePill.setPadding(dp(80), dp(4), dp(80), dp(4))
                headerTitlePill.text = "Đoạn chat"
                headerTitlePill.background = null
                headerTitlePill.setTextColor(pal.textPrimary)
                renderOverviewList()
            }
            SubView.SETTINGS -> {
                ensureCachedPanelIcons()
                btnBackHeader.setImageDrawable(cachedBackChevronIcon)
                btnBackHeader.contentDescription = "Quay lại"
                headerTitlePill.setPadding(dp(44), dp(4), dp(44), dp(4))
                headerTitlePill.text = "Cài đặt Gemini"
                headerTitlePill.background = null
                headerTitlePill.setTextColor(pal.textPrimary)
                renderSettingsView()
            }
        }
        renderInlineTexts(inlineTarget, isCaretVisible)
    }

    fun renderInlineTexts(target: KeyboardFeaturePanels.InputTarget, caretVisible: Boolean) {
        inlineTarget = target
        isCaretVisible = caretVisible
        val density = context.resources.displayMetrics.density

        if (::promptDisplay.isInitialized) {
            val focused = target == KeyboardFeaturePanels.InputTarget.INLINE_AI
            composerPill.background = GboardStyle.rounded(
                fillColor = pal.bgTile,
                radiusPx = dp(24),
                strokeColor = if (focused) pal.accentSoft else pal.borderSubtle,
                strokePx = if (focused) dp(2) else dp(1)
            )
            val editSig = "${promptBuffer.fullText().length}|${promptBuffer.caretIndex()}|$focused"
            promptDisplay.text = promptBuffer.toDisplaySpannable(
                hint = "Trò chuyện với Gemini",
                isFocused = focused,
                textColor = pal.textPrimary,
                hintColor = pal.textSecondary,
                caretColor = pal.accentSoft,
                caretVisible = caretVisible,
                density = density
            )
            if (editSig != lastPromptEditSig) {
                lastPromptEditSig = editSig
                if (::promptScroll.isInitialized) {
                    InlineTextBuffer.scrollToCursorLine(promptScroll, promptDisplay, promptBuffer)
                }
            }
        }

        if (::instructionsDisplay.isInitialized) {
            val focused = target == KeyboardFeaturePanels.InputTarget.INLINE_AI_INSTRUCTIONS
            instructionsBox.background = GboardStyle.rounded(
                fillColor = pal.bgTile,
                radiusPx = dp(12),
                strokeColor = if (focused) pal.accentSoft else pal.borderSubtle,
                strokePx = if (focused) dp(2) else dp(1)
            )
            instructionsDisplay.text = instructionsBuffer.toDisplaySpannable(
                hint = "Ví dụ: Luôn trả lời ngắn gọn",
                isFocused = focused,
                textColor = pal.textPrimary,
                hintColor = pal.textSecondary,
                caretColor = pal.accentSoft,
                caretVisible = caretVisible,
                density = density
            )
        }

        if (::renameDisplay.isInitialized) {
            val focused = target == KeyboardFeaturePanels.InputTarget.INLINE_AI_RENAME
            renameDisplay.background = GboardStyle.rounded(
                fillColor = pal.bgTile,
                radiusPx = dp(10),
                strokeColor = if (focused) pal.accentSoft else pal.borderSubtle,
                strokePx = if (focused) dp(2) else dp(1)
            )
            renameDisplay.text = renameBuffer.toDisplaySpannable(
                hint = "Nhập tên đoạn chat...",
                isFocused = focused,
                textColor = pal.textPrimary,
                hintColor = pal.textSecondary,
                caretColor = pal.accentSoft,
                caretVisible = caretVisible,
                density = density
            )
        }
    }

    private fun updatePlusTrayVisibility() {
        if (!::plusTrayRow.isInitialized) return
        val targetVis = if (isPlusTrayOpen) View.VISIBLE else View.GONE
        if (plusTrayRow.visibility != targetVis) {
            plusTrayRow.visibility = targetVis
        }
        if (lastPlusTrayShown == isPlusTrayOpen) return
        lastPlusTrayShown = isPlusTrayOpen
        btnPlusLeft.background = GboardStyle.circleState(
            if (isPlusTrayOpen) pal.bgPill else pal.bgFuncKey,
            pal.bgFuncPressed
        )
        btnPlusLeft.setImageDrawable(
            GboardIcons.drawable(
                if (isPlusTrayOpen) GboardIcons.Type.CLOSE else GboardIcons.Type.PLUS,
                if (isPlusTrayOpen) pal.fgPill else pal.textPrimary,
                dp(17)
            )
        )
    }

    fun renderPendingAttachments() {
        if (!::pendingAttachmentsRow.isInitialized) return
        val list = AiChatStore.getPendingAttachments(context)
        val attKey = list.joinToString("|") { it.id }
        if (attKey == lastPendingAttKey) {
            val expectedVis = if (list.isEmpty()) View.GONE else View.VISIBLE
            if (pendingAttachmentsScroll.visibility != expectedVis) {
                pendingAttachmentsScroll.visibility = expectedVis
            }
            return
        }
        lastPendingAttKey = attKey
        pendingAttachmentsRow.removeAllViews()
        if (list.isEmpty()) {
            pendingAttachmentsScroll.visibility = View.GONE
            return
        }
        pendingAttachmentsScroll.visibility = View.VISIBLE
        for (att in list) {
            val prefix = when (att.kind) {
                AiAttachmentKind.IMAGE -> "🖼 "
                AiAttachmentKind.FILE -> "📎 "
                AiAttachmentKind.CLIPBOARD -> "📋 "
            }
            val chip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GboardStyle.rounded(pal.bgTile, dp(14), pal.accentSoft, dp(1))
                setPadding(dp(10), dp(4), dp(8), dp(4))
            }
            chip.addView(TextView(context).apply {
                text = (prefix + att.label).take(26)
                setTextColor(pal.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            chip.addView(TextView(context).apply {
                text = "  ✕"
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(typeface, Typeface.BOLD)
                setOnClickListener {
                    AiChatStore.removePendingAttachment(context, att.id)
                    renderPendingAttachments()
                }
            })
            pendingAttachmentsRow.addView(chip, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) })
        }
    }

    private fun renderClipboardChooser() {
        if (!::clipboardChooserBox.isInitialized) return
        if (!isClipboardPickerOpen) {
            clipboardChooserBox.visibility = View.GONE
            return
        }
        clipboardChooserBox.visibility = View.VISIBLE
        clipboardChooserList.removeAllViews()
        if (clipboardStore.items.isEmpty()) {
            clipboardChooserList.addView(TextView(context).apply {
                text = "Bảng nhớ tạm đang trống."
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(6), dp(10), dp(6), dp(10))
            })
            return
        }
        for (item in clipboardStore.items.take(8)) {
            val row = TextView(context).apply {
                text = item.text.replace('\n', ' ').trim()
                setTextColor(pal.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                background = GboardStyle.stateRounded(pal.bgTile, pal.bgTilePressed, dp(8))
                setPadding(dp(10), dp(7), dp(10), dp(7))
                setOnClickListener {
                    val clean = item.text.trim()
                    if (clean.isNotEmpty()) {
                        AiChatStore.addPendingAttachment(
                            context,
                            AiAttachmentData(
                                kind = AiAttachmentKind.CLIPBOARD,
                                label = clean.take(24),
                                mimeType = "text/plain",
                                textContent = clean
                            )
                        )
                        isClipboardPickerOpen = false
                        renderClipboardChooser()
                        renderPendingAttachments()
                    }
                }
            }
            clipboardChooserList.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) })
        }
    }

    private fun renderChatMessages() {
        if (!::chatMessagesCol.isInitialized) return
        val convo = AiChatStore.getConversation(context, activeConvoId)
            ?: AiChatStore.getOrCreateActiveConversation(context)
        val showTyping = isAiLoading && loadingConvoId == convo.id
        val lastMsg = convo.messages.lastOrNull()
        val chatKey = "${convo.id}|${convo.messages.size}|${lastMsg?.id.orEmpty()}|${lastMsg?.text?.length ?: 0}|$showTyping"
        if (chatKey == lastRenderedChatKey && chatMessagesCol.childCount > 0) {
            return
        }
        lastRenderedChatKey = chatKey
        stopDotAnimations()
        chatMessagesCol.removeAllViews()

        if (convo.messages.isEmpty() && !showTyping) {
            chatMessagesCol.addView(TextView(context).apply {
                text = "Gửi tin nhắn để bắt đầu cuộc trò chuyện. Cuộc hội thoại sẽ được lưu trên thiết bị của bạn."
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(28), dp(20), dp(18))
            })
            return
        }

        for (msg in convo.messages) {
            if (msg.role == "user") {
                val outer = FrameLayout(context)
                val userCard = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GboardStyle.rounded(pal.accent, dp(16))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }
                if (msg.attachments.isNotEmpty()) {
                    val attSummary = msg.attachments.joinToString(" • ") { a ->
                        when (a.kind) {
                            AiAttachmentKind.IMAGE -> "🖼 ${a.label}"
                            AiAttachmentKind.FILE -> "📎 ${a.label}"
                            AiAttachmentKind.CLIPBOARD -> "📋 ${a.label}"
                        }
                    }
                    userCard.addView(TextView(context).apply {
                        text = attSummary
                        setTextColor(Color.argb(220, 255, 255, 255))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(0, 0, 0, dp(3))
                    })
                }
                if (msg.text.isNotBlank()) {
                    userCard.addView(TextView(context).apply {
                        text = msg.text
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    })
                }
                outer.addView(userCard, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.END
                ))
                chatMessagesCol.addView(outer, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) })
            } else {
                val aiBlock = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(2), dp(2), dp(4), dp(2))
                }
                NotebookTextFormatter.renderFormattedReply(
                    context = context,
                    parent = aiBlock,
                    raw = msg.text,
                    textColor = pal.textPrimary,
                    secondaryColor = pal.textSecondary,
                    dividerColor = pal.borderSubtle,
                    citationColor = pal.accentSoft,
                    isError = msg.isError,
                    errorBgColor = GboardStyle.errorBg,
                    errorTextColor = GboardStyle.errorText
                )

                // 3 Icon-Only Action Buttons below completed non-error AI reply (Chèn, Sao chép, Trả lời lại)
                if (!msg.isError) {
                    val actionsRow = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(4), 0, dp(2))
                    }
                    val btnInsert = createReplyIconButton(GboardIcons.Type.INSERT_TEXT, "Chèn") {
                        host.onCommitToHost(NotebookTextFormatter.stripMarkdownForInsert(msg.text))
                    }
                    val btnCopy = createReplyIconButton(GboardIcons.Type.COPY, "Sao chép") {
                        copyTextToClipboard(msg.text)
                    }
                    val btnRegen = createReplyIconButton(GboardIcons.Type.REGENERATE, "Yêu cầu trả lời lại") {
                        regenerateReply(msg.id)
                    }
                    actionsRow.addView(btnInsert, LinearLayout.LayoutParams(dp(44), dp(38)).apply { marginEnd = dp(8) })
                    actionsRow.addView(btnCopy, LinearLayout.LayoutParams(dp(44), dp(38)).apply { marginEnd = dp(8) })
                    actionsRow.addView(btnRegen, LinearLayout.LayoutParams(dp(44), dp(38)))
                    aiBlock.addView(actionsRow)
                }

                chatMessagesCol.addView(aiBlock, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) })
            }
        }

        if (showTyping) {
            chatMessagesCol.addView(buildTypingIndicatorBubble(), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }

        chatScroll.post {
            try {
                if (chatMessagesCol.childCount > 0) {
                    chatScroll.fullScroll(View.FOCUS_DOWN)
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun renderOverviewList() {
        if (!::overviewContainer.isInitialized) return
        overviewContainer.removeAllViews()

        if (renamingConvoId != null) {
            renameBox.visibility = View.VISIBLE
        } else {
            renameBox.visibility = View.GONE
        }

        val list = AiChatStore.loadAll(context).filter { it.messages.isNotEmpty() || it.isCustomTitle }
        if (list.isEmpty()) {
            overviewContainer.addView(TextView(context).apply {
                text = "Chưa có cuộc trò chuyện nào"
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(40), dp(16), dp(40))
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            return
        }

        for (convo in list) {
            val isSelectedForActions = selectedOverviewActionConvoId == convo.id
            val isCurrent = convo.id == activeConvoId

            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GboardStyle.stateRounded(
                    if (isCurrent) pal.bgTile else pal.bgCanvas,
                    pal.bgTilePressed,
                    dp(12),
                    if (isSelectedForActions || isCurrent) pal.accentSoft else pal.borderSubtle,
                    dp(1)
                )
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (isSelectedForActions) {
                        selectedOverviewActionConvoId = null
                        renderOverviewList()
                    } else {
                        activeConvoId = convo.id
                        AiChatStore.setActiveConversationId(context, convo.id)
                        switchSubView(SubView.CHAT)
                    }
                }
                setOnLongClickListener {
                    selectedOverviewActionConvoId = if (isSelectedForActions) null else convo.id
                    renderOverviewList()
                    true
                }
            }

            card.addView(TextView(context).apply {
                text = convo.title
                setTextColor(pal.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            card.addView(TextView(context).apply {
                text = AiChatStore.formatRelativeTime(convo.updatedAt)
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setPadding(0, dp(2), 0, 0)
            })

            if (isSelectedForActions) {
                val actionRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.END
                    setPadding(0, dp(8), 0, 0)
                }
                actionRow.addView(createCompactPill("Đổi tên", pal.bgPill, pal.fgPill) {
                    renamingConvoId = convo.id
                    renameBuffer.setText(convo.title)
                    selectedOverviewActionConvoId = null
                    host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI_RENAME)
                    renderOverviewList()
                    renderInlineTexts(KeyboardFeaturePanels.InputTarget.INLINE_AI_RENAME, isCaretVisible)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply {
                    marginEnd = dp(6)
                })
                actionRow.addView(createCompactPill("Xoá", GboardStyle.errorBg, GboardStyle.errorText) {
                    AiChatStore.deleteConversation(context, convo.id)
                    selectedOverviewActionConvoId = null
                    val next = AiChatStore.getOrCreateActiveConversation(context)
                    activeConvoId = next.id
                    renderOverviewList()
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)))
                card.addView(actionRow)
            }

            overviewContainer.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }
    }

    private fun renderSettingsView() {
        if (!::settingsContainer.isInitialized) return
        if (settingsContainer.childCount > 0 && settingsModelRows.isNotEmpty()) {
            updateSettingsModelSelectionUi()
            return
        }

        settingsContainer.removeAllViews()
        settingsModelRows.clear()

        settingsContainer.addView(TextView(context).apply {
            text = "Chọn Model Gemini"
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(2), 0, dp(2), dp(6))
        })

        for ((modelId, labelText) in KeyboardPrefs.GEMINI_MODEL_OPTIONS) {
            lateinit var labelTv: TextView
            lateinit var checkIv: ImageView
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(9), dp(12), dp(9))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    KeyboardPrefs.setGeminiModel(context, modelId)
                    updateSettingsModelSelectionUi()
                }
            }
            labelTv = TextView(context).apply {
                text = labelText
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            }
            row.addView(labelTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            checkIv = ImageView(context).apply {
                setImageDrawable(GboardIcons.drawable(GboardIcons.Type.CHECK, pal.fgPill, dp(16)))
            }
            row.addView(checkIv, LinearLayout.LayoutParams(dp(18), dp(18)))
            settingsModelRows.add(SettingsModelRow(modelId, row, labelTv, checkIv))
            settingsContainer.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(5) })
        }
        updateSettingsModelSelectionUi()

        settingsContainer.addView(TextView(context).apply {
            text = "Hướng dẫn tuỳ chỉnh"
            setTextColor(pal.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(2), dp(8), dp(2), dp(6))
        })

        instructionsBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI_INSTRUCTIONS)
            }
        }
        val instScroll = MaxHeightScrollView(context, dp(88))
        instructionsDisplay = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            minLines = 2
            maxLines = Int.MAX_VALUE
            ellipsize = null
        }
        InlineTextBuffer.attachInteractivePromptBehavior(
            scrollView = instScroll,
            displayView = instructionsDisplay,
            buffer = instructionsBuffer,
            isFocusedProvider = { inlineTarget == KeyboardFeaturePanels.InputTarget.INLINE_AI_INSTRUCTIONS },
            onActivateAndTap = {
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_AI_INSTRUCTIONS)
            },
            onCursorChanged = {
                renderInlineTexts(KeyboardFeaturePanels.InputTarget.INLINE_AI_INSTRUCTIONS, true)
            }
        )
        instScroll.addView(instructionsDisplay, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        instructionsBox.addView(instScroll)
        settingsContainer.addView(instructionsBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        btnRow.addView(createCompactPill("Xoá", pal.bgTile, pal.textSecondary) {
            instructionsBuffer.clear()
            KeyboardPrefs.setAiCustomInstructions(context, "")
            renderInlineTexts(KeyboardFeaturePanels.InputTarget.INLINE_AI_INSTRUCTIONS, isCaretVisible)
            Toast.makeText(context, "Đã xoá hướng dẫn tuỳ chỉnh", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply { marginEnd = dp(6) })
        btnRow.addView(createCompactPill("Lưu", pal.accent, Color.WHITE) {
            saveCustomInstructions()
            switchSubView(settingsReturnView)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)))
        settingsContainer.addView(btnRow)
    }

    private fun updateSettingsModelSelectionUi() {
        val selectedModel = KeyboardPrefs.getGeminiModel(context)
        for (entry in settingsModelRows) {
            val selected = entry.modelId == selectedModel
            entry.row.background = GboardStyle.stateRounded(
                if (selected) pal.bgPill else pal.bgTile,
                pal.bgTilePressed,
                dp(12),
                if (selected) pal.accentSoft else pal.borderSubtle,
                dp(1)
            )
            entry.label.setTextColor(if (selected) pal.fgPill else pal.textPrimary)
            entry.label.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
            entry.check.visibility = if (selected) View.VISIBLE else View.GONE
        }
    }

    fun saveCustomInstructions() {
        instructionsBuffer.finishComposing()
        KeyboardPrefs.setAiCustomInstructions(context, instructionsBuffer.fullText())
        Toast.makeText(context, "Đã lưu hướng dẫn tuỳ chỉnh", Toast.LENGTH_SHORT).show()
    }

    private fun commitRename() {
        val id = renamingConvoId ?: return
        renameBuffer.finishComposing()
        val newTitle = renameBuffer.fullText().trim()
        if (newTitle.isNotEmpty()) {
            AiChatStore.renameConversation(context, id, newTitle)
        }
        renamingConvoId = null
        renameBuffer.clear()
        host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
        renderOverviewList()
        if (id == activeConvoId && ::headerTitlePill.isInitialized && currentSubView == SubView.CHAT) {
            headerTitlePill.text = getCurrentTitleText()
        }
    }

    private fun cancelRename() {
        renamingConvoId = null
        renameBuffer.clear()
        host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.HOST_APP)
        renderOverviewList()
    }

    fun handleEnterKeyForTarget(target: KeyboardFeaturePanels.InputTarget) {
        when (target) {
            KeyboardFeaturePanels.InputTarget.INLINE_AI -> sendMessage()
            KeyboardFeaturePanels.InputTarget.INLINE_AI_RENAME -> commitRename()
            KeyboardFeaturePanels.InputTarget.INLINE_AI_INSTRUCTIONS -> {
                saveCustomInstructions()
                switchSubView(settingsReturnView)
            }
            else -> Unit
        }
    }

    fun sendMessage(overridePrompt: String? = null) {
        if (isAiLoading) return
        val convo = AiChatStore.getConversation(context, activeConvoId)
            ?: AiChatStore.getOrCreateActiveConversation(context).also { activeConvoId = it.id }

        val apiKey = KeyboardPrefs.getApiKey(context)
        if (apiKey.isEmpty()) {
            val msg = "Chưa có Gemini API key. Hãy mở app LightKeyboard -> thẻ Gemini AI để nhập key."
            AiChatStore.appendMessage(context, convo.id, AiChatMessage(role = "model", text = msg, isError = true))
            renderChatMessages()
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            return
        }

        val pendingAtts = AiChatStore.getPendingAttachments(context)
        val question = if (overridePrompt != null) {
            overridePrompt.trim()
        } else {
            promptBuffer.finishComposing()
            val inline = promptBuffer.fullText().trim()
            if (inline.isNotEmpty()) {
                promptBuffer.clear()
                renderInlineTexts(inlineTarget, isCaretVisible)
                inline
            } else if (pendingAtts.isEmpty()) {
                host.onReadAndClearHostText().trim()
            } else {
                ""
            }
        }

        if (question.isEmpty() && pendingAtts.isEmpty()) {
            Toast.makeText(context, "Hãy nhập câu hỏi rồi bấm Gửi.", Toast.LENGTH_SHORT).show()
            return
        }

        val effectivePrompt = question.ifEmpty {
            if (pendingAtts.any { it.kind == AiAttachmentKind.IMAGE }) {
                "Hãy mô tả và phân tích chi tiết nội dung trong ảnh đính kèm."
            } else {
                "Hãy phân tích và tóm tắt nội dung tệp đính kèm này."
            }
        }

        if (pendingAtts.isNotEmpty()) {
            AiChatStore.clearPendingAttachments(context)
        }
        isPlusTrayOpen = false
        isClipboardPickerOpen = false
        updatePlusTrayVisibility()
        renderPendingAttachments()
        renderClipboardChooser()

        val priorTurns = convo.messages
            .filter { !it.isError }
            .takeLast(8)
            .map { GeminiClient.ChatTurn(it.role, it.text, it.attachments) }

        val userMsg = AiChatMessage(
            role = "user",
            text = effectivePrompt,
            attachments = pendingAtts
        )
        val updatedConvo = AiChatStore.appendMessage(context, convo.id, userMsg)
        activeConvoId = updatedConvo.id
        if (::headerTitlePill.isInitialized && currentSubView == SubView.CHAT) {
            headerTitlePill.text = updatedConvo.title
        }

        val requestTurns = priorTurns + GeminiClient.ChatTurn("user", effectivePrompt, pendingAtts)
        executeGeminiRequest(convo.id, requestTurns, replaceTargetMessageId = null)
    }

    private fun regenerateReply(modelMessageId: String) {
        if (isAiLoading) return
        val apiKey = KeyboardPrefs.getApiKey(context)
        if (apiKey.isEmpty()) {
            Toast.makeText(context, "Chưa có Gemini API key.", Toast.LENGTH_SHORT).show()
            return
        }
        val prep = AiChatStore.prepareRegenerateReply(context, activeConvoId, modelMessageId) ?: return
        val convo = prep.first
        val userMsg = prep.second
        val priorTurns = convo.messages
            .filter { !it.isError }
            .takeLast(8)
            .map { GeminiClient.ChatTurn(it.role, it.text, it.attachments) }
        val turns = if (priorTurns.lastOrNull()?.text == userMsg.text) {
            priorTurns
        } else {
            priorTurns + GeminiClient.ChatTurn("user", userMsg.text, userMsg.attachments)
        }
        executeGeminiRequest(convo.id, turns, replaceTargetMessageId = null)
    }

    private fun executeGeminiRequest(
        convoId: String,
        turns: List<GeminiClient.ChatTurn>,
        replaceTargetMessageId: String?
    ) {
        val apiKey = KeyboardPrefs.getApiKey(context)
        val modelId = KeyboardPrefs.getGeminiModel(context)
        val customInstructions = KeyboardPrefs.getAiCustomInstructions(context).ifBlank { null }
        val handle = GeminiClient.CancelHandle()

        activeCancelHandle = handle
        loadingConvoId = convoId
        isAiLoading = true
        updateSendButtonState()
        renderChatMessages()

        Thread {
            val result = GeminiClient.generateChatContent(
                apiKey = apiKey,
                modelId = modelId,
                turns = turns,
                systemInstruction = customInstructions,
                cancelHandle = handle
            )
            mainHandler.post {
                if (handle.isCancelled || activeCancelHandle !== handle) {
                    return@post
                }
                activeCancelHandle = null
                isAiLoading = false
                loadingConvoId = null
                updateSendButtonState()

                result.fold(
                    onSuccess = { reply ->
                        if (replaceTargetMessageId != null) {
                            AiChatStore.replaceMessageText(context, convoId, replaceTargetMessageId, reply, isError = false)
                        } else {
                            AiChatStore.appendMessage(
                                context,
                                convoId,
                                AiChatMessage(role = "model", text = reply)
                            )
                        }
                        renderChatMessages()
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "Lỗi gọi Gemini API"
                        AiChatStore.appendMessage(
                            context,
                            convoId,
                            AiChatMessage(role = "model", text = "Lỗi: $msg", isError = true)
                        )
                        renderChatMessages()
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                )
            }
        }.start()
    }

    fun stopGeneration() {
        val handle = activeCancelHandle
        activeCancelHandle = null
        handle?.cancel()
        if (isAiLoading) {
            isAiLoading = false
            loadingConvoId = null
            updateSendButtonState()
            renderChatMessages()
        }
    }

    private fun updateSendButtonState() {
        if (!::btnSendStop.isInitialized) return
        if (isAiLoading) {
            btnSendStop.setImageDrawable(createStopSquareDrawable())
            btnSendStop.background = GboardStyle.circleState(pal.accent, pal.bgTilePressed)
            btnSendStop.contentDescription = "Dừng trả lời"
        } else {
            btnSendStop.setImageDrawable(GboardIcons.drawable(GboardIcons.Type.SEND_UP, Color.WHITE, dp(18)))
            btnSendStop.background = GboardStyle.circleState(pal.accent, pal.bgTilePressed)
            btnSendStop.contentDescription = "Gửi"
        }
    }

    private fun createStopSquareDrawable(): Drawable {
        val half = dp(5).toFloat()
        val corner = dp(2).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val rect = RectF()
        return object : Drawable() {
            override fun draw(canvas: Canvas) {
                val cx = bounds.exactCenterX()
                val cy = bounds.exactCenterY()
                rect.set(cx - half, cy - half, cx + half, cy + half)
                canvas.drawRoundRect(rect, corner, corner, paint)
            }

            override fun setAlpha(alpha: Int) { paint.alpha = alpha }
            override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    private fun stopDotAnimations() {
        for (anim in activeDotAnimators) {
            anim.cancel()
        }
        activeDotAnimators.clear()
    }

    private fun buildTypingIndicatorBubble(): FrameLayout {
        val wrapper = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }
        val bubble = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            background = GboardStyle.rounded(pal.bgTile, dp(12), pal.borderSubtle, dp(1))
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        val dotHolder = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val dotSize = dp(7)
        val dotGap = dp(6)
        val bouncePx = dp(4).toFloat()
        val interpolator = AccelerateDecelerateInterpolator()
        for (idx in 0..2) {
            val dot = View(context).apply {
                background = GboardStyle.rounded(pal.textPrimary, dotSize)
                alpha = 0.45f
            }
            dotHolder.addView(dot, LinearLayout.LayoutParams(dotSize, dotSize).apply {
                if (idx < 2) marginEnd = dotGap
            })
            val anim = ObjectAnimator.ofPropertyValuesHolder(
                dot,
                PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, -bouncePx, 0f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0.4f, 1f, 0.4f)
            ).apply {
                duration = 660L
                startDelay = idx * 140L
                repeatCount = ValueAnimator.INFINITE
                this.interpolator = interpolator
            }
            anim.start()
            activeDotAnimators.add(anim)
        }
        bubble.addView(dotHolder, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(20)
        ))
        wrapper.addView(bubble, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.START
        ))
        return wrapper
    }

    private fun launchAttachmentPicker(kind: String) {
        try {
            val intent = Intent(context, AttachmentPickerActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(AttachmentPickerActivity.EXTRA_KIND, kind)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
            Toast.makeText(context, "Không thể mở trình chọn tệp.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyTextToClipboard(raw: String) {
        val clean = NotebookTextFormatter.stripMarkdownForInsert(raw)
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Gemini", clean))
            clipboardStore.add(clean)
            Toast.makeText(context, "Đã sao chép", Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
        }
    }

    private fun createAttachmentIconButton(
        iconType: GboardIcons.Type,
        desc: String,
        onClick: () -> Unit
    ): ImageButton {
        return ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(iconType, pal.textPrimary, dp(22)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.stateRounded(pal.bgTile, pal.bgTilePressed, dp(12), pal.borderSubtle, dp(1))
            contentDescription = desc
            setOnClickListener { onClick() }
        }
    }

    private fun ensureCachedPanelIcons() {
        val secColor = pal.textSecondary
        val priColor = pal.textPrimary
        if (cachedIconColor == secColor &&
            cachedInsertIcon != null &&
            cachedCopyIcon != null &&
            cachedRegenIcon != null &&
            cachedChatMenuIcon != null &&
            cachedBackChevronIcon != null
        ) {
            return
        }
        cachedIconColor = secColor
        cachedInsertIcon = GboardIcons.drawable(GboardIcons.Type.INSERT_TEXT, secColor, dp(24))
        cachedCopyIcon = GboardIcons.drawable(GboardIcons.Type.COPY, secColor, dp(24))
        cachedRegenIcon = GboardIcons.drawable(GboardIcons.Type.REGENERATE, secColor, dp(24))
        cachedChatMenuIcon = GboardIcons.drawable(GboardIcons.Type.CHAT_MENU, priColor, dp(20))
        cachedBackChevronIcon = GboardIcons.drawable(GboardIcons.Type.CHEVRON_LEFT, priColor, dp(20))
    }

    private fun createReplyIconButton(iconType: GboardIcons.Type, desc: String, onClick: () -> Unit): ImageButton {
        ensureCachedPanelIcons()
        val drawable = when (iconType) {
            GboardIcons.Type.INSERT_TEXT -> cachedInsertIcon
            GboardIcons.Type.COPY -> cachedCopyIcon
            GboardIcons.Type.REGENERATE -> cachedRegenIcon
            else -> GboardIcons.drawable(iconType, pal.textSecondary, dp(24))
        }
        return ImageButton(context).apply {
            setImageDrawable(drawable)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = desc
            setOnClickListener { onClick() }
        }
    }

    private fun createCompactPill(label: String, bgColor: Int, fgColor: Int, onClick: () -> Unit): Button {
        return Button(context).apply {
            text = label
            isAllCaps = false
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            background = GboardStyle.stateRounded(bgColor, pal.bgTilePressed, dp(16))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(12), dp(2), dp(12), dp(2))
            setOnClickListener { onClick() }
        }
    }
}
