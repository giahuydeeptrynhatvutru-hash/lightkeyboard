package com.example

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainNotebookSection(
    private val activity: Activity,
    private val onRequestPickDocument: () -> Unit
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var isIngesting = false

    private lateinit var sourceCountLabel: TextView
    private lateinit var urlInput: EditText
    private lateinit var btnAddUrlArrow: TextView
    private lateinit var btnPickFile: Button
    private lateinit var btnCreateNote: Button
    private lateinit var btnSelectAllBox: TextView
    private lateinit var selectAllLabel: TextView
    private lateinit var ingestStatusText: TextView
    private lateinit var sourcesListContainer: LinearLayout

    private fun dp(v: Int): Int = GboardStyle.dp(activity, v)

    fun buildCard(): LinearLayout {
        val bodyFont = LightKeyboardUi.bodyTypeface(activity)
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GboardStyle.rounded(LightKeyboardUi.nbSurface, dp(22), LightKeyboardUi.cardBorder, dp(1))
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }

        // Top Header: "Nguồn" + selected source counter
        val topHeader = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topHeader.addView(TextView(activity).apply {
            text = "Nguồn"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        sourceCountLabel = TextView(activity).apply {
            setTextColor(LightKeyboardUi.textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = bodyFont
        }
        topHeader.addView(sourceCountLabel)
        container.addView(topHeader, marginBottom(12))

        // Dual Action Row: [+ Thêm nguồn]   [+ Tạo ghi chú]
        val actionCapsulesRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        btnPickFile = Button(activity).apply {
            text = "+  Thêm nguồn"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(
                LightKeyboardUi.nbCard,
                LightKeyboardUi.nbPillPressed,
                dp(24),
                LightKeyboardUi.nbBorder,
                dp(1)
            )
            minHeight = dp(46)
            setOnClickListener {
                if (!isIngesting) onRequestPickDocument()
            }
        }
        btnCreateNote = Button(activity).apply {
            text = "+  Tạo ghi chú"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(
                LightKeyboardUi.nbCard,
                LightKeyboardUi.nbPillPressed,
                dp(24),
                LightKeyboardUi.nbBorder,
                dp(1)
            )
            minHeight = dp(46)
            setOnClickListener {
                if (!isIngesting) promptCreateManualNote()
            }
        }
        actionCapsulesRow.addView(btnPickFile, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(8) })
        actionCapsulesRow.addView(btnCreateNote, LinearLayout.LayoutParams(0, dp(46), 1f))
        container.addView(actionCapsulesRow, marginBottom(12))

        // Web URL input box (clean input + send arrow)
        val webBox = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GboardStyle.rounded(LightKeyboardUi.nbCard, dp(18), LightKeyboardUi.nbBorder, dp(1))
            setPadding(dp(14), dp(6), dp(8), dp(6))
        }

        urlInput = EditText(activity).apply {
            hint = "Dán link trang web (https://...) để nạp nguồn"
            setTextColor(LightKeyboardUi.textPrimary)
            setHintTextColor(LightKeyboardUi.textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = bodyFont
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_DONE
            isSingleLine = true
            background = null
            setPadding(0, dp(6), dp(8), dp(6))
            minHeight = dp(40)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    ingestUrl(text.toString())
                    true
                } else {
                    false
                }
            }
        }
        webBox.addView(urlInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        btnAddUrlArrow = TextView(activity).apply {
            text = "→"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GboardStyle.circleState(LightKeyboardUi.nbPillPressed, GboardStyle.accentBlue)
            contentDescription = "Nạp nguồn từ URL"
            isClickable = true
            isFocusable = true
            setOnClickListener { ingestUrl(urlInput.text.toString()) }
        }
        webBox.addView(btnAddUrlArrow, LinearLayout.LayoutParams(dp(36), dp(36)))
        container.addView(webBox, marginBottom(10))

        // Live extraction progress status
        ingestStatusText = TextView(activity).apply {
            setTextColor(GboardStyle.accentBlueSoft)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = bodyFont
            visibility = View.GONE
            setPadding(dp(2), dp(2), dp(2), dp(8))
        }
        container.addView(ingestStatusText)

        // Subheader bar: "Chọn tất cả [✓]"
        val selectAllBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(2), dp(8))
        }
        selectAllBar.addView(TextView(activity).apply {
            text = "≡"
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding(0, 0, dp(8), 0)
        })
        selectAllBar.addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))

        val selectAllTapArea = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(6), dp(4), dp(2), dp(4))
            setOnClickListener {
                val snap = NotebookStore.load(activity)
                if (snap.sources.isNotEmpty()) {
                    val allChecked = snap.sources.all { it.selected }
                    NotebookStore.setAllSelected(activity, !allChecked)
                    refresh()
                }
            }
        }
        selectAllLabel = TextView(activity).apply {
            text = "Chọn tất cả"
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = bodyFont
            setPadding(0, 0, dp(8), 0)
        }
        selectAllTapArea.addView(selectAllLabel)

        btnSelectAllBox = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        selectAllTapArea.addView(btnSelectAllBox, LinearLayout.LayoutParams(dp(20), dp(20)))
        selectAllBar.addView(selectAllTapArea)
        container.addView(selectAllBar)

        sourcesListContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        container.addView(sourcesListContainer)

        refresh()
        return container
    }

    fun handlePickedDocumentUri(uri: Uri) {
        if (isIngesting) return
        val apiKey = KeyboardPrefs.getApiKey(activity)

        setIngesting(true, "Đang đọc và trích xuất nội dung tài liệu...")
        Thread {
            val result = SourceExtractor.extractFromFileUri(
                context = activity,
                uri = uri,
                geminiApiKey = apiKey,
                onProgress = { msg ->
                    mainHandler.post {
                        if (isIngesting) {
                            ingestStatusText.text = msg
                            ingestStatusText.visibility = View.VISIBLE
                        }
                    }
                }
            )
            mainHandler.post {
                setIngesting(false, null)
                result.fold(
                    onSuccess = { extracted ->
                        NotebookStore.addSource(
                            context = activity,
                            title = extracted.title,
                            type = extracted.type,
                            originLabel = extracted.originLabel,
                            extractedText = extracted.text
                        )
                        refresh()
                        Toast.makeText(
                            activity,
                            "Đã nạp \"${extracted.title}\" (${extracted.text.length} ký tự)",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(activity, err.message ?: "Lỗi nạp tệp", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }.start()
    }

    private fun ingestUrl(rawUrl: String) {
        if (isIngesting) return
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            Toast.makeText(activity, "Hãy nhập hoặc dán đường link URL.", Toast.LENGTH_SHORT).show()
            return
        }

        setIngesting(true, "Đang tải nội dung trang web...")
        Thread {
            val result = SourceExtractor.extractFromUrl(trimmed)
            mainHandler.post {
                setIngesting(false, null)
                result.fold(
                    onSuccess = { extracted ->
                        NotebookStore.addSource(
                            context = activity,
                            title = extracted.title,
                            type = SourceType.URL,
                            originLabel = extracted.originLabel,
                            extractedText = extracted.text
                        )
                        urlInput.setText("")
                        refresh()
                        Toast.makeText(
                            activity,
                            "Đã nạp link \"${extracted.title}\"",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    onFailure = { err ->
                        Toast.makeText(activity, err.message ?: "Lỗi tải URL", Toast.LENGTH_LONG).show()
                    }
                )
            }
        }.start()
    }

    fun refresh() {
        if (!::sourcesListContainer.isInitialized) return
        val bodyFont = LightKeyboardUi.bodyTypeface(activity)
        val snap = NotebookStore.load(activity)
        val allSources = snap.sources
        val selectedCount = allSources.count { it.selected }

        sourceCountLabel.text = "$selectedCount/${allSources.size} nguồn đã chọn"

        val allSelected = allSources.isNotEmpty() && selectedCount == allSources.size
        styleCheckboxView(btnSelectAllBox, allSelected, selectedCount in 1 until allSources.size)

        sourcesListContainer.removeAllViews()
        if (allSources.isEmpty()) {
            sourcesListContainer.addView(TextView(activity).apply {
                text = "Chưa có nguồn nào.\nBấm \"+ Thêm nguồn\" để chọn PDF, DOCX, TXT, bấm \"+ Tạo ghi chú\", hoặc dán URL ở trên."
                setTextColor(LightKeyboardUi.textMuted)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = bodyFont
                background = GboardStyle.rounded(LightKeyboardUi.nbCard, dp(14), LightKeyboardUi.nbBorder, dp(1))
                setPadding(dp(14), dp(16), dp(14), dp(16))
            })
            return
        }

        for (src in allSources) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GboardStyle.stateRounded(
                    if (src.selected) LightKeyboardUi.nbCard else LightKeyboardUi.nbSurface,
                    LightKeyboardUi.nbPillPressed,
                    dp(14),
                    if (src.selected) LightKeyboardUi.nbBorder else Color.parseColor("#25272C"),
                    dp(1)
                )
                setPadding(dp(10), dp(9), dp(8), dp(9))
            }

            val badgeColor = when (src.type) {
                SourceType.PDF -> Color.parseColor("#EF4444")
                SourceType.DOCX -> Color.parseColor("#3B82F6")
                SourceType.TXT -> Color.parseColor("#14B8A6")
                SourceType.URL -> Color.parseColor("#A855F7")
            }
            val badge = TextView(activity).apply {
                text = src.type.badge
                setTextColor(badgeColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                background = GboardStyle.rounded(Color.parseColor("#1AFFFFFF"), dp(6), badgeColor, dp(1))
                setPadding(dp(5), dp(3), dp(5), dp(3))
            }
            row.addView(badge, LinearLayout.LayoutParams(dp(40), dp(26)).apply {
                marginEnd = dp(10)
            })

            val infoCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setOnClickListener { showSourcePreviewDialog(src) }
            }
            infoCol.addView(TextView(activity).apply {
                text = src.title
                setTextColor(LightKeyboardUi.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            infoCol.addView(TextView(activity).apply {
                val originPrefix = if (src.type == SourceType.PDF && src.originLabel.contains("trang")) {
                    "${src.originLabel} • "
                } else {
                    ""
                }
                text = "${originPrefix}${src.extractedText.length} ký tự • Chạm xem nội dung"
                setTextColor(LightKeyboardUi.textMuted)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = bodyFont
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            row.addView(infoCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            // Source checkbox
            val srcCheckWrapper = LinearLayout(activity).apply {
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                contentDescription = "Chọn hoặc bỏ chọn ${src.title}"
                setOnClickListener {
                    NotebookStore.setSourceSelected(activity, src.id, !src.selected)
                    refresh()
                }
            }
            val srcCheck = TextView(activity).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
            }
            styleCheckboxView(srcCheck, checked = src.selected, indeterminate = false)
            srcCheckWrapper.addView(srcCheck, LinearLayout.LayoutParams(dp(20), dp(20)))
            row.addView(srcCheckWrapper, LinearLayout.LayoutParams(dp(36), dp(36)))

            val btnDelete = Button(activity).apply {
                text = "✕"
                setTextColor(GboardStyle.errorText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                background = GboardStyle.stateRounded(LightKeyboardUi.nbPill, GboardStyle.errorBg, dp(10))
                minHeight = dp(34)
                minimumHeight = dp(34)
                minWidth = dp(34)
                minimumWidth = dp(34)
                setPadding(0, 0, 0, 0)
                contentDescription = "Xoá nguồn ${src.title}"
                setOnClickListener {
                    NotebookStore.deleteSource(activity, src.id)
                    refresh()
                }
            }
            row.addView(btnDelete, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(4) })

            sourcesListContainer.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(6)
            })
        }
    }

    private fun styleCheckboxView(tv: TextView, checked: Boolean, indeterminate: Boolean) {
        tv.text = when {
            checked -> "✓"
            indeterminate -> "–"
            else -> ""
        }
        tv.setTextColor(Color.parseColor("#0F172A"))
        tv.background = GboardStyle.rounded(
            fillColor = if (checked || indeterminate) LightKeyboardUi.tabActiveBg else Color.TRANSPARENT,
            radiusPx = dp(5),
            strokeColor = if (checked || indeterminate) LightKeyboardUi.tabActiveBg else LightKeyboardUi.textSecondary,
            strokePx = dp(2)
        )
    }

    private fun setIngesting(active: Boolean, message: String?) {
        isIngesting = active
        btnPickFile.isEnabled = !active
        btnCreateNote.isEnabled = !active
        btnAddUrlArrow.isEnabled = !active
        btnPickFile.alpha = if (active) 0.55f else 1f
        btnCreateNote.alpha = if (active) 0.55f else 1f
        btnAddUrlArrow.alpha = if (active) 0.55f else 1f
        if (!message.isNullOrBlank()) {
            ingestStatusText.text = message
            ingestStatusText.visibility = View.VISIBLE
        } else {
            ingestStatusText.visibility = View.GONE
        }
    }

    private fun promptCreateManualNote() {
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        val titleInput = EditText(activity).apply {
            hint = "Tiêu đề ghi chú (vd: Tóm tắt chương 1)"
            isSingleLine = true
        }
        val bodyInput = EditText(activity).apply {
            hint = "Dán hoặc nhập nội dung ghi chú vào đây..."
            minLines = 5
            gravity = Gravity.TOP or Gravity.START
        }
        layout.addView(titleInput)
        layout.addView(bodyInput)

        AlertDialog.Builder(activity)
            .setTitle("Tạo ghi chú vào NotebookLM")
            .setView(layout)
            .setPositiveButton("Lưu ghi chú") { _, _ ->
                val title = titleInput.text.toString().trim().ifEmpty { "Ghi chú nhanh" }
                val body = bodyInput.text.toString().trim()
                if (body.isNotEmpty()) {
                    NotebookStore.addSource(
                        context = activity,
                        title = title,
                        type = SourceType.TXT,
                        originLabel = "Ghi chú trong app",
                        extractedText = body
                    )
                    refresh()
                    Toast.makeText(activity, "Đã lưu ghi chú \"$title\"", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(activity, "Nội dung ghi chú đang trống.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Huỷ", null)
            .show()
    }

    private fun showSourcePreviewDialog(src: NotebookSource) {
        val scroll = ScrollView(activity)
        val hasPageMarkers = src.extractedText.contains("[Trang ")
        val headerNote = if (src.type == SourceType.PDF && !hasPageMarkers) {
            "⚠ Tệp PDF này được nạp trước khi bật chế độ đọc từng trang nên có thể bị thiếu đoạn cuối. Hãy bấm \"+ Thêm nguồn\" nạp lại tệp này để trích xuất đủ 100% các trang.\n\n"
        } else {
            "Tổng dung lượng: ${src.extractedText.length} ký tự\n\n"
        }
        val body = src.extractedText.take(45000) +
            if (src.extractedText.length > 45000) "\n\n... (đã hiển thị 45.000/${src.extractedText.length} ký tự)" else ""
        val tv = TextView(activity).apply {
            text = headerNote + body
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextIsSelectable(true)
        }
        scroll.addView(tv)
        AlertDialog.Builder(activity)
            .setTitle("${src.type.badge}: ${src.title}")
            .setView(scroll)
            .setPositiveButton("Đóng", null)
            .show()
    }

    private fun marginBottom(dpVal: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(dpVal)
        }
    }
}
