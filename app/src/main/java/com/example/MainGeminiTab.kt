package com.example

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainGeminiTab(private val activity: Activity) {

    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var apiKeyInput: EditText
    private lateinit var savedCheckRow: LinearLayout
    private lateinit var savedCheckCircle: TextView
    private lateinit var savedCheckLabel: TextView
    private var isKeyVisible = false

    // Model & Custom Instructions (synced with KeyboardAiPanel Settings)
    private lateinit var modelListContainer: LinearLayout
    private lateinit var instructionsInput: EditText

    // Saved Conversations Card
    private lateinit var chatsHeaderCount: TextView
    private lateinit var chatsListWrapper: LinearLayout
    private lateinit var chatsListContainer: LinearLayout
    private lateinit var chatDetailWrapper: LinearLayout
    private lateinit var detailTitleTv: TextView
    private lateinit var detailMessagesContainer: LinearLayout
    private lateinit var detailPromptInput: EditText
    private lateinit var btnDetailSend: Button

    private var selectedDetailConvoId: String? = null
    private var isSendingInApp = false

    private fun dp(v: Int): Int = GboardStyle.dp(activity, v)

    fun buildView(): LinearLayout {
        val bodyFont = LightKeyboardUi.bodyTypeface(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        // --------------------------------------------------------------------
        // 1. Gemini API Key Card
        // --------------------------------------------------------------------
        val apiCard = LightKeyboardUi.createGlassCard(activity, "GEMINI API KEY")
        apiCard.addView(TextView(activity).apply {
            text = "Nhập Gemini API Key từ Google AI Studio để dùng Gemini, Dịch và đọc tệp cho NotebookLM."
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = bodyFont
            setPadding(0, dp(8), 0, dp(12))
        })

        val keyRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        apiKeyInput = EditText(activity).apply {
            hint = "AIza..."
            setText(KeyboardPrefs.getApiKey(activity))
            setTextColor(LightKeyboardUi.textPrimary)
            setHintTextColor(LightKeyboardUi.textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = bodyFont
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
            background = GboardStyle.rounded(LightKeyboardUi.innerSurface, dp(14), LightKeyboardUi.innerBorder, dp(1))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minHeight = dp(48)
        }
        keyRow.addView(apiKeyInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })

        lateinit var btnToggleVisibility: Button
        btnToggleVisibility = Button(activity).apply {
            text = "Hiện"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(Color.parseColor("#334155"), Color.parseColor("#475569"), dp(14))
            minHeight = dp(48)
            setOnClickListener {
                isKeyVisible = !isKeyVisible
                val sel = apiKeyInput.selectionEnd
                apiKeyInput.inputType = if (isKeyVisible) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                if (sel >= 0) apiKeyInput.setSelection(sel.coerceAtMost(apiKeyInput.text.length))
                btnToggleVisibility.text = if (isKeyVisible) "Ẩn" else "Hiện"
            }
        }
        keyRow.addView(btnToggleVisibility, LinearLayout.LayoutParams(dp(74), dp(48)))
        apiCard.addView(keyRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        val saveRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnSaveKey = Button(activity).apply {
            text = "Lưu API Key"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(GboardStyle.accentPurple, Color.parseColor("#6D28D9"), dp(24))
            minHeight = dp(48)
            setPadding(dp(20), 0, dp(20), 0)
            setOnClickListener {
                val key = apiKeyInput.text.toString().trim()
                KeyboardPrefs.setApiKey(activity, key)
                if (key.isEmpty()) {
                    updateSavedBadge(saved = false, animate = false)
                    Toast.makeText(activity, "Đã xoá API Key", Toast.LENGTH_SHORT).show()
                } else {
                    updateSavedBadge(saved = true, animate = true)
                    Toast.makeText(activity, "Đã lưu Gemini API Key", Toast.LENGTH_SHORT).show()
                }
            }
        }
        saveRow.addView(btnSaveKey, LinearLayout.LayoutParams(0, dp(48), 1f))
        apiCard.addView(saveRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        savedCheckRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        savedCheckCircle = TextView(activity).apply {
            text = "✓"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GboardStyle.circleState(LightKeyboardUi.greenAction, LightKeyboardUi.greenActionPressed)
        }
        savedCheckRow.addView(savedCheckCircle, LinearLayout.LayoutParams(dp(26), dp(26)).apply {
            marginEnd = dp(10)
        })
        savedCheckLabel = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
        }
        savedCheckRow.addView(savedCheckLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        apiCard.addView(savedCheckRow)

        root.addView(apiCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // --------------------------------------------------------------------
        // 2. Gemini Model & Custom Instructions Card (Synced with Keyboard)
        // --------------------------------------------------------------------
        val configCard = LightKeyboardUi.createGlassCard(activity, "CÀI ĐẶT GEMINI (ĐỒNG BỘ BÀN PHÍM)")

        configCard.addView(TextView(activity).apply {
            text = "Model Gemini sử dụng trên bàn phím và trong ứng dụng"
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = bodyFont
            setPadding(0, dp(8), 0, dp(8))
        })

        modelListContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        configCard.addView(modelListContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        configCard.addView(TextView(activity).apply {
            text = "Hướng dẫn tuỳ chỉnh"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(4))
        })
        configCard.addView(TextView(activity).apply {
            text = "Cá nhân hoá phong cách trả lời của Gemini (tự động áp dụng cho cả bàn phím và ứng dụng)."
            setTextColor(LightKeyboardUi.textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = bodyFont
            setPadding(0, 0, 0, dp(8))
        })

        instructionsInput = EditText(activity).apply {
            hint = "Ví dụ: Luôn trả lời ngắn gọn, xưng hô thân thiện bằng tiếng Việt..."
            setText(KeyboardPrefs.getAiCustomInstructions(activity))
            setTextColor(LightKeyboardUi.textPrimary)
            setHintTextColor(LightKeyboardUi.textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = bodyFont
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            background = GboardStyle.rounded(LightKeyboardUi.innerSurface, dp(14), LightKeyboardUi.innerBorder, dp(1))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        configCard.addView(instructionsInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        val instBtnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        instBtnRow.addView(Button(activity).apply {
            text = "Xoá"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(LightKeyboardUi.innerSurface, Color.parseColor("#334155"), dp(18))
            minHeight = dp(42)
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener {
                instructionsInput.setText("")
                KeyboardPrefs.setAiCustomInstructions(activity, "")
                Toast.makeText(activity, "Đã xoá hướng dẫn tuỳ chỉnh", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)).apply { marginEnd = dp(8) })

        instBtnRow.addView(Button(activity).apply {
            text = "Lưu hướng dẫn"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(LightKeyboardUi.blueActive, LightKeyboardUi.blueActivePressed, dp(18))
            minHeight = dp(42)
            setPadding(dp(18), 0, dp(18), 0)
            setOnClickListener {
                val text = instructionsInput.text.toString().trim()
                KeyboardPrefs.setAiCustomInstructions(activity, text)
                Toast.makeText(activity, "Đã lưu hướng dẫn tuỳ chỉnh", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)))
        configCard.addView(instBtnRow)

        root.addView(configCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        // --------------------------------------------------------------------
        // 3. Persistent Saved Conversations Card
        // --------------------------------------------------------------------
        val chatsCard = LightKeyboardUi.createGlassCard(activity, "CUỘC TRÒ CHUYỆN ĐÃ LƯU")

        chatsListWrapper = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        val listHeader = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(10))
        }
        chatsHeaderCount = TextView(activity).apply {
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = bodyFont
        }
        listHeader.addView(chatsHeaderCount, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        listHeader.addView(Button(activity).apply {
            text = "+ Đoạn chat mới"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(GboardStyle.accentPurple, Color.parseColor("#6D28D9"), dp(18))
            minHeight = dp(38)
            minimumHeight = dp(38)
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener {
                val created = AiChatStore.createNewConversation(activity)
                selectedDetailConvoId = created.id
                renderChatsSection()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
        chatsListWrapper.addView(listHeader)

        chatsListContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        chatsListWrapper.addView(chatsListContainer)
        chatsCard.addView(chatsListWrapper)

        // Detail Sub-View inside the card when viewing/editing a saved conversation
        chatDetailWrapper = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        val detailHeader = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10))
        }
        detailHeader.addView(Button(activity).apply {
            text = "‹ Danh sách"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(Color.parseColor("#334155"), Color.parseColor("#475569"), dp(16))
            minHeight = dp(36)
            minimumHeight = dp(36)
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener {
                selectedDetailConvoId = null
                renderChatsSection()
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { marginEnd = dp(8) })

        detailTitleTv = TextView(activity).apply {
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        detailHeader.addView(detailTitleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        })

        detailHeader.addView(Button(activity).apply {
            text = "Đổi tên"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(LightKeyboardUi.innerSurface, Color.parseColor("#334155"), dp(16))
            minHeight = dp(36)
            minimumHeight = dp(36)
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                val id = selectedDetailConvoId ?: return@setOnClickListener
                val c = AiChatStore.getConversation(activity, id) ?: return@setOnClickListener
                showRenameDialog(c)
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)))
        chatDetailWrapper.addView(detailHeader)

        detailMessagesContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        chatDetailWrapper.addView(detailMessagesContainer)

        val detailComposerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        detailPromptInput = EditText(activity).apply {
            hint = "Nhắn tiếp với Gemini..."
            setTextColor(LightKeyboardUi.textPrimary)
            setHintTextColor(LightKeyboardUi.textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = bodyFont
            maxLines = 3
            background = GboardStyle.rounded(LightKeyboardUi.innerSurface, dp(16), LightKeyboardUi.innerBorder, dp(1))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minHeight = dp(44)
        }
        detailComposerRow.addView(detailPromptInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        btnDetailSend = Button(activity).apply {
            text = "Gửi"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(GboardStyle.accentPurple, Color.parseColor("#6D28D9"), dp(18))
            minHeight = dp(44)
            minimumHeight = dp(44)
            setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { sendDetailFollowUp() }
        }
        detailComposerRow.addView(btnDetailSend, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)))
        chatDetailWrapper.addView(detailComposerRow)

        chatsCard.addView(chatDetailWrapper)
        root.addView(chatsCard)

        refresh()
        return root
    }

    fun refresh() {
        if (!::apiKeyInput.isInitialized) return
        val hasKey = KeyboardPrefs.getApiKey(activity).isNotEmpty()
        updateSavedBadge(saved = hasKey, animate = false)

        if (::modelListContainer.isInitialized) {
            renderModelOptions()
        }
        if (::instructionsInput.isInitialized && !instructionsInput.hasFocus()) {
            val savedInst = KeyboardPrefs.getAiCustomInstructions(activity)
            if (instructionsInput.text.toString() != savedInst) {
                instructionsInput.setText(savedInst)
            }
        }
        if (::chatsListContainer.isInitialized) {
            renderChatsSection()
        }
    }

    private fun renderModelOptions() {
        val bodyFont = LightKeyboardUi.bodyTypeface(activity)
        val currentModel = KeyboardPrefs.getGeminiModel(activity)
        modelListContainer.removeAllViews()
        for ((modelId, label) in KeyboardPrefs.GEMINI_MODEL_OPTIONS) {
            val selected = modelId == currentModel
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GboardStyle.stateRounded(
                    if (selected) Color.parseColor("#2A3B75F6") else LightKeyboardUi.innerSurface,
                    Color.parseColor("#334155"),
                    dp(12),
                    if (selected) LightKeyboardUi.blueActive else LightKeyboardUi.innerBorder,
                    dp(if (selected) 2 else 1)
                )
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    KeyboardPrefs.setGeminiModel(activity, modelId)
                    renderModelOptions()
                    Toast.makeText(activity, "Đã chọn $label", Toast.LENGTH_SHORT).show()
                }
            }
            row.addView(TextView(activity).apply {
                text = label
                setTextColor(LightKeyboardUi.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create(bodyFont, if (selected) Typeface.BOLD else Typeface.NORMAL)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (selected) {
                row.addView(TextView(activity).apply {
                    text = "✓ Đang dùng"
                    setTextColor(Color.parseColor("#93C5FD"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.create(bodyFont, Typeface.BOLD)
                })
            }
            modelListContainer.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }
    }

    private fun renderChatsSection() {
        val detailId = selectedDetailConvoId
        val detailConvo = if (detailId != null) AiChatStore.getConversation(activity, detailId) else null
        if (detailConvo != null) {
            chatsListWrapper.visibility = View.GONE
            chatDetailWrapper.visibility = View.VISIBLE
            renderConversationDetail(detailConvo)
            return
        }

        selectedDetailConvoId = null
        chatDetailWrapper.visibility = View.GONE
        chatsListWrapper.visibility = View.VISIBLE
        chatsListContainer.removeAllViews()

        val all = AiChatStore.loadAll(activity)
        val nonEmptyOrAll = all
        chatsHeaderCount.text = "${nonEmptyOrAll.size} cuộc trò chuyện"

        if (nonEmptyOrAll.isEmpty()) {
            chatsListContainer.addView(TextView(activity).apply {
                text = "Chưa có cuộc trò chuyện nào được lưu. Khi bạn trò chuyện với Gemini trên bàn phím, lịch sử sẽ tự động đồng bộ tại đây."
                setTextColor(LightKeyboardUi.textMuted)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(0, dp(10), 0, dp(6))
            })
            return
        }

        val bodyFont = LightKeyboardUi.bodyTypeface(activity)
        val activeId = AiChatStore.getActiveConversationId(activity)

        for (convo in nonEmptyOrAll) {
            val isActive = convo.id == activeId
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = GboardStyle.stateRounded(
                    LightKeyboardUi.innerSurface,
                    Color.parseColor("#283049"),
                    dp(14),
                    if (isActive) LightKeyboardUi.blueActive else LightKeyboardUi.innerBorder,
                    dp(1)
                )
                setPadding(dp(12), dp(10), dp(12), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    selectedDetailConvoId = convo.id
                    AiChatStore.setActiveConversationId(activity, convo.id)
                    renderChatsSection()
                }
            }

            card.addView(TextView(activity).apply {
                text = convo.title
                setTextColor(LightKeyboardUi.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            card.addView(TextView(activity).apply {
                text = "${AiChatStore.formatRelativeTime(convo.updatedAt)} • ${convo.messages.size} tin nhắn"
                setTextColor(LightKeyboardUi.textMuted)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(2), 0, dp(8))
            })

            val actions = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            actions.addView(createSmallBtn("Xem / Sửa", LightKeyboardUi.blueActive, Color.WHITE) {
                selectedDetailConvoId = convo.id
                AiChatStore.setActiveConversationId(activity, convo.id)
                renderChatsSection()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply { marginEnd = dp(6) })

            actions.addView(createSmallBtn("Đổi tên", Color.parseColor("#334155"), LightKeyboardUi.textPrimary) {
                showRenameDialog(convo)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply { marginEnd = dp(6) })

            actions.addView(createSmallBtn("Xoá", GboardStyle.errorBg, GboardStyle.errorText) {
                AiChatStore.deleteConversation(activity, convo.id)
                renderChatsSection()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)))

            card.addView(actions)
            chatsListContainer.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
    }

    private fun renderConversationDetail(convo: AiConversation) {
        val bodyFont = LightKeyboardUi.bodyTypeface(activity)
        detailTitleTv.text = convo.title
        detailMessagesContainer.removeAllViews()

        if (convo.messages.isEmpty()) {
            detailMessagesContainer.addView(TextView(activity).apply {
                text = "Cuộc trò chuyện này chưa có tin nhắn. Nhập câu hỏi ở bên dưới để bắt đầu."
                setTextColor(LightKeyboardUi.textMuted)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(4), dp(10), dp(4), dp(10))
            })
            return
        }

        for (msg in convo.messages) {
            val isUser = msg.role == "user"
            val bubble = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = GboardStyle.rounded(
                    fillColor = when {
                        msg.isError -> GboardStyle.errorBg
                        isUser -> Color.parseColor("#2A4F46E5")
                        else -> LightKeyboardUi.innerSurface
                    },
                    radiusPx = dp(14),
                    strokeColor = if (msg.isError) GboardStyle.errorText else LightKeyboardUi.innerBorder,
                    strokePx = dp(1)
                )
                setPadding(dp(12), dp(9), dp(12), dp(9))
            }

            bubble.addView(TextView(activity).apply {
                text = if (isUser) "Bạn" else "Gemini"
                setTextColor(if (isUser) Color.parseColor("#C7D2FE") else Color.parseColor("#93C5FD"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                setPadding(0, 0, 0, dp(3))
            })

            bubble.addView(TextView(activity).apply {
                text = if (isUser || msg.isError) msg.text else NotebookTextFormatter.formatForDisplay(msg.text, Color.parseColor("#60A5FA"))
                setTextColor(if (msg.isError) GboardStyle.errorText else LightKeyboardUi.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = bodyFont
                setLineSpacing(dp(2).toFloat(), 1.08f)
                setTextIsSelectable(true)
            })

            val rowActions = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(8), 0, 0)
            }
            rowActions.addView(createSmallBtn("Sửa", Color.parseColor("#334155"), LightKeyboardUi.textPrimary) {
                showEditMessageDialog(convo.id, msg)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply { marginEnd = dp(6) })

            rowActions.addView(createSmallBtn("Sao chép", Color.parseColor("#334155"), LightKeyboardUi.textPrimary) {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clean = if (isUser) msg.text else NotebookTextFormatter.stripMarkdownForInsert(msg.text)
                cm.setPrimaryClip(ClipData.newPlainText("Gemini", clean))
                Toast.makeText(activity, "Đã sao chép", Toast.LENGTH_SHORT).show()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)).apply { marginEnd = dp(6) })

            rowActions.addView(createSmallBtn("Xoá", GboardStyle.errorBg, GboardStyle.errorText) {
                AiChatStore.removeMessage(activity, convo.id, msg.id)
                renderChatsSection()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)))

            bubble.addView(rowActions)

            detailMessagesContainer.addView(bubble, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
    }

    private fun sendDetailFollowUp() {
        if (isSendingInApp) return
        val convoId = selectedDetailConvoId ?: return
        val convo = AiChatStore.getConversation(activity, convoId) ?: return
        val apiKey = KeyboardPrefs.getApiKey(activity)
        if (apiKey.isEmpty()) {
            Toast.makeText(activity, "Hãy lưu Gemini API Key trước.", Toast.LENGTH_SHORT).show()
            return
        }
        val prompt = detailPromptInput.text.toString().trim()
        if (prompt.isEmpty()) {
            Toast.makeText(activity, "Hãy nhập câu hỏi.", Toast.LENGTH_SHORT).show()
            return
        }

        detailPromptInput.setText("")
        val priorTurns = convo.messages
            .filter { !it.isError }
            .takeLast(8)
            .map { GeminiClient.ChatTurn(it.role, it.text, it.attachments) }

        AiChatStore.appendMessage(activity, convoId, AiChatMessage(role = "user", text = prompt))
        renderChatsSection()

        isSendingInApp = true
        btnDetailSend.isEnabled = false
        btnDetailSend.text = "..."

        val modelId = KeyboardPrefs.getGeminiModel(activity)
        val customInstructions = KeyboardPrefs.getAiCustomInstructions(activity).ifBlank { null }
        val turns = priorTurns + GeminiClient.ChatTurn("user", prompt)

        Thread {
            val res = GeminiClient.generateChatContent(
                apiKey = apiKey,
                modelId = modelId,
                turns = turns,
                systemInstruction = customInstructions
            )
            mainHandler.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                isSendingInApp = false
                btnDetailSend.isEnabled = true
                btnDetailSend.text = "Gửi"
                res.fold(
                    onSuccess = { reply ->
                        AiChatStore.appendMessage(activity, convoId, AiChatMessage(role = "model", text = reply))
                        renderChatsSection()
                    },
                    onFailure = { err ->
                        val msg = err.message ?: "Lỗi gọi Gemini API"
                        AiChatStore.appendMessage(activity, convoId, AiChatMessage(role = "model", text = "Lỗi: $msg", isError = true))
                        renderChatsSection()
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                    }
                )
            }
        }.start()
    }

    private fun showRenameDialog(convo: AiConversation) {
        val input = EditText(activity).apply {
            setText(convo.title)
            hint = "Tên cuộc trò chuyện"
            isSingleLine = true
            setSelection(text.length)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(activity)
            .setTitle("Đổi tên cuộc trò chuyện")
            .setView(input)
            .setPositiveButton("Lưu") { _, _ ->
                val clean = input.text.toString().trim()
                if (clean.isNotEmpty()) {
                    AiChatStore.renameConversation(activity, convo.id, clean)
                    renderChatsSection()
                }
            }
            .setNegativeButton("Huỷ", null)
            .show()
    }

    private fun showEditMessageDialog(convoId: String, msg: AiChatMessage) {
        val input = EditText(activity).apply {
            setText(msg.text)
            minLines = 3
            maxLines = 8
            gravity = Gravity.TOP or Gravity.START
            setSelection(text.length)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(activity)
            .setTitle("Chỉnh sửa tin nhắn")
            .setView(input)
            .setPositiveButton("Lưu") { _, _ ->
                val clean = input.text.toString().trim()
                if (clean.isNotEmpty()) {
                    AiChatStore.replaceMessageText(activity, convoId, msg.id, clean, isError = false)
                    renderChatsSection()
                }
            }
            .setNegativeButton("Huỷ", null)
            .show()
    }

    private fun createSmallBtn(label: String, bgColor: Int, fgColor: Int, onClick: () -> Unit): Button {
        return Button(activity).apply {
            text = label
            isAllCaps = false
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(LightKeyboardUi.bodyTypeface(activity), Typeface.BOLD)
            background = GboardStyle.stateRounded(bgColor, Color.parseColor("#475569"), dp(14))
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setOnClickListener { onClick() }
        }
    }

    private fun updateSavedBadge(saved: Boolean, animate: Boolean) {
        if (saved) {
            savedCheckRow.background = GboardStyle.rounded(
                Color.parseColor("#1A22C55E"),
                dp(14),
                Color.parseColor("#6622C55E"),
                dp(1)
            )
            savedCheckCircle.visibility = View.VISIBLE
            savedCheckLabel.text = "Đã lưu Gemini API Key • Sẵn sàng sử dụng"
            savedCheckLabel.setTextColor(Color.parseColor("#4ADE80"))
            if (animate) {
                savedCheckCircle.scaleX = 0.2f
                savedCheckCircle.scaleY = 0.2f
                savedCheckCircle.alpha = 0f
                savedCheckCircle.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(360L)
                    .setInterpolator(OvershootInterpolator(1.7f))
                    .start()

                savedCheckRow.alpha = 0.4f
                savedCheckRow.animate().alpha(1f).setDuration(260L).start()
            }
        } else {
            savedCheckRow.background = GboardStyle.rounded(
                LightKeyboardUi.innerSurface,
                dp(14),
                LightKeyboardUi.innerBorder,
                dp(1)
            )
            savedCheckCircle.visibility = View.GONE
            savedCheckLabel.text = "Chưa có Gemini API Key"
            savedCheckLabel.setTextColor(LightKeyboardUi.textMuted)
        }
    }
}
