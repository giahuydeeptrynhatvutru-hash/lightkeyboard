package com.example

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class KeyboardNotebookHelper(
    private val context: Context,
    private val clipboardStore: ClipboardStore,
    private val getPalette: () -> KeyboardTheme.Palette,
    private val host: KeyboardFeaturePanels.HostCallbacks
) {

    private data class NotebookMessage(
        val id: String,
        val role: String,
        val text: String,
        val isError: Boolean = false
    )

    val promptBuffer = InlineTextBuffer()

    var isSourceDrawerOpen: Boolean = false
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val messages = mutableListOf<NotebookMessage>()
    private val activeDotAnimators = mutableListOf<Animator>()
    private var isLoading = false
    private var activeCancelHandle: GeminiClient.CancelHandle? = null

    private var panelHeightDp = KeyboardPrefs.getAiHeightDp(context)
    private var dragStartRawY = 0f
    private var dragStartBodyPx = 0
    private var lastRenderedMessagesKey: String? = null
    private var cachedInsertIcon: Drawable? = null
    private var cachedCopyIcon: Drawable? = null
    private var cachedRegenIcon: Drawable? = null
    private var cachedIconColor: Int = Int.MIN_VALUE

    private lateinit var rootPanel: LinearLayout
    private lateinit var btnToggleDrawer: Button
    private lateinit var bodyFrame: FrameLayout
    private lateinit var messagesScroll: ScrollView
    private lateinit var messagesContainer: LinearLayout
    private lateinit var sourceDrawerScroll: ScrollView
    private lateinit var sourceDrawerContainer: LinearLayout
    private lateinit var composerBox: LinearLayout
    private lateinit var promptScroll: MaxHeightScrollView
    private lateinit var promptDisplay: TextView
    private lateinit var btnSendStop: ImageButton
    private var lastPromptEditSig: String = ""

    private val pal: KeyboardTheme.Palette get() = getPalette()
    private fun dp(v: Int): Int = GboardStyle.dp(context, v)

    fun buildPanel(): LinearLayout {
        panelHeightDp = KeyboardPrefs.getAiHeightDp(context)

        rootPanel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pal.bgSurface)
            setPadding(dp(10), dp(4), dp(10), dp(8))
        }

        // Capped Smooth Drag Strip (matches Gemini panel geometry identically)
        val dragStrip = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = dp(24)
            setPadding(0, dp(9), 0, dp(9))
            contentDescription = "Kéo để chỉnh chiều cao khung NotebookLM"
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

        // Header Bar: [<] [Nguồn: X/Y ▾] [Xoá] — locked to dp(40) matching Gemini header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(4))
        }

        val btnBack = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.CHEVRON_LEFT, pal.textPrimary, dp(20)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Đóng NotebookLM"
            setOnClickListener { host.onCloseTopPanel() }
        }
        header.addView(btnBack, LinearLayout.LayoutParams(dp(36), dp(36)).apply { marginEnd = dp(6) })

        btnToggleDrawer = Button(context).apply {
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(12), dp(2), dp(12), dp(2))
            setOnClickListener { toggleSourceDrawer() }
        }
        header.addView(btnToggleDrawer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)))

        header.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))

        val btnClear = ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.TRASH, pal.textSecondary, dp(18)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.TRANSPARENT, pal.bgTilePressed)
            contentDescription = "Xoá đoạn chat NotebookLM"
            setOnClickListener {
                if (isLoading) stopGeneration()
                messages.clear()
                renderMessages(forceRebuild = true)
            }
        }
        header.addView(btnClear, LinearLayout.LayoutParams(dp(34), dp(34)))
        rootPanel.addView(header, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(40)
        ))

        // Body Frame (exact same height formula dp(panelHeightDp + 64) as Gemini):
        // holds Messages/SourceDrawer (weight=1) + Composer Pill at bottom
        bodyFrame = FrameLayout(context)
        val bodyCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val contentStack = FrameLayout(context)
        messagesScroll = ScrollView(context).apply {
            background = GboardStyle.rounded(pal.bgCanvas, dp(12), pal.borderSubtle, dp(1))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            isVerticalFadingEdgeEnabled = false
        }
        messagesContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        messagesScroll.addView(messagesContainer)

        sourceDrawerScroll = ScrollView(context).apply {
            background = GboardStyle.rounded(pal.bgCanvas, dp(12), pal.borderSubtle, dp(1))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            isVerticalFadingEdgeEnabled = false
            visibility = View.GONE
        }
        sourceDrawerContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        sourceDrawerScroll.addView(sourceDrawerContainer)

        val match = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        contentStack.addView(messagesScroll, match)
        contentStack.addView(sourceDrawerScroll, match)
        bodyCol.addView(contentStack, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ).apply { bottomMargin = dp(6) })

        // Freeform Composer Pill
        composerBox = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(5), dp(6), dp(5))
            setOnClickListener {
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_NOTEBOOK)
            }
        }
        promptScroll = MaxHeightScrollView(context, dp(96))
        promptDisplay = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = Int.MAX_VALUE
            ellipsize = null
            setPadding(0, dp(3), dp(4), dp(3))
        }
        InlineTextBuffer.attachInteractivePromptBehavior(
            scrollView = promptScroll,
            displayView = promptDisplay,
            buffer = promptBuffer,
            isFocusedProvider = { lastFocused },
            onActivateAndTap = {
                host.onSetInputTarget(KeyboardFeaturePanels.InputTarget.INLINE_NOTEBOOK)
            },
            onCursorChanged = {
                renderInlineText(focused = true, caretVisible = true)
            }
        )
        promptScroll.addView(promptDisplay, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        composerBox.addView(promptScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        })

        btnSendStop = ImageButton(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Gửi NotebookLM"
            setOnClickListener {
                if (isLoading) stopGeneration() else sendMessage()
            }
        }
        composerBox.addView(btnSendStop, LinearLayout.LayoutParams(dp(34), dp(34)))
        bodyCol.addView(composerBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        bodyFrame.addView(bodyCol, match)
        rootPanel.addView(bodyFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(panelHeightDp + 64)
        ))

        updateSendButtonState()
        refreshUi()
        return rootPanel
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

    fun toggleSourceDrawer(open: Boolean? = null) {
        isSourceDrawerOpen = open ?: !isSourceDrawerOpen
        refreshUi()
    }

    fun refreshUi() {
        if (!::btnToggleDrawer.isInitialized) return
        applyBodyHeight()
        val snap = NotebookStore.load(context)
        val selectedSources = snap.sources.filter { it.selected }
        val totalSources = snap.sources.size
        btnToggleDrawer.text = when {
            isSourceDrawerOpen -> "Xong (${selectedSources.size}/$totalSources) ▴"
            totalSources == 0 -> "NotebookLM • Chưa có nguồn ▾"
            selectedSources.isEmpty() -> "Chọn nguồn (0/$totalSources) ▾"
            else -> "Nguồn: ${selectedSources.size}/$totalSources ▾"
        }
        btnToggleDrawer.background = GboardStyle.stateRounded(
            if (isSourceDrawerOpen || selectedSources.isNotEmpty()) pal.bgPill else pal.bgTile,
            pal.bgTilePressed,
            dp(16)
        )
        btnToggleDrawer.setTextColor(
            if (isSourceDrawerOpen || selectedSources.isNotEmpty()) pal.fgPill else pal.textPrimary
        )

        if (isSourceDrawerOpen) {
            messagesScroll.visibility = View.GONE
            sourceDrawerScroll.visibility = View.VISIBLE
            renderSourceDrawer(snap)
        } else {
            sourceDrawerScroll.visibility = View.GONE
            messagesScroll.visibility = View.VISIBLE
            renderMessages()
        }
    }

    private var lastFocused = false

    fun renderInlineText(focused: Boolean, caretVisible: Boolean) {
        if (!::promptDisplay.isInitialized) return
        lastFocused = focused
        val density = context.resources.displayMetrics.density
        composerBox.background = GboardStyle.rounded(
            fillColor = pal.bgTile,
            radiusPx = dp(24),
            strokeColor = if (focused) pal.accentSoft else pal.borderSubtle,
            strokePx = if (focused) dp(2) else dp(1)
        )
        val editSig = "${promptBuffer.fullText().length}|${promptBuffer.caretIndex()}|$focused"
        promptDisplay.text = promptBuffer.toDisplaySpannable(
            hint = "Hỏi dựa trên các nguồn đã chọn...",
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

    fun sendMessage(overridePrompt: String? = null) {
        if (isLoading) return
        val apiKey = KeyboardPrefs.getApiKey(context)
        if (apiKey.isEmpty()) {
            val msg = "Chưa có Gemini API key. Hãy mở app LightKeyboard -> thẻ Gemini AI để nhập key."
            messages.add(NotebookMessage(System.nanoTime().toString(), "model", msg, isError = true))
            renderMessages()
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            return
        }

        val question = if (overridePrompt != null) {
            overridePrompt.trim()
        } else {
            promptBuffer.finishComposing()
            val inline = promptBuffer.fullText().trim()
            if (inline.isNotEmpty()) {
                promptBuffer.clear()
                renderInlineText(focused = true, caretVisible = true)
                inline
            } else {
                host.onReadAndClearHostText().trim()
            }
        }
        if (question.isEmpty()) {
            Toast.makeText(context, "Hãy nhập câu hỏi cho NotebookLM.", Toast.LENGTH_SHORT).show()
            return
        }

        val snap = NotebookStore.load(context)
        val convoHint = messages.filter { !it.isError }.takeLast(6).joinToString(" ") { it.text }.takeLast(1200)
        val grounded = NotebookStore.buildGroundedContext(
            snapshot = snap,
            query = question,
            conversationContext = convoHint
        )
        if (grounded.selectedSourceCount == 0) {
            Toast.makeText(context, "Hãy tích chọn ít nhất 1 nguồn trước khi hỏi NotebookLM.", Toast.LENGTH_SHORT).show()
            toggleSourceDrawer(true)
            return
        }
        if (isSourceDrawerOpen) {
            toggleSourceDrawer(false)
        }

        val priorMsgs = messages.filter { !it.isError }.takeLast(6)
        messages.add(NotebookMessage("u_${System.nanoTime()}", "user", question))

        val sysInst = GeminiClient.buildNotebookLmSystemInstruction(grounded.sourceTitles)
        val groundedPrompt = "${grounded.formattedContext}\n\nCÂU HỎI CỦA NGƯỜI DÙNG: $question"
        val requestMessages = priorMsgs.map { it.role to it.text } + ("user" to groundedPrompt)

        executeNotebookQuery(requestMessages, sysInst)
    }

    private fun regenerateReply(replyId: String) {
        if (isLoading) return
        val idx = messages.indexOfFirst { it.id == replyId }
        if (idx <= 0) return
        val userIdx = (idx - 1 downTo 0).firstOrNull { messages[it].role == "user" } ?: return
        val question = messages[userIdx].text
        messages.removeAt(idx)

        val snap = NotebookStore.load(context)
        val priorMsgs = messages.filter { !it.isError }.takeLast(6)
        val grounded = NotebookStore.buildGroundedContext(
            snapshot = snap,
            query = question,
            conversationContext = priorMsgs.joinToString(" ") { it.text }.takeLast(1200)
        )
        if (grounded.selectedSourceCount == 0) {
            Toast.makeText(context, "Hãy tích chọn ít nhất 1 nguồn.", Toast.LENGTH_SHORT).show()
            return
        }
        val sysInst = GeminiClient.buildNotebookLmSystemInstruction(grounded.sourceTitles)
        val groundedPrompt = "${grounded.formattedContext}\n\nCÂU HỎI CỦA NGƯỜI DÙNG: $question"
        val requestMessages = priorMsgs.filterNot { it.id == messages[userIdx].id }.map { it.role to it.text } + ("user" to groundedPrompt)
        executeNotebookQuery(requestMessages, sysInst)
    }

    private fun executeNotebookQuery(
        requestMessages: List<Pair<String, String>>,
        systemInstruction: String
    ) {
        val apiKey = KeyboardPrefs.getApiKey(context)
        val handle = GeminiClient.CancelHandle()
        activeCancelHandle = handle
        isLoading = true
        updateSendButtonState()
        renderMessages()

        Thread {
            val result = GeminiClient.generateContent(
                apiKey = apiKey,
                messages = requestMessages,
                systemInstruction = systemInstruction,
                preferReasoningModel = true,
                cancelHandle = handle
            )
            mainHandler.post {
                if (handle.isCancelled || activeCancelHandle !== handle) return@post
                activeCancelHandle = null
                isLoading = false
                updateSendButtonState()
                result.fold(
                    onSuccess = { reply ->
                        messages.add(NotebookMessage("m_${System.nanoTime()}", "model", reply))
                        renderMessages()
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "Lỗi gọi NotebookLM"
                        messages.add(NotebookMessage("e_${System.nanoTime()}", "model", "Lỗi: $msg", isError = true))
                        renderMessages()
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
        if (isLoading) {
            isLoading = false
            updateSendButtonState()
            renderMessages()
        }
    }

    private fun renderMessages(forceRebuild: Boolean = false) {
        if (!::messagesContainer.isInitialized) return
        val renderKey = "${messages.size}|${messages.lastOrNull()?.id.orEmpty()}|$isLoading"
        if (!forceRebuild && renderKey == lastRenderedMessagesKey && messagesContainer.childCount > 0) {
            return
        }
        lastRenderedMessagesKey = renderKey
        stopDotAnimations()
        messagesContainer.removeAllViews()

        if (messages.isEmpty() && !isLoading) {
            messagesContainer.addView(TextView(context).apply {
                text = "NotebookLM: Chọn nguồn phía trên và đặt câu hỏi. AI sẽ tổng hợp chi tiết từ toàn bộ các trang nguồn đã chọn kèm trích dẫn."
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(6), dp(12), dp(6), dp(12))
            })
            return
        }

        for (msg in messages) {
            val isUser = msg.role == "user"
            if (isUser) {
                val wrapper = FrameLayout(context)
                val bubble = TextView(context).apply {
                    text = msg.text
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    background = GboardStyle.rounded(pal.accent, dp(14))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                }
                wrapper.addView(bubble, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.END
                ))
                messagesContainer.addView(wrapper, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) })
            } else {
                val block = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                }
                NotebookTextFormatter.renderFormattedReply(
                    context = context,
                    parent = block,
                    raw = msg.text,
                    textColor = pal.textPrimary,
                    secondaryColor = pal.textSecondary,
                    dividerColor = pal.borderSubtle,
                    citationColor = pal.accentSoft,
                    isError = msg.isError,
                    errorBgColor = GboardStyle.errorBg,
                    errorTextColor = GboardStyle.errorText,
                    cardBgColor = if (msg.isError) Color.TRANSPARENT else pal.bgTile,
                    borderColor = if (msg.isError) Color.TRANSPARENT else pal.borderSubtle
                )

                if (!msg.isError) {
                    val actionsRow = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, dp(4), 0, 0)
                    }
                    actionsRow.addView(createIconBtn(GboardIcons.Type.INSERT_TEXT, "Chèn") {
                        host.onCommitToHost(NotebookTextFormatter.stripMarkdownForInsert(msg.text))
                    }, LinearLayout.LayoutParams(dp(44), dp(38)).apply { marginEnd = dp(8) })
                    actionsRow.addView(createIconBtn(GboardIcons.Type.COPY, "Sao chép") {
                        val clean = NotebookTextFormatter.stripMarkdownForInsert(msg.text)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("NotebookLM", clean))
                        clipboardStore.add(clean)
                        Toast.makeText(context, "Đã sao chép", Toast.LENGTH_SHORT).show()
                    }, LinearLayout.LayoutParams(dp(44), dp(38)).apply { marginEnd = dp(8) })
                    actionsRow.addView(createIconBtn(GboardIcons.Type.REGENERATE, "Yêu cầu trả lời lại") {
                        regenerateReply(msg.id)
                    }, LinearLayout.LayoutParams(dp(44), dp(38)))
                    block.addView(actionsRow)
                }

                messagesContainer.addView(block, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) })
            }
        }

        if (isLoading) {
            messagesContainer.addView(buildTypingIndicatorBubble(), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }

        messagesScroll.post {
            try {
                if (messagesContainer.childCount > 0) messagesScroll.fullScroll(View.FOCUS_DOWN)
            } catch (_: Throwable) {
            }
        }
    }

    private fun renderSourceDrawer(snap: NotebookSnapshot) {
        if (!::sourceDrawerContainer.isInitialized) return
        sourceDrawerContainer.removeAllViews()

        if (snap.sources.isEmpty()) {
            sourceDrawerContainer.addView(TextView(context).apply {
                text = "Kho nguồn đang trống.\nHãy mở ứng dụng LightKeyboard -> thẻ NotebookLM để nạp PDF, DOCX, TXT hoặc Link Web, sau đó quay lại đây tích chọn."
                setTextColor(pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(22), dp(12), dp(16))
            })
            return
        }

        val actionBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        actionBar.addView(createSmallChip("Chọn tất cả", pal.bgTile, pal.textPrimary) {
            NotebookStore.setAllSelected(context, true)
            refreshUi()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)).apply { marginEnd = dp(6) })
        actionBar.addView(createSmallChip("Bỏ chọn", pal.bgTile, pal.textSecondary) {
            NotebookStore.setAllSelected(context, false)
            refreshUi()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)).apply { marginEnd = dp(6) })
        actionBar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        actionBar.addView(createSmallChip("Áp dụng", pal.accent, Color.WHITE) {
            toggleSourceDrawer(false)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(28)))
        sourceDrawerContainer.addView(actionBar)

        for (src in snap.sources) {
            val srcRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GboardStyle.stateRounded(
                    if (src.selected) pal.bgTile else pal.bgSurface,
                    pal.bgTilePressed,
                    dp(10),
                    if (src.selected) pal.accentSoft else pal.borderSubtle,
                    dp(1)
                )
                setPadding(dp(10), dp(8), dp(10), dp(8))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    NotebookStore.setSourceSelected(context, src.id, !src.selected)
                    refreshUi()
                }
            }
            srcRow.addView(TextView(context).apply {
                text = if (src.selected) "✓" else ""
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = GboardStyle.rounded(
                    fillColor = if (src.selected) pal.accent else Color.TRANSPARENT,
                    radiusPx = dp(6),
                    strokeColor = if (src.selected) pal.accent else pal.textSecondary,
                    strokePx = dp(2)
                )
            }, LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) })
            srcRow.addView(TextView(context).apply {
                text = "${src.type.badge} • ${src.title}"
                setTextColor(if (src.selected) pal.textPrimary else pal.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(typeface, if (src.selected) Typeface.BOLD else Typeface.NORMAL)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            sourceDrawerContainer.addView(srcRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(5) })
        }
    }

    private fun updateSendButtonState() {
        if (!::btnSendStop.isInitialized) return
        if (isLoading) {
            btnSendStop.setImageDrawable(createStopSquareDrawable())
            btnSendStop.background = GboardStyle.circleState(pal.accent, pal.bgTilePressed)
            btnSendStop.contentDescription = "Dừng trả lời"
        } else {
            btnSendStop.setImageDrawable(GboardIcons.drawable(GboardIcons.Type.SEND_UP, Color.WHITE, dp(18)))
            btnSendStop.background = GboardStyle.circleState(pal.accent, pal.bgTilePressed)
            btnSendStop.contentDescription = "Gửi NotebookLM"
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
        for (anim in activeDotAnimators) anim.cancel()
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

    private fun ensureCachedActionIcons() {
        val iconColor = pal.textSecondary
        if (cachedIconColor == iconColor && cachedInsertIcon != null && cachedCopyIcon != null && cachedRegenIcon != null) {
            return
        }
        cachedIconColor = iconColor
        cachedInsertIcon = GboardIcons.drawable(GboardIcons.Type.INSERT_TEXT, iconColor, dp(24))
        cachedCopyIcon = GboardIcons.drawable(GboardIcons.Type.COPY, iconColor, dp(24))
        cachedRegenIcon = GboardIcons.drawable(GboardIcons.Type.REGENERATE, iconColor, dp(24))
    }

    private fun createIconBtn(iconType: GboardIcons.Type, desc: String, onClick: () -> Unit): ImageButton {
        ensureCachedActionIcons()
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

    private fun createSmallChip(label: String, bgColor: Int, fgColor: Int, onClick: () -> Unit): Button {
        return Button(context).apply {
            text = label
            isAllCaps = false
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
            background = GboardStyle.stateRounded(bgColor, pal.bgTilePressed, dp(14))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setOnClickListener { onClick() }
        }
    }
}
