package com.example

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.text.style.UnderlineSpan
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

class InlineTextBuffer {
    private val beforeCursor = StringBuilder()
    private val session = Telex.Session()
    private val afterCursor = StringBuilder()

    private class CaretSpan(
        private val color: Int,
        private val visible: Boolean,
        private val leftPadPx: Float,
        private val strokePx: Float,
        private val rightPadPx: Float
    ) : ReplacementSpan() {
        private val caretRect = RectF()

        override fun getSize(
            paint: Paint,
            text: CharSequence?,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?
        ): Int {
            return (leftPadPx + strokePx + rightPadPx).roundToInt().coerceAtLeast(2)
        }

        override fun draw(
            canvas: Canvas,
            text: CharSequence?,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint
        ) {
            if (!visible) return
            val fontMetrics = paint.fontMetrics
            val lineTop = y + fontMetrics.ascent * 0.88f
            val lineBottom = y + fontMetrics.descent * 0.30f
            if (lineBottom <= lineTop) return

            val prevColor = paint.color
            val prevStyle = paint.style
            paint.color = color
            paint.style = Paint.Style.FILL
            val left = x + leftPadPx
            caretRect.set(left, lineTop, left + strokePx, lineBottom)
            val radius = strokePx * 0.45f
            canvas.drawRoundRect(caretRect, radius, radius, paint)
            paint.color = prevColor
            paint.style = prevStyle
        }
    }

    fun fullText(): String {
        val sb = StringBuilder(beforeCursor.length + session.currentText.length + afterCursor.length)
        sb.append(beforeCursor)
        sb.append(session.currentText)
        sb.append(afterCursor)
        return sb.toString()
    }

    fun caretIndex(): Int = beforeCursor.length + session.currentText.length

    fun isEmpty(): Boolean = beforeCursor.isEmpty() && session.isEmpty() && afterCursor.isEmpty()

    fun clear() {
        beforeCursor.clear()
        session.clear()
        afterCursor.clear()
    }

    fun setText(text: String) {
        beforeCursor.clear()
        beforeCursor.append(text)
        session.clear()
        afterCursor.clear()
    }

    fun finishComposing() {
        if (!session.isEmpty()) {
            beforeCursor.append(session.currentText)
            session.clear()
        }
    }

    fun setCursorPosition(rawPos: Int) {
        finishComposing()
        val full = StringBuilder(beforeCursor.length + afterCursor.length)
            .append(beforeCursor)
            .append(afterCursor)
            .toString()
        val clamped = rawPos.coerceIn(0, full.length)
        beforeCursor.clear()
        afterCursor.clear()
        beforeCursor.append(full.substring(0, clamped))
        afterCursor.append(full.substring(clamped))
    }

    fun moveCursorBy(delta: Int) {
        if (delta == 0) return
        setCursorPosition(caretIndex() + delta)
    }

    fun moveCursorHome() {
        val pos = caretIndex()
        val full = fullText()
        val lineStart = if (pos <= 0) 0 else {
            val prevNl = full.lastIndexOf('\n', pos - 1)
            if (prevNl >= 0) prevNl + 1 else 0
        }
        setCursorPosition(lineStart)
    }

    fun moveCursorEnd() {
        val pos = caretIndex()
        val full = fullText()
        val nextNl = full.indexOf('\n', pos)
        setCursorPosition(if (nextNl >= 0) nextNl else full.length)
    }

    fun moveCursorVertical(direction: Int) {
        val full = fullText()
        if (full.isEmpty()) return
        val pos = caretIndex()
        val curLineStart = if (pos <= 0) 0 else {
            val prevNl = full.lastIndexOf('\n', pos - 1)
            if (prevNl >= 0) prevNl + 1 else 0
        }
        val col = pos - curLineStart
        if (direction < 0) {
            if (curLineStart <= 0) {
                setCursorPosition(0)
                return
            }
            val prevLineEnd = curLineStart - 1
            val prevLineStart = if (prevLineEnd <= 0) 0 else {
                val nl = full.lastIndexOf('\n', prevLineEnd - 1)
                if (nl >= 0) nl + 1 else 0
            }
            val prevLen = prevLineEnd - prevLineStart
            setCursorPosition(prevLineStart + col.coerceAtMost(prevLen))
        } else {
            val curLineEnd = full.indexOf('\n', pos).let { if (it >= 0) it else full.length }
            if (curLineEnd >= full.length) {
                setCursorPosition(full.length)
                return
            }
            val nextLineStart = curLineEnd + 1
            val nextLineEnd = full.indexOf('\n', nextLineStart).let { if (it >= 0) it else full.length }
            val nextLen = nextLineEnd - nextLineStart
            setCursorPosition(nextLineStart + col.coerceAtMost(nextLen))
        }
    }

    fun logicalIndexFromDisplayOffset(displayOffset: Int, isFocused: Boolean): Int {
        val fullLen = fullText().length
        if (isEmpty()) return 0
        val caret = caretIndex()
        val raw = if (isFocused && displayOffset > caret) {
            displayOffset - 1
        } else {
            displayOffset
        }
        return raw.coerceIn(0, fullLen)
    }

    fun appendLetter(ch: Char, useVietnamese: Boolean) {
        if (!useVietnamese) {
            finishComposing()
            beforeCursor.append(ch)
        } else {
            if (session.isEmpty()) {
                attachTrailingWordFromBeforeCursor()
            }
            session.step(ch)
        }
    }

    fun appendDigit(digit: Char) {
        finishComposing()
        beforeCursor.append(digit)
    }

    fun appendLiteral(text: String) {
        finishComposing()
        beforeCursor.append(text)
    }

    fun backspace(useVietnamese: Boolean) {
        if (useVietnamese) {
            if (!session.isEmpty()) {
                session.backspace()
                if (session.isEmpty()) {
                    attachTrailingWordFromBeforeCursor()
                }
                return
            }
            if (beforeCursor.isNotEmpty()) {
                deleteLastCodePoint(beforeCursor)
                attachTrailingWordFromBeforeCursor()
            }
            return
        }
        finishComposing()
        if (beforeCursor.isNotEmpty()) {
            deleteLastCodePoint(beforeCursor)
        }
    }

    private fun attachTrailingWordFromBeforeCursor() {
        if (beforeCursor.isEmpty()) return
        var start = beforeCursor.length
        while (start > 0 && beforeCursor[start - 1].isLetter()) {
            start--
        }
        if (start < beforeCursor.length && (beforeCursor.length - start) <= 12) {
            val word = beforeCursor.substring(start)
            beforeCursor.delete(start, beforeCursor.length)
            session.attachWord(word)
        }
    }

    private fun deleteLastCodePoint(sb: StringBuilder) {
        if (sb.isEmpty()) return
        val lastIdx = sb.length - 1
        if (lastIdx > 0 && Character.isLowSurrogate(sb[lastIdx]) && Character.isHighSurrogate(sb[lastIdx - 1])) {
            sb.delete(lastIdx - 1, sb.length)
        } else {
            sb.deleteCharAt(lastIdx)
        }
    }

    fun toDisplaySpannable(
        hint: String,
        isFocused: Boolean,
        textColor: Int,
        hintColor: Int,
        caretColor: Int,
        caretVisible: Boolean = true,
        density: Float = 2f
    ): CharSequence {
        val strokePx = (density * 1.6f).coerceAtLeast(2f)
        if (isEmpty()) {
            val sb = SpannableStringBuilder()
            if (isFocused) {
                sb.append("|")
                sb.setSpan(
                    CaretSpan(
                        color = caretColor,
                        visible = caretVisible,
                        leftPadPx = 0f,
                        strokePx = strokePx,
                        rightPadPx = density * 0.45f
                    ),
                    0,
                    1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            val start = sb.length
            sb.append(hint)
            sb.setSpan(ForegroundColorSpan(hintColor), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return sb
        }

        val sb = SpannableStringBuilder()
        sb.append(beforeCursor)
        val comp = session.currentText
        if (comp.isNotEmpty()) {
            val compStart = sb.length
            sb.append(comp)
            sb.setSpan(UnderlineSpan(), compStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val caretStart = sb.length
        if (isFocused) {
            sb.append("|")
            sb.setSpan(
                CaretSpan(
                    color = caretColor,
                    visible = caretVisible,
                    leftPadPx = 0f,
                    strokePx = strokePx,
                    rightPadPx = density * 0.45f
                ),
                caretStart,
                sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        sb.append(afterCursor)
        sb.setSpan(ForegroundColorSpan(textColor), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    companion object {
        fun attachInteractivePromptBehavior(
            scrollView: ScrollView,
            displayView: TextView,
            buffer: InlineTextBuffer,
            isFocusedProvider: () -> Boolean,
            onActivateAndTap: () -> Unit,
            onCursorChanged: () -> Unit
        ) {
            val touchSlop = ViewConfiguration.get(displayView.context).scaledTouchSlop.toFloat()
            var downX = 0f
            var downY = 0f
            var moved = false
            displayView.setOnTouchListener { _, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.x
                        downY = ev.y
                        moved = false
                        scrollView.parent?.requestDisallowInterceptTouchEvent(true)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!moved && (abs(ev.x - downX) > touchSlop || abs(ev.y - downY) > touchSlop)) {
                            moved = true
                        }
                        false
                    }
                    MotionEvent.ACTION_UP -> {
                        scrollView.parent?.requestDisallowInterceptTouchEvent(false)
                        if (!moved) {
                            val wasFocused = isFocusedProvider()
                            val preTapOffset = if (!buffer.isEmpty() && displayView.layout != null) {
                                displayView.getOffsetForPosition(ev.x, ev.y)
                            } else {
                                null
                            }
                            onActivateAndTap()
                            if (!buffer.isEmpty()) {
                                val targetOffset = preTapOffset ?: buffer.caretIndex()
                                val logical = buffer.logicalIndexFromDisplayOffset(targetOffset, wasFocused)
                                buffer.setCursorPosition(logical)
                            }
                            onCursorChanged()
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        scrollView.parent?.requestDisallowInterceptTouchEvent(false)
                        false
                    }
                    else -> false
                }
            }
        }

        fun scrollToCursorLine(scrollView: ScrollView, displayView: TextView, buffer: InlineTextBuffer) {
            scrollView.post {
                val layout = displayView.layout ?: return@post
                val caretOffset = buffer.caretIndex().coerceIn(0, layout.text?.length ?: 0)
                val line = layout.getLineForOffset(caretOffset)
                val lineTop = layout.getLineTop(line) + displayView.paddingTop
                val lineBottom = layout.getLineBottom(line) + displayView.paddingTop
                val scrollY = scrollView.scrollY
                val viewH = scrollView.height - scrollView.paddingTop - scrollView.paddingBottom
                if (viewH <= 0) return@post
                if (lineTop < scrollY) {
                    scrollView.scrollTo(0, lineTop)
                } else if (lineBottom > scrollY + viewH) {
                    scrollView.scrollTo(0, (lineBottom - viewH).coerceAtLeast(0))
                }
            }
        }
    }
}

class MaxHeightScrollView(
    context: Context,
    private val maxHeightPx: Int
) : ScrollView(context) {
    init {
        isVerticalScrollBarEnabled = true
        isVerticalFadingEdgeEnabled = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cappedSpec = MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, cappedSpec)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE) {
            parent?.requestDisallowInterceptTouchEvent(true)
        } else if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        return super.onTouchEvent(ev)
    }
}
