package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * Pure Accessibility overlay sheet for Touch-to-Copy text sweep selection ("quét chữ")
 * and copying without launching any background Activity popup.
 */
object TouchCopySweepSheet {

    interface Host {
        fun onDismiss()
        fun onAddMore(currentText: String)
        fun onCopied(copiedText: String)
    }

    class SheetRefs(
        val rootView: FrameLayout,
        val textView: SweepSelectTextView,
        val btnCopySelection: Button,
        val btnCopyAll: Button,
        val btnSelectAll: Button,
        val btnModeToggle: Button,
        val btnAddMore: Button,
        val subtitleLabel: TextView
    )

    fun build(
        context: Context,
        capturedText: String,
        host: Host
    ): SheetRefs {
        val bodyFont = LightKeyboardUi.bodyTypeface(context)
        val dm = context.resources.displayMetrics
        val maxTextViewportPx = (dm.heightPixels * 0.42f).toInt().coerceIn(dp(context, 160), dp(context, 420))

        lateinit var subtitleLabel: TextView
        lateinit var btnCopySelection: Button
        lateinit var btnModeToggle: Button
        lateinit var sweepTextView: SweepSelectTextView

        val backdrop = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    host.onDismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.parseColor("#8C000000"))
            isFocusableInTouchMode = true
            isClickable = true
            setOnClickListener { host.onDismiss() }
        }

        val cardWrapper = FrameLayout(context).apply {
            isClickable = true
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GboardStyle.rounded(
                Color.parseColor("#0F172A"),
                dp(context, 24),
                Color.parseColor("#334155"),
                dp(context, 1)
            )
            elevation = dp(context, 16).toFloat()
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 16))
        }

        // Header Row
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(context, 10))
        }

        val iconBadge = FrameLayout(context).apply {
            background = GboardStyle.circleState(Color.parseColor("#1A22C55E"), Color.parseColor("#3322C55E"))
            addView(ImageView(context).apply {
                setImageDrawable(GboardIcons.drawable(GboardIcons.Type.TOUCH_COPY, Color.parseColor("#4ADE80"), dp(context, 20)))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = "Chạm để chép"
            }, FrameLayout.LayoutParams(dp(context, 22), dp(context, 22), Gravity.CENTER))
        }
        header.addView(iconBadge, LinearLayout.LayoutParams(dp(context, 38), dp(context, 38)).apply {
            marginEnd = dp(context, 10)
        })

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleCol.addView(TextView(context).apply {
            text = "Chạm để chép"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            maxLines = 1
        })
        subtitleLabel = TextView(context).apply {
            text = "${capturedText.length} ký tự • Kéo trên chữ để quét chọn"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = bodyFont
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        titleCol.addView(subtitleLabel)
        header.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(context, 6)
        })

        btnModeToggle = Button(context).apply {
            text = "Quét chữ"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            minHeight = dp(context, 34)
            minimumHeight = dp(context, 34)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(context, 10), 0, dp(context, 10), 0)
            contentDescription = "Chuyển chế độ quét chữ hoặc cuộn"
        }
        header.addView(btnModeToggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 34)).apply {
            marginEnd = dp(context, 6)
        })

        val btnSelectAll = Button(context).apply {
            text = "Chọn hết"
            isAllCaps = false
            setTextColor(Color.parseColor("#4ADE80"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(
                Color.parseColor("#1E293B"),
                Color.parseColor("#334155"),
                dp(context, 14)
            )
            minHeight = dp(context, 34)
            minimumHeight = dp(context, 34)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(context, 10), 0, dp(context, 10), 0)
        }
        header.addView(btnSelectAll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 34)).apply {
            marginEnd = dp(context, 6)
        })

        header.addView(ImageButton(context).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.CLOSE, Color.parseColor("#CBD5E1"), dp(context, 18)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            background = GboardStyle.circleState(Color.parseColor("#1E293B"), Color.parseColor("#334155"))
            contentDescription = "Đóng"
            setOnClickListener { host.onDismiss() }
        }, LinearLayout.LayoutParams(dp(context, 34), dp(context, 34)))

        card.addView(header)

        // Selectable Sweep Viewport
        val textBox = FrameLayout(context).apply {
            background = GboardStyle.rounded(
                Color.parseColor("#0B1220"),
                dp(context, 16),
                Color.parseColor("#1E293B"),
                dp(context, 1)
            )
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
        }
        val scroll = MaxHeightScrollView(context, maxTextViewportPx).apply {
            isVerticalScrollBarEnabled = true
        }

        fun updateSelectionUi(selected: String) {
            val hasSelection = selected.isNotEmpty()
            if (hasSelection) {
                btnCopySelection.background = GboardStyle.stateRounded(
                    Color.parseColor("#93C5FD"),
                    Color.parseColor("#60A5FA"),
                    dp(context, 16)
                )
                btnCopySelection.setTextColor(Color.parseColor("#0B1D3A"))
                btnCopySelection.alpha = 1f
                subtitleLabel.text = "Đang chọn ${selected.length} / ${capturedText.length} ký tự"
            } else {
                btnCopySelection.background = GboardStyle.stateRounded(
                    Color.parseColor("#1E293B"),
                    Color.parseColor("#334155"),
                    dp(context, 16)
                )
                btnCopySelection.setTextColor(Color.parseColor("#94A3B8"))
                btnCopySelection.alpha = 0.85f
                subtitleLabel.text = if (sweepTextView.isSweepMode) {
                    "${capturedText.length} ký tự • Chạm hoặc kéo để quét chữ"
                } else {
                    "${capturedText.length} ký tự • Kéo để cuộn (giữ nhẹ để quét)"
                }
            }
        }

        fun updateModeToggleUi(sweepOn: Boolean) {
            if (sweepOn) {
                btnModeToggle.text = "Quét chữ"
                btnModeToggle.background = GboardStyle.stateRounded(
                    Color.parseColor("#166534"),
                    Color.parseColor("#15803D"),
                    dp(context, 14)
                )
                btnModeToggle.setTextColor(Color.parseColor("#DCFCE7"))
            } else {
                btnModeToggle.text = "Cuộn"
                btnModeToggle.background = GboardStyle.stateRounded(
                    Color.parseColor("#1E293B"),
                    Color.parseColor("#334155"),
                    dp(context, 14)
                )
                btnModeToggle.setTextColor(Color.parseColor("#CBD5E1"))
            }
            updateSelectionUi(sweepTextView.getSelectedText())
        }

        sweepTextView = SweepSelectTextView(context, capturedText, bodyFont) { selected ->
            updateSelectionUi(selected)
        }
        scroll.addView(sweepTextView, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        textBox.addView(scroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        card.addView(textBox, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(context, 12) })

        btnModeToggle.setOnClickListener {
            sweepTextView.isSweepMode = !sweepTextView.isSweepMode
            updateModeToggleUi(sweepTextView.isSweepMode)
        }
        btnSelectAll.setOnClickListener {
            if (sweepTextView.getSelectedText().length == capturedText.length) {
                sweepTextView.clearSelection()
            } else {
                sweepTextView.selectAll()
            }
        }

        // Action Footer
        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val btnAddMore = Button(context).apply {
            text = "+ Chọn thêm"
            isAllCaps = false
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(
                Color.parseColor("#1E293B"),
                Color.parseColor("#334155"),
                dp(context, 16)
            )
            minHeight = dp(context, 46)
            minimumHeight = dp(context, 46)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(context, 12), 0, dp(context, 12), 0)
            setOnClickListener {
                host.onAddMore(capturedText)
            }
        }
        footer.addView(btnAddMore, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 46)).apply {
            marginEnd = dp(context, 8)
        })

        btnCopySelection = Button(context).apply {
            text = "Chép đoạn chọn"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            minHeight = dp(context, 46)
            minimumHeight = dp(context, 46)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(context, 10), 0, dp(context, 10), 0)
            setOnClickListener {
                val selected = sweepTextView.getSelectedText()
                if (selected.isEmpty()) {
                    Toast.makeText(
                        context,
                        "Chạm từ hoặc kéo trên chữ ở trên để quét chọn đoạn cần chép",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    copyTextToSystem(context, selected, "Đã chép phần đã chọn")
                    host.onCopied(selected)
                }
            }
        }
        footer.addView(btnCopySelection, LinearLayout.LayoutParams(0, dp(context, 46), 1f).apply {
            marginEnd = dp(context, 8)
        })

        val btnCopyAll = Button(context).apply {
            text = "Chép tất cả"
            isAllCaps = false
            setTextColor(Color.parseColor("#052E16"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(
                Color.parseColor("#4ADE80"),
                Color.parseColor("#22C55E"),
                dp(context, 16)
            )
            minHeight = dp(context, 46)
            minimumHeight = dp(context, 46)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(context, 12), 0, dp(context, 12), 0)
            setOnClickListener {
                if (capturedText.isNotEmpty()) {
                    copyTextToSystem(context, capturedText, "Đã sao chép tất cả")
                    host.onCopied(capturedText)
                }
            }
        }
        footer.addView(btnCopyAll, LinearLayout.LayoutParams(0, dp(context, 46), 1f))
        card.addView(footer)

        val maxCardWidthPx = dp(context, 560).coerceAtMost((dm.widthPixels - dp(context, 24)).coerceAtLeast(dp(context, 280)))
        cardWrapper.addView(card, FrameLayout.LayoutParams(
            maxCardWidthPx,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        backdrop.addView(cardWrapper, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            bottomMargin = dp(context, 22)
        })

        updateModeToggleUi(sweepTextView.isSweepMode)
        backdrop.post { backdrop.requestFocus() }

        return SheetRefs(
            rootView = backdrop,
            textView = sweepTextView,
            btnCopySelection = btnCopySelection,
            btnCopyAll = btnCopyAll,
            btnSelectAll = btnSelectAll,
            btnModeToggle = btnModeToggle,
            btnAddMore = btnAddMore,
            subtitleLabel = subtitleLabel
        )
    }

    fun copyTextToSystem(context: Context, text: String, toastMessage: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("LightKeyboard", text))
            ClipboardStore(context).apply {
                load()
                add(text)
            }
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
        }
    }

    private fun dp(context: Context, v: Int): Int = GboardStyle.dp(context, v)

    /**
     * Custom in-view sweep-selectable TextView (no system floating selection popups needed).
     * Single tap selects a word/number token; drag sweeps across arbitrary substrings smoothly.
     */
    class SweepSelectTextView(
        context: Context,
        private val rawText: String,
        bodyFont: Typeface,
        private val onSelectionChanged: (String) -> Unit
    ) : TextView(context) {

        var isSweepMode: Boolean = true
        private var selStart = -1
        private var selEnd = -1
        private var anchorOffset = -1
        private var downX = 0f
        private var downY = 0f
        private var didDrag = false
        private var activeHoldSweep = false
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        private val handlerMain = Handler(Looper.getMainLooper())
        private var longHoldTask: Runnable? = null

        init {
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = bodyFont
            setLineSpacing(0f, 1.35f)
            isClickable = true
            isFocusable = true
            renderText()
        }

        fun selectAll() {
            setSelectionRange(0, rawText.length)
        }

        fun clearSelection() {
            setSelectionRange(-1, -1)
        }

        fun setSelectionRange(start: Int, end: Int) {
            if (start < 0 || end < 0 || start == end) {
                selStart = -1
                selEnd = -1
            } else {
                selStart = start.coerceIn(0, rawText.length)
                selEnd = end.coerceIn(0, rawText.length)
            }
            renderText()
            onSelectionChanged(getSelectedText())
        }

        fun getSelectedText(): String {
            if (selStart < 0 || selEnd < 0 || selStart == selEnd) return ""
            val lo = minOf(selStart, selEnd).coerceIn(0, rawText.length)
            val hi = maxOf(selStart, selEnd).coerceIn(0, rawText.length)
            return if (hi > lo) rawText.substring(lo, hi) else ""
        }

        private fun renderText() {
            val sb = SpannableStringBuilder(rawText)
            if (selStart >= 0 && selEnd >= 0 && selStart != selEnd) {
                val lo = minOf(selStart, selEnd).coerceIn(0, rawText.length)
                val hi = maxOf(selStart, selEnd).coerceIn(0, rawText.length)
                if (hi > lo) {
                    sb.setSpan(
                        BackgroundColorSpan(Color.parseColor("#7722C55E")),
                        lo,
                        hi,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    sb.setSpan(
                        ForegroundColorSpan(Color.WHITE),
                        lo,
                        hi,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }
            text = sb
        }

        private fun offsetAtTouch(x: Float, y: Float): Int {
            val tvLayout = layout ?: return -1
            val contentX = (x - totalPaddingLeft + scrollX).coerceAtLeast(0f)
            val contentY = (y - totalPaddingTop + scrollY).coerceIn(0f, (tvLayout.height - 1).coerceAtLeast(0).toFloat())
            val line = tvLayout.getLineForVertical(contentY.toInt())
            return tvLayout.getOffsetForHorizontal(line, contentX).coerceIn(0, rawText.length)
        }

        private fun selectTokenAround(offset: Int) {
            if (rawText.isEmpty() || offset < 0) return
            val clamped = offset.coerceIn(0, (rawText.length - 1).coerceAtLeast(0))
            if (rawText[clamped].isWhitespace()) {
                clearSelection()
                return
            }
            var lo = clamped
            var hi = clamped + 1
            while (lo > 0 && !rawText[lo - 1].isWhitespace()) lo--
            while (hi < rawText.length && !rawText[hi].isWhitespace()) hi++
            setSelectionRange(lo, hi)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    didDrag = false
                    anchorOffset = offsetAtTouch(event.x, event.y)
                    activeHoldSweep = isSweepMode
                    longHoldTask?.let { handlerMain.removeCallbacks(it) }
                    longHoldTask = null
                    if (isSweepMode) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    } else {
                        val r = Runnable {
                            activeHoldSweep = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                            if (anchorOffset >= 0) {
                                selectTokenAround(anchorOffset)
                            }
                        }
                        longHoldTask = r
                        handlerMain.postDelayed(r, 170L)
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = abs(event.x - downX)
                    val dy = abs(event.y - downY)
                    if (!didDrag && (dx > touchSlop * 0.6f || dy > touchSlop * 0.6f)) {
                        didDrag = true
                        if (!activeHoldSweep) {
                            longHoldTask?.let { handlerMain.removeCallbacks(it) }
                            longHoldTask = null
                            return false
                        }
                    }
                    if (activeHoldSweep && didDrag && anchorOffset >= 0) {
                        val cur = offsetAtTouch(event.x, event.y)
                        if (cur >= 0) {
                            setSelectionRange(anchorOffset, cur)
                        }
                        return true
                    }
                    return activeHoldSweep
                }
                MotionEvent.ACTION_UP -> {
                    longHoldTask?.let { handlerMain.removeCallbacks(it) }
                    longHoldTask = null
                    parent?.requestDisallowInterceptTouchEvent(false)
                    if (!didDrag && anchorOffset >= 0) {
                        selectTokenAround(anchorOffset)
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    longHoldTask?.let { handlerMain.removeCallbacks(it) }
                    longHoldTask = null
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return false
                }
                else -> return super.onTouchEvent(event)
            }
        }
    }
}
