package com.example

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable

object GboardIcons {

    enum class Type {
        GRID_4,
        CLOSE,
        CLIPBOARD,
        TRANSLATE,
        AI_SPARK,
        BACK_ARROW,
        SWAP,
        RESIZE,
        NUMBER_ROW,
        TEXT_EDIT,
        SETTINGS,
        SHIFT,
        BACKSPACE,
        ENTER,
        PIN,
        EMOJI,
        EXPAND,
        THEME,
        KEYBOARD,
        NOTEBOOK,
        RESET,
        CHECK,
        FONT,
        SOUND_HAPTIC,
        FONT_SIZE,
        LANGUAGE,
        PLUS,
        IMAGE,
        PAPERCLIP,
        INSERT_TEXT,
        COPY,
        REGENERATE,
        SEND_UP,
        CHEVRON_LEFT,
        TRASH,
        EDIT_PENCIL,
        CHAT_MENU,
        MOVE_4WAY,
        HAPTIC_PHONE,
        MODE_FLOATING,
        MODE_SPLIT,
        MODE_ONE_HANDED,
        TOUCH_COPY,
        BROWSER,
        HOME,
        MORE_VERT,
        NEW_TAB,
        ZOOM_IN_MAGNIFIER,
        DESKTOP_SITE
    }

    fun drawable(type: Type, color: Int, sizePx: Int): Drawable {
        return VectorLikeDrawable(type, color, sizePx)
    }

    fun tabCountDrawable(count: Int, color: Int, sizePx: Int): Drawable {
        return TabCountDrawable(count.coerceAtLeast(1), color, sizePx)
    }

    private class VectorLikeDrawable(
        private val type: Type,
        private val color: Int,
        private val sizePx: Int
    ) : Drawable() {

        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = this@VectorLikeDrawable.color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = this@VectorLikeDrawable.color
            style = Paint.Style.FILL
        }

        override fun getIntrinsicWidth(): Int = sizePx
        override fun getIntrinsicHeight(): Int = sizePx

        override fun draw(canvas: Canvas) {
            val w = bounds.width().takeIf { it > 0 }?.toFloat() ?: sizePx.toFloat()
            val h = bounds.height().takeIf { it > 0 }?.toFloat() ?: sizePx.toFloat()
            val s = minOf(w, h)
            val cx = bounds.left + w / 2f
            val cy = bounds.top + h / 2f
            strokePaint.strokeWidth = (s * 0.088f).coerceAtLeast(2f)

            when (type) {
                Type.GRID_4 -> drawGrid4(canvas, cx, cy, s)
                Type.CLOSE -> drawClose(canvas, cx, cy, s)
                Type.CLIPBOARD -> drawClipboard(canvas, cx, cy, s)
                Type.TRANSLATE -> drawTranslate(canvas, cx, cy, s)
                Type.AI_SPARK -> drawAiSpark(canvas, cx, cy, s)
                Type.BACK_ARROW -> drawBackArrow(canvas, cx, cy, s)
                Type.SWAP -> drawSwap(canvas, cx, cy, s)
                Type.RESIZE -> drawResize(canvas, cx, cy, s)
                Type.NUMBER_ROW -> drawNumberRow(canvas, cx, cy, s)
                Type.TEXT_EDIT -> drawTextEdit(canvas, cx, cy, s)
                Type.SETTINGS -> drawSettings(canvas, cx, cy, s)
                Type.SHIFT -> drawShift(canvas, cx, cy, s)
                Type.BACKSPACE -> drawBackspace(canvas, cx, cy, s)
                Type.ENTER -> drawEnter(canvas, cx, cy, s)
                Type.PIN -> drawPin(canvas, cx, cy, s)
                Type.EMOJI -> drawEmoji(canvas, cx, cy, s)
                Type.EXPAND -> drawExpand(canvas, cx, cy, s)
                Type.THEME -> drawTheme(canvas, cx, cy, s)
                Type.KEYBOARD -> drawKeyboard(canvas, cx, cy, s)
                Type.NOTEBOOK -> drawNotebook(canvas, cx, cy, s)
                Type.RESET -> drawReset(canvas, cx, cy, s)
                Type.CHECK -> drawCheck(canvas, cx, cy, s)
                Type.FONT -> drawFont(canvas, cx, cy, s)
                Type.SOUND_HAPTIC -> drawSoundHaptic(canvas, cx, cy, s)
                Type.FONT_SIZE -> drawFontSize(canvas, cx, cy, s)
                Type.LANGUAGE -> drawLanguage(canvas, cx, cy, s)
                Type.PLUS -> drawPlus(canvas, cx, cy, s)
                Type.IMAGE -> drawImage(canvas, cx, cy, s)
                Type.PAPERCLIP -> drawPaperclip(canvas, cx, cy, s)
                Type.INSERT_TEXT -> drawInsertText(canvas, cx, cy, s)
                Type.COPY -> drawCopy(canvas, cx, cy, s)
                Type.REGENERATE -> drawRegenerate(canvas, cx, cy, s)
                Type.SEND_UP -> drawSendUp(canvas, cx, cy, s)
                Type.CHEVRON_LEFT -> drawChevronLeft(canvas, cx, cy, s)
                Type.TRASH -> drawTrash(canvas, cx, cy, s)
                Type.EDIT_PENCIL -> drawEditPencil(canvas, cx, cy, s)
                Type.CHAT_MENU -> drawChatMenu(canvas, cx, cy, s)
                Type.MOVE_4WAY -> drawMove4Way(canvas, cx, cy, s)
                Type.HAPTIC_PHONE -> drawHapticPhone(canvas, cx, cy, s)
                Type.MODE_FLOATING -> drawModeFloating(canvas, cx, cy, s)
                Type.MODE_SPLIT -> drawModeSplit(canvas, cx, cy, s)
                Type.MODE_ONE_HANDED -> drawModeOneHanded(canvas, cx, cy, s)
                Type.TOUCH_COPY -> drawTouchCopy(canvas, cx, cy, s)
                Type.BROWSER -> drawBrowser(canvas, cx, cy, s)
                Type.HOME -> drawHome(canvas, cx, cy, s)
                Type.MORE_VERT -> drawMoreVert(canvas, cx, cy, s)
                Type.NEW_TAB -> drawNewTab(canvas, cx, cy, s)
                Type.ZOOM_IN_MAGNIFIER -> drawZoomInMagnifier(canvas, cx, cy, s)
                Type.DESKTOP_SITE -> drawDesktopSite(canvas, cx, cy, s)
            }
        }

        private fun drawGrid4(c: Canvas, cx: Float, cy: Float, s: Float) {
            val box = s * 0.25f
            val gap = s * 0.11f
            val r = s * 0.07f
            val left1 = cx - gap / 2f - box
            val left2 = cx + gap / 2f
            val top1 = cy - gap / 2f - box
            val top2 = cy + gap / 2f
            c.drawRoundRect(RectF(left1, top1, left1 + box, top1 + box), r, r, strokePaint)
            c.drawRoundRect(RectF(left2, top1, left2 + box, top1 + box), r, r, strokePaint)
            c.drawRoundRect(RectF(left1, top2, left1 + box, top2 + box), r, r, strokePaint)
            c.drawRoundRect(RectF(left2, top2, left2 + box, top2 + box), r, r, strokePaint)
        }

        private fun drawClose(c: Canvas, cx: Float, cy: Float, s: Float) {
            val half = s * 0.26f
            c.drawLine(cx - half, cy - half, cx + half, cy + half, strokePaint)
            c.drawLine(cx + half, cy - half, cx - half, cy + half, strokePaint)
        }

        private fun drawClipboard(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.54f
            val h = s * 0.66f
            val left = cx - w / 2f
            val top = cy - h / 2f + s * 0.04f
            c.drawRoundRect(RectF(left, top, left + w, top + h), s * 0.08f, s * 0.08f, strokePaint)
            val clipW = s * 0.26f
            val clipH = s * 0.12f
            c.drawRoundRect(
                RectF(cx - clipW / 2f, top - clipH * 0.55f, cx + clipW / 2f, top + clipH * 0.45f),
                s * 0.04f,
                s * 0.04f,
                fillPaint
            )
            val lineStart = left + w * 0.24f
            val lineEnd = left + w * 0.76f
            c.drawLine(lineStart, cy - s * 0.04f, lineEnd, cy - s * 0.04f, strokePaint)
            c.drawLine(lineStart, cy + s * 0.14f, lineEnd - w * 0.14f, cy + s * 0.14f, strokePaint)
        }

        private val clearPaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                style = Paint.Style.FILL
            }
        }

        private val clearStrokePaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        }

        private val numberTextPaint: Paint by lazy(LazyThreadSafetyMode.NONE) {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = this@VectorLikeDrawable.color
                style = Paint.Style.FILL
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
        }

        private fun drawTranslate(c: Canvas, cx: Float, cy: Float, s: Float) {
            val box = s * 0.50f
            val r = s * 0.085f
            val sw = (s * 0.072f).coerceAtLeast(1.8f)

            val frontLeft = cx - s * 0.40f
            val frontTop = cy - s * 0.40f
            val rectFront = RectF(frontLeft, frontTop, frontLeft + box, frontTop + box)

            val backLeft = cx - s * 0.09f
            val backTop = cy - s * 0.09f
            val rectBack = RectF(backLeft, backTop, backLeft + box, backTop + box)

            val saveCount = c.saveLayer(
                bounds.left.toFloat(),
                bounds.top.toFloat(),
                bounds.right.toFloat().takeIf { it > bounds.left } ?: (cx * 2f),
                bounds.bottom.toFloat().takeIf { it > bounds.top } ?: (cy * 2f),
                null
            )

            // 1. Back-right card outline with simplified '文' character
            val prevWidth = strokePaint.strokeWidth
            strokePaint.strokeWidth = sw
            c.drawRoundRect(rectBack, r, r, strokePaint)

            val bx = rectBack.centerX() + box * 0.06f
            val by = rectBack.centerY() + box * 0.04f
            // Top dot & horizontal bar of 文
            c.drawLine(bx, by - box * 0.27f, bx, by - box * 0.16f, strokePaint)
            c.drawLine(bx - box * 0.24f, by - box * 0.14f, bx + box * 0.25f, by - box * 0.14f, strokePaint)
            // Crossing legs of 文
            val legRight = Path().apply {
                moveTo(bx + box * 0.16f, by - box * 0.12f)
                quadTo(bx + box * 0.08f, by + box * 0.14f, bx - box * 0.20f, by + box * 0.28f)
            }
            c.drawPath(legRight, strokePaint)
            val legLeft = Path().apply {
                moveTo(bx - box * 0.12f, by - box * 0.02f)
                quadTo(bx + box * 0.04f, by + box * 0.14f, bx + box * 0.24f, by + box * 0.28f)
            }
            c.drawPath(legLeft, strokePaint)

            // 2. Crisp separator halo around front card, then filled front-left [G] card
            val halo = sw * 1.15f
            val haloRect = RectF(
                rectFront.left - halo,
                rectFront.top - halo,
                rectFront.right + halo,
                rectFront.bottom + halo
            )
            c.drawRoundRect(haloRect, r + halo * 0.5f, r + halo * 0.5f, clearPaint)
            c.drawRoundRect(rectFront, r, r, fillPaint)

            // 3. Cut out bold 'G' inside front card
            val gRadius = box * 0.25f
            val gx = rectFront.centerX()
            val gy = rectFront.centerY()
            clearStrokePaint.strokeWidth = (box * 0.165f).coerceAtLeast(2f)
            val gArcRect = RectF(gx - gRadius, gy - gRadius, gx + gRadius, gy + gRadius)
            c.drawArc(gArcRect, -42f, -298f, false, clearStrokePaint)
            c.drawLine(gx, gy, gx + gRadius, gy, clearStrokePaint)
            c.drawLine(gx + gRadius, gy, gx + gRadius, gy + gRadius * 0.55f, clearStrokePaint)

            strokePaint.strokeWidth = prevWidth
            c.restoreToCount(saveCount)
        }

        private fun drawAiSpark(c: Canvas, cx: Float, cy: Float, s: Float) {
            val r = s * 0.36f
            val inner = s * 0.10f
            val path = Path().apply {
                moveTo(cx, cy - r)
                quadTo(cx + inner * 0.4f, cy - inner * 0.4f, cx + r, cy)
                quadTo(cx + inner * 0.4f, cy + inner * 0.4f, cx, cy + r)
                quadTo(cx - inner * 0.4f, cy + inner * 0.4f, cx - r, cy)
                quadTo(cx - inner * 0.4f, cy - inner * 0.4f, cx, cy - r)
                close()
            }
            c.drawPath(path, fillPaint)
        }

        private fun drawBackArrow(c: Canvas, cx: Float, cy: Float, s: Float) {
            val half = s * 0.28f
            c.drawLine(cx - half, cy, cx + half, cy, strokePaint)
            c.drawLine(cx - half, cy, cx - half * 0.2f, cy - half * 0.72f, strokePaint)
            c.drawLine(cx - half, cy, cx - half * 0.2f, cy + half * 0.72f, strokePaint)
        }

        private fun drawSwap(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.28f
            val dy = s * 0.14f
            c.drawLine(cx - w, cy - dy, cx + w, cy - dy, strokePaint)
            c.drawLine(cx + w, cy - dy, cx + w * 0.4f, cy - dy - s * 0.11f, strokePaint)
            c.drawLine(cx - w, cy + dy, cx + w, cy + dy, strokePaint)
            c.drawLine(cx - w, cy + dy, cx - w * 0.4f, cy + dy + s * 0.11f, strokePaint)
        }

        private fun drawResize(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.36f
            val h = s * 0.26f
            c.drawRoundRect(RectF(cx - w, cy - h, cx + w, cy + h), s * 0.06f, s * 0.06f, strokePaint)
            c.drawLine(cx - w * 0.55f, cy - h * 0.45f, cx - w * 0.55f, cy + h * 0.05f, strokePaint)
            c.drawLine(cx - w * 0.55f, cy - h * 0.45f, cx - w * 0.1f, cy - h * 0.45f, strokePaint)
            c.drawLine(cx + w * 0.55f, cy + h * 0.45f, cx + w * 0.55f, cy - h * 0.05f, strokePaint)
            c.drawLine(cx + w * 0.55f, cy + h * 0.45f, cx + w * 0.1f, cy + h * 0.45f, strokePaint)
        }

        private fun drawNumberRow(c: Canvas, cx: Float, cy: Float, s: Float) {
            val half = s * 0.34f
            val r = s * 0.11f
            val prevWidth = strokePaint.strokeWidth
            strokePaint.strokeWidth = (s * 0.085f).coerceAtLeast(2f)
            c.drawRoundRect(RectF(cx - half, cy - half, cx + half, cy + half), r, r, strokePaint)
            strokePaint.strokeWidth = prevWidth

            numberTextPaint.color = fillPaint.color
            numberTextPaint.textSize = s * 0.305f
            val fm = numberTextPaint.fontMetrics
            val baseline = cy - (fm.ascent + fm.descent) / 2f
            c.drawText("123", cx, baseline, numberTextPaint)
        }

        private fun drawTextEdit(c: Canvas, cx: Float, cy: Float, s: Float) {
            val h = s * 0.26f
            c.drawLine(cx, cy - h, cx, cy + h, strokePaint)
            c.drawLine(cx - s * 0.10f, cy - h, cx + s * 0.10f, cy - h, strokePaint)
            c.drawLine(cx - s * 0.10f, cy + h, cx + s * 0.10f, cy + h, strokePaint)
            val pL = Path().apply {
                moveTo(cx - s * 0.34f, cy)
                lineTo(cx - s * 0.18f, cy - s * 0.11f)
                lineTo(cx - s * 0.18f, cy + s * 0.11f)
                close()
            }
            c.drawPath(pL, fillPaint)
            val pR = Path().apply {
                moveTo(cx + s * 0.34f, cy)
                lineTo(cx + s * 0.18f, cy - s * 0.11f)
                lineTo(cx + s * 0.18f, cy + s * 0.11f)
                close()
            }
            c.drawPath(pR, fillPaint)
        }

        private fun drawSettings(c: Canvas, cx: Float, cy: Float, s: Float) {
            c.drawCircle(cx, cy, s * 0.13f, strokePaint)
            c.drawCircle(cx, cy, s * 0.26f, strokePaint)
            for (i in 0 until 6) {
                val angle = Math.toRadians(i * 60.0)
                val x1 = cx + (s * 0.26f * kotlin.math.cos(angle)).toFloat()
                val y1 = cy + (s * 0.26f * kotlin.math.sin(angle)).toFloat()
                val x2 = cx + (s * 0.36f * kotlin.math.cos(angle)).toFloat()
                val y2 = cy + (s * 0.36f * kotlin.math.sin(angle)).toFloat()
                c.drawLine(x1, y1, x2, y2, strokePaint)
            }
        }

        private fun drawShift(c: Canvas, cx: Float, cy: Float, s: Float) {
            val path = Path().apply {
                moveTo(cx, cy - s * 0.30f)
                lineTo(cx + s * 0.28f, cy + s * 0.02f)
                lineTo(cx + s * 0.12f, cy + s * 0.02f)
                lineTo(cx + s * 0.12f, cy + s * 0.28f)
                lineTo(cx - s * 0.12f, cy + s * 0.28f)
                lineTo(cx - s * 0.12f, cy + s * 0.02f)
                lineTo(cx - s * 0.28f, cy + s * 0.02f)
                close()
            }
            c.drawPath(path, strokePaint)
        }

        private fun drawBackspace(c: Canvas, cx: Float, cy: Float, s: Float) {
            val left = cx - s * 0.32f
            val mid = cx - s * 0.13f
            val right = cx + s * 0.32f
            val top = cy - s * 0.22f
            val bottom = cy + s * 0.22f
            val path = Path().apply {
                moveTo(left, cy)
                lineTo(mid, top)
                lineTo(right, top)
                lineTo(right, bottom)
                lineTo(mid, bottom)
                close()
            }
            c.drawPath(path, strokePaint)
            val xOff = s * 0.09f
            val xCx = cx + s * 0.08f
            c.drawLine(xCx - xOff, cy - xOff, xCx + xOff, cy + xOff, strokePaint)
            c.drawLine(xCx + xOff, cy - xOff, xCx - xOff, cy + xOff, strokePaint)
        }

        private fun drawEnter(c: Canvas, cx: Float, cy: Float, s: Float) {
            val right = cx + s * 0.26f
            val left = cx - s * 0.24f
            val top = cy - s * 0.16f
            val bottom = cy + s * 0.12f
            val path = Path().apply {
                moveTo(right, top)
                lineTo(right, bottom)
                lineTo(left, bottom)
            }
            c.drawPath(path, strokePaint)
            c.drawLine(left, bottom, left + s * 0.14f, bottom - s * 0.12f, strokePaint)
            c.drawLine(left, bottom, left + s * 0.14f, bottom + s * 0.12f, strokePaint)
        }

        private fun drawPin(c: Canvas, cx: Float, cy: Float, s: Float) {
            val headW = s * 0.24f
            c.drawLine(cx - headW * 0.7f, cy - s * 0.26f, cx + headW * 0.7f, cy - s * 0.26f, strokePaint)
            c.drawLine(cx - headW * 0.5f, cy - s * 0.26f, cx - headW * 0.5f, cy + s * 0.02f, strokePaint)
            c.drawLine(cx + headW * 0.5f, cy - s * 0.26f, cx + headW * 0.5f, cy + s * 0.02f, strokePaint)
            c.drawLine(cx - headW, cy + s * 0.02f, cx + headW, cy + s * 0.02f, strokePaint)
            c.drawLine(cx, cy + s * 0.02f, cx, cy + s * 0.30f, strokePaint)
        }

        private fun drawEmoji(c: Canvas, cx: Float, cy: Float, s: Float) {
            val r = s * 0.35f
            c.drawCircle(cx, cy, r, strokePaint)
            c.drawCircle(cx - s * 0.12f, cy - s * 0.08f, s * 0.045f, fillPaint)
            c.drawCircle(cx + s * 0.12f, cy - s * 0.08f, s * 0.045f, fillPaint)
            val smile = RectF(cx - s * 0.17f, cy - s * 0.08f, cx + s * 0.17f, cy + s * 0.20f)
            c.drawArc(smile, 20f, 140f, false, strokePaint)
        }

        private fun drawExpand(c: Canvas, cx: Float, cy: Float, s: Float) {
            val h = s * 0.30f
            c.drawLine(cx, cy - h, cx, cy + h, strokePaint)
            c.drawLine(cx, cy - h, cx - s * 0.13f, cy - h + s * 0.13f, strokePaint)
            c.drawLine(cx, cy - h, cx + s * 0.13f, cy - h + s * 0.13f, strokePaint)
            c.drawLine(cx, cy + h, cx - s * 0.13f, cy + h - s * 0.13f, strokePaint)
            c.drawLine(cx, cy + h, cx + s * 0.13f, cy + h - s * 0.13f, strokePaint)
        }

        private fun drawTheme(c: Canvas, cx: Float, cy: Float, s: Float) {
            val r = s * 0.34f
            c.drawCircle(cx, cy, r, strokePaint)
            c.drawCircle(cx - s * 0.12f, cy - s * 0.10f, s * 0.055f, fillPaint)
            c.drawCircle(cx + s * 0.10f, cy - s * 0.12f, s * 0.055f, fillPaint)
            c.drawCircle(cx + s * 0.14f, cy + s * 0.08f, s * 0.055f, fillPaint)
            c.drawCircle(cx - s * 0.08f, cy + s * 0.14f, s * 0.075f, strokePaint)
        }

        private fun drawKeyboard(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.36f
            val h = s * 0.24f
            c.drawRoundRect(RectF(cx - w, cy - h, cx + w, cy + h), s * 0.06f, s * 0.06f, strokePaint)
            c.drawLine(cx - w * 0.55f, cy - h * 0.28f, cx - w * 0.25f, cy - h * 0.28f, strokePaint)
            c.drawLine(cx + w * 0.25f, cy - h * 0.28f, cx + w * 0.55f, cy - h * 0.28f, strokePaint)
            c.drawLine(cx - w * 0.45f, cy + h * 0.32f, cx + w * 0.45f, cy + h * 0.32f, strokePaint)
        }

        private fun drawNotebook(c: Canvas, cx: Float, cy: Float, s: Float) {
            // 3 nested left-rooted arches matching the official NotebookLM icon
            val prevCap = strokePaint.strokeCap
            val prevWidth = strokePaint.strokeWidth
            strokePaint.strokeCap = Paint.Cap.BUTT
            strokePaint.strokeWidth = (s * 0.095f).coerceAtLeast(2.1f)

            val leftX = cx - s * 0.34f
            val baseY = cy + s * 0.25f

            val outerR = s * 0.34f
            val midR = s * 0.24f
            val innerR = s * 0.14f

            val outerRect = RectF(leftX, baseY - outerR * 1.48f, leftX + outerR * 2f, baseY + outerR * 0.52f)
            val outer = Path().apply {
                moveTo(leftX, baseY)
                lineTo(leftX, outerRect.centerY())
                arcTo(outerRect, 180f, 180f, false)
                lineTo(outerRect.right, baseY)
            }
            c.drawPath(outer, strokePaint)

            val midRect = RectF(leftX, baseY - midR * 1.46f, leftX + midR * 2f, baseY + midR * 0.54f)
            val mid = Path().apply {
                moveTo(leftX, midRect.centerY())
                arcTo(midRect, 180f, 180f, false)
                lineTo(midRect.right, baseY)
            }
            c.drawPath(mid, strokePaint)

            val innerRect = RectF(leftX, baseY - innerR * 1.44f, leftX + innerR * 2f, baseY + innerR * 0.56f)
            val inner = Path().apply {
                moveTo(leftX, innerRect.centerY())
                arcTo(innerRect, 180f, 180f, false)
                lineTo(innerRect.right, baseY)
            }
            c.drawPath(inner, strokePaint)

            strokePaint.strokeCap = prevCap
            strokePaint.strokeWidth = prevWidth
        }

        private fun drawReset(c: Canvas, cx: Float, cy: Float, s: Float) {
            val r = s * 0.28f
            val rect = RectF(cx - r, cy - r, cx + r, cy + r)
            c.drawArc(rect, -55f, 275f, false, strokePaint)
            // Arrow head near top-left
            val ax = cx - r * 0.55f
            val ay = cy - r * 0.78f
            c.drawLine(ax, ay, ax + s * 0.13f, ay + s * 0.02f, strokePaint)
            c.drawLine(ax, ay, ax - s * 0.02f, ay + s * 0.13f, strokePaint)
        }

        private fun drawCheck(c: Canvas, cx: Float, cy: Float, s: Float) {
            val p = Path().apply {
                moveTo(cx - s * 0.26f, cy + s * 0.02f)
                lineTo(cx - s * 0.06f, cy + s * 0.22f)
                lineTo(cx + s * 0.28f, cy - s * 0.18f)
            }
            c.drawPath(p, strokePaint)
        }

        private fun drawFont(c: Canvas, cx: Float, cy: Float, s: Float) {
            val box = s * 0.31f
            c.drawRoundRect(RectF(cx - box, cy - box, cx + box, cy + box), s * 0.07f, s * 0.07f, strokePaint)
            val tw = s * 0.16f
            val topY = cy - s * 0.14f
            val botY = cy + s * 0.17f
            c.drawLine(cx - tw, topY, cx + tw, topY, strokePaint)
            c.drawLine(cx, topY, cx, botY, strokePaint)
            c.drawLine(cx - tw, topY, cx - tw, topY + s * 0.05f, strokePaint)
            c.drawLine(cx + tw, topY, cx + tw, topY + s * 0.05f, strokePaint)
            c.drawLine(cx - s * 0.07f, botY, cx + s * 0.07f, botY, strokePaint)
        }

        private fun drawSoundHaptic(c: Canvas, cx: Float, cy: Float, s: Float) {
            val body = Path().apply {
                moveTo(cx - s * 0.30f, cy - s * 0.11f)
                lineTo(cx - s * 0.14f, cy - s * 0.11f)
                lineTo(cx + s * 0.04f, cy - s * 0.26f)
                lineTo(cx + s * 0.04f, cy + s * 0.26f)
                lineTo(cx - s * 0.14f, cy + s * 0.11f)
                lineTo(cx - s * 0.30f, cy + s * 0.11f)
                close()
            }
            c.drawPath(body, strokePaint)
            val wave1 = RectF(cx + s * 0.04f, cy - s * 0.16f, cx + s * 0.22f, cy + s * 0.16f)
            c.drawArc(wave1, -55f, 110f, false, strokePaint)
            val wave2 = RectF(cx + s * 0.06f, cy - s * 0.27f, cx + s * 0.34f, cy + s * 0.27f)
            c.drawArc(wave2, -55f, 110f, false, strokePaint)
        }

        private fun drawFontSize(c: Canvas, cx: Float, cy: Float, s: Float) {
            // Capital A on the left
            val axLeft = cx - s * 0.33f
            val axPeak = cx - s * 0.14f
            val axRight = cx + s * 0.05f
            val topY = cy - s * 0.24f
            val botY = cy + s * 0.24f
            c.drawLine(axPeak, topY, axLeft, botY, strokePaint)
            c.drawLine(axPeak, topY, axRight, botY, strokePaint)
            c.drawLine(axLeft + s * 0.07f, cy + s * 0.08f, axRight - s * 0.07f, cy + s * 0.08f, strokePaint)

            // Smaller lowercase 'a' on the right
            val smallLeft = cx + s * 0.13f
            val smallRight = cx + s * 0.34f
            val smallTop = cy - s * 0.02f
            val smallBot = botY
            c.drawCircle((smallLeft + smallRight) / 2f, (smallTop + smallBot) / 2f + s * 0.03f, s * 0.105f, strokePaint)
            c.drawLine(smallRight, smallTop + s * 0.03f, smallRight, smallBot, strokePaint)
        }

        private fun drawLanguage(c: Canvas, cx: Float, cy: Float, s: Float) {
            val prevWidth = strokePaint.strokeWidth
            val mainSw = (s * 0.062f).coerceAtLeast(1.8f)
            val glyphSw = (s * 0.052f).coerceAtLeast(1.5f)
            val br = s * 0.195f

            // Top-right circular speech bubble (tail at bottom-right) with '文'
            val rx = cx + s * 0.165f
            val ry = cy - s * 0.135f
            val topBubble = Path().apply {
                arcTo(RectF(rx - br, ry - br, rx + br, ry + br), 58f, 326f, true)
                lineTo(rx + br * 0.98f, ry + br * 0.90f)
                close()
            }
            strokePaint.strokeWidth = mainSw
            c.drawPath(topBubble, strokePaint)

            strokePaint.strokeWidth = glyphSw
            c.drawLine(rx, ry - br * 0.46f, rx, ry - br * 0.27f, strokePaint)
            c.drawLine(rx - br * 0.44f, ry - br * 0.22f, rx + br * 0.44f, ry - br * 0.22f, strokePaint)
            val wenRight = Path().apply {
                moveTo(rx + br * 0.28f, ry - br * 0.19f)
                quadTo(rx + br * 0.08f, ry + br * 0.18f, rx - br * 0.36f, ry + br * 0.44f)
            }
            c.drawPath(wenRight, strokePaint)
            val wenLeft = Path().apply {
                moveTo(rx - br * 0.22f, ry - br * 0.04f)
                quadTo(rx + br * 0.05f, ry + br * 0.22f, rx + br * 0.38f, ry + br * 0.44f)
            }
            c.drawPath(wenLeft, strokePaint)

            // Bottom-left circular speech bubble (tail at bottom-left) with 'A'
            val lx = cx - s * 0.165f
            val ly = cy + s * 0.135f
            val botBubble = Path().apply {
                arcTo(RectF(lx - br, ly - br, lx + br, ly + br), 156f, 326f, true)
                lineTo(lx - br * 0.98f, ly + br * 0.90f)
                close()
            }
            strokePaint.strokeWidth = mainSw
            c.drawPath(botBubble, strokePaint)

            strokePaint.strokeWidth = glyphSw
            c.drawLine(lx, ly - br * 0.43f, lx - br * 0.34f, ly + br * 0.41f, strokePaint)
            c.drawLine(lx, ly - br * 0.43f, lx + br * 0.34f, ly + br * 0.41f, strokePaint)
            c.drawLine(lx - br * 0.22f, ly + br * 0.14f, lx + br * 0.22f, ly + br * 0.14f, strokePaint)

            // Two curved swap arrows connecting the two bubbles
            strokePaint.strokeWidth = mainSw
            val ar = s * 0.365f
            val arrowRect = RectF(cx - ar, cy - ar, cx + ar, cy + ar)

            // Top-left arrow curving down toward 'A' bubble
            c.drawArc(arrowRect, -114f, -48f, false, strokePaint)
            val tx1 = cx - ar * 0.951f
            val ty1 = cy - ar * 0.309f
            c.drawLine(tx1, ty1, tx1 - s * 0.065f, ty1 - s * 0.095f, strokePaint)
            c.drawLine(tx1, ty1, tx1 + s * 0.105f, ty1 - s * 0.055f, strokePaint)

            // Bottom-right arrow curving up toward '文' bubble
            c.drawArc(arrowRect, 66f, -48f, false, strokePaint)
            val tx2 = cx + ar * 0.951f
            val ty2 = cy + ar * 0.309f
            c.drawLine(tx2, ty2, tx2 + s * 0.065f, ty2 + s * 0.095f, strokePaint)
            c.drawLine(tx2, ty2, tx2 - s * 0.105f, ty2 + s * 0.055f, strokePaint)

            strokePaint.strokeWidth = prevWidth
        }

        private fun drawPlus(c: Canvas, cx: Float, cy: Float, s: Float) {
            val r = s * 0.28f
            c.drawLine(cx - r, cy, cx + r, cy, strokePaint)
            c.drawLine(cx, cy - r, cx, cy + r, strokePaint)
        }

        private fun drawImage(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.64f
            val h = s * 0.56f
            val l = cx - w / 2f
            val t = cy - h / 2f
            c.drawRoundRect(RectF(l, t, l + w, t + h), s * 0.08f, s * 0.08f, strokePaint)
            c.drawCircle(l + w * 0.30f, t + h * 0.32f, s * 0.055f, fillPaint)
            val mountain = Path().apply {
                moveTo(l + w * 0.14f, t + h * 0.82f)
                lineTo(l + w * 0.44f, t + h * 0.48f)
                lineTo(l + w * 0.64f, t + h * 0.68f)
                lineTo(l + w * 0.78f, t + h * 0.52f)
                lineTo(l + w * 0.88f, t + h * 0.82f)
            }
            c.drawPath(mountain, strokePaint)
        }

        private fun drawPaperclip(c: Canvas, cx: Float, cy: Float, s: Float) {
            c.save()
            c.rotate(-35f, cx, cy)
            val w = s * 0.34f
            val h = s * 0.64f
            val left = cx - w / 2f
            val top = cy - h / 2f
            val path = Path().apply {
                moveTo(left + w * 0.22f, top + h * 0.68f)
                lineTo(left + w * 0.22f, top + h * 0.22f)
                arcTo(RectF(left + w * 0.22f, top, left + w * 0.86f, top + h * 0.42f), 180f, 180f, false)
                lineTo(left + w * 0.86f, top + h * 0.76f)
                arcTo(RectF(left + w * 0.05f, top + h * 0.44f, left + w * 0.86f, top + h), 0f, 180f, false)
                lineTo(left + w * 0.05f, top + h * 0.32f)
            }
            c.drawPath(path, strokePaint)
            c.restore()
        }

        private fun drawInsertText(c: Canvas, cx: Float, cy: Float, s: Float) {
            // Arrow entering open-left box matching Screenshot_20261205_154944
            val boxW = s * 0.64f
            val boxH = s * 0.54f
            val l = cx - boxW / 2f
            val r = cx + boxW / 2f
            val t = cy - boxH / 2f
            val b = cy + boxH / 2f
            val p = Path().apply {
                moveTo(l, t + boxH * 0.24f)
                lineTo(l, t + s * 0.04f)
                lineTo(r, t + s * 0.04f)
                lineTo(r, b - s * 0.04f)
                lineTo(l, b - s * 0.04f)
                lineTo(l, b - boxH * 0.24f)
            }
            c.drawPath(p, strokePaint)
            val arrowStart = l - s * 0.04f
            val arrowTip = cx + s * 0.08f
            c.drawLine(arrowStart, cy, arrowTip, cy, strokePaint)
            c.drawLine(arrowTip, cy, arrowTip - s * 0.13f, cy - s * 0.13f, strokePaint)
            c.drawLine(arrowTip, cy, arrowTip - s * 0.13f, cy + s * 0.13f, strokePaint)
        }

        private fun drawCopy(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.40f
            val h = s * 0.48f
            val front = RectF(cx - w * 0.26f, cy - h * 0.64f, cx + w * 0.74f, cy + h * 0.36f)
            c.drawRoundRect(front, s * 0.06f, s * 0.06f, strokePaint)
            val backPath = Path().apply {
                moveTo(front.left - s * 0.14f, front.top + s * 0.14f)
                lineTo(front.left - s * 0.14f, front.bottom + s * 0.16f)
                lineTo(front.right - s * 0.14f, front.bottom + s * 0.16f)
            }
            c.drawPath(backPath, strokePaint)
        }

        private fun drawRegenerate(c: Canvas, cx: Float, cy: Float, s: Float) {
            val r = s * 0.28f
            val arcCx = cx - s * 0.02f
            val arcCy = cy + s * 0.02f
            val rect = RectF(arcCx - r, arcCy - r, arcCx + r, arcCy + r)
            // Clockwise arc from bottom-right (~38°) around bottom, left, and top to top-right (~-26°)
            c.drawArc(rect, 38f, 296f, false, strokePaint)
            val endRad = Math.toRadians(-26.0)
            val tipX = arcCx + (r * kotlin.math.cos(endRad)).toFloat()
            val tipY = arcCy + (r * kotlin.math.sin(endRad)).toFloat()
            val leg = s * 0.175f
            val arrow = Path().apply {
                moveTo(tipX, tipY - leg)
                lineTo(tipX, tipY)
                lineTo(tipX - leg, tipY)
            }
            c.drawPath(arrow, strokePaint)
        }

        private fun drawSendUp(c: Canvas, cx: Float, cy: Float, s: Float) {
            val h = s * 0.28f
            c.drawLine(cx, cy + h, cx, cy - h, strokePaint)
            c.drawLine(cx, cy - h, cx - s * 0.17f, cy - h + s * 0.17f, strokePaint)
            c.drawLine(cx, cy - h, cx + s * 0.17f, cy - h + s * 0.17f, strokePaint)
        }

        private fun drawChevronLeft(c: Canvas, cx: Float, cy: Float, s: Float) {
            val dx = s * 0.13f
            val dy = s * 0.24f
            c.drawLine(cx + dx, cy - dy, cx - dx, cy, strokePaint)
            c.drawLine(cx - dx, cy, cx + dx, cy + dy, strokePaint)
        }

        private fun drawTrash(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.44f
            val h = s * 0.46f
            val top = cy - h * 0.36f
            c.drawLine(cx - w * 0.65f, top, cx + w * 0.65f, top, strokePaint)
            c.drawLine(cx - w * 0.24f, top - s * 0.09f, cx + w * 0.24f, top - s * 0.09f, strokePaint)
            c.drawRoundRect(RectF(cx - w * 0.48f, top, cx + w * 0.48f, top + h), s * 0.06f, s * 0.06f, strokePaint)
            c.drawLine(cx - w * 0.16f, top + h * 0.28f, cx - w * 0.16f, top + h * 0.74f, strokePaint)
            c.drawLine(cx + w * 0.16f, top + h * 0.28f, cx + w * 0.16f, top + h * 0.74f, strokePaint)
        }

        private fun drawEditPencil(c: Canvas, cx: Float, cy: Float, s: Float) {
            val p = Path().apply {
                moveTo(cx - s * 0.24f, cy + s * 0.24f)
                lineTo(cx - s * 0.22f, cy + s * 0.06f)
                lineTo(cx + s * 0.12f, cy - s * 0.28f)
                lineTo(cx + s * 0.28f, cy - s * 0.12f)
                lineTo(cx - s * 0.06f, cy + s * 0.22f)
                close()
            }
            c.drawPath(p, strokePaint)
        }

        private fun drawChatMenu(c: Canvas, cx: Float, cy: Float, s: Float) {
            val left = cx - s * 0.28f
            val topRight = cx + s * 0.28f
            val botRight = cx + s * 0.06f
            val topY = cy - s * 0.13f
            val botY = cy + s * 0.13f
            val prevWidth = strokePaint.strokeWidth
            strokePaint.strokeWidth = (s * 0.12f).coerceAtLeast(2.6f)
            c.drawLine(left, topY, topRight, topY, strokePaint)
            strokePaint.strokeWidth = (s * 0.085f).coerceAtLeast(2f)
            c.drawLine(left, botY, botRight, botY, strokePaint)
            strokePaint.strokeWidth = prevWidth
        }

        private fun drawMove4Way(c: Canvas, cx: Float, cy: Float, s: Float) {
            val arm = s * 0.31f
            val head = s * 0.105f
            c.drawLine(cx, cy - arm, cx, cy + arm, strokePaint)
            c.drawLine(cx - arm, cy, cx + arm, cy, strokePaint)
            // Up arrow
            c.drawLine(cx, cy - arm, cx - head, cy - arm + head, strokePaint)
            c.drawLine(cx, cy - arm, cx + head, cy - arm + head, strokePaint)
            // Down arrow
            c.drawLine(cx, cy + arm, cx - head, cy + arm - head, strokePaint)
            c.drawLine(cx, cy + arm, cx + head, cy + arm - head, strokePaint)
            // Left arrow
            c.drawLine(cx - arm, cy, cx - arm + head, cy - head, strokePaint)
            c.drawLine(cx - arm, cy, cx - arm + head, cy + head, strokePaint)
            // Right arrow
            c.drawLine(cx + arm, cy, cx + arm - head, cy - head, strokePaint)
            c.drawLine(cx + arm, cy, cx + arm - head, cy + head, strokePaint)
        }

        private fun drawHapticPhone(c: Canvas, cx: Float, cy: Float, s: Float) {
            // Vertical smartphone rectangle in center with vibration chevrons on left & right
            val phoneW = s * 0.34f
            val phoneH = s * 0.60f
            val rect = RectF(cx - phoneW / 2f, cy - phoneH / 2f, cx + phoneW / 2f, cy + phoneH / 2f)
            c.drawRoundRect(rect, s * 0.06f, s * 0.06f, strokePaint)

            val prevWidth = strokePaint.strokeWidth
            strokePaint.strokeWidth = (s * 0.075f).coerceAtLeast(1.8f)
            // Subtle top/bottom vibration waves on left & right sides
            val lx = rect.left - s * 0.10f
            val rx = rect.right + s * 0.10f
            val h1 = s * 0.15f
            val h2 = s * 0.24f
            // Left outer & inner vertical wave strokes
            c.drawLine(lx, cy - h1, lx, cy + h1, strokePaint)
            c.drawLine(lx - s * 0.09f, cy - h2 * 0.72f, lx - s * 0.09f, cy + h2 * 0.72f, strokePaint)
            // Right outer & inner vertical wave strokes
            c.drawLine(rx, cy - h1, rx, cy + h1, strokePaint)
            c.drawLine(rx + s * 0.09f, cy - h2 * 0.72f, rx + s * 0.09f, cy + h2 * 0.72f, strokePaint)
            strokePaint.strokeWidth = prevWidth
        }

        private fun drawModeFloating(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.38f
            val h = s * 0.28f
            c.drawRoundRect(RectF(cx - w, cy - h, cx + w, cy + h), s * 0.07f, s * 0.07f, strokePaint)
            val innerW = s * 0.24f
            val innerTop = cy - s * 0.12f
            val innerBot = cy + s * 0.14f
            c.drawRoundRect(RectF(cx - innerW, innerTop, cx + innerW, innerBot), s * 0.05f, s * 0.05f, strokePaint)
            c.drawLine(cx - s * 0.10f, cy + s * 0.06f, cx + s * 0.10f, cy + s * 0.06f, strokePaint)
        }

        private fun drawModeSplit(c: Canvas, cx: Float, cy: Float, s: Float) {
            val outerW = s * 0.37f
            val innerGap = s * 0.07f
            val h = s * 0.24f
            val r = s * 0.05f
            c.drawRoundRect(RectF(cx - outerW, cy - h, cx - innerGap, cy + h), r, r, strokePaint)
            c.drawRoundRect(RectF(cx + innerGap, cy - h, cx + outerW, cy + h), r, r, strokePaint)
            c.drawLine(cx - outerW * 0.72f, cy + h * 0.35f, cx - innerGap - s * 0.06f, cy + h * 0.35f, strokePaint)
            c.drawLine(cx + innerGap + s * 0.06f, cy + h * 0.35f, cx + outerW * 0.72f, cy + h * 0.35f, strokePaint)
        }

        private fun drawModeOneHanded(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.36f
            val h = s * 0.26f
            c.drawRoundRect(RectF(cx - w, cy - h, cx + w, cy + h), s * 0.06f, s * 0.06f, strokePaint)
            val splitX = cx - s * 0.10f
            c.drawLine(splitX, cy - h, splitX, cy + h, strokePaint)
            c.drawLine(splitX + s * 0.08f, cy + h * 0.36f, cx + w * 0.72f, cy + h * 0.36f, strokePaint)
        }

        private fun drawTouchCopy(c: Canvas, cx: Float, cy: Float, s: Float) {
            // Dashed-like corner brackets frame + text lines + touch ring/dot in bottom-right
            val l = cx - s * 0.34f
            val t = cy - s * 0.32f
            val r = cx + s * 0.34f
            val b = cy + s * 0.28f
            val corner = s * 0.14f

            // Top-left corner
            c.drawLine(l, t + corner, l, t, strokePaint)
            c.drawLine(l, t, l + corner, t, strokePaint)
            // Top-right corner
            c.drawLine(r - corner, t, r, t, strokePaint)
            c.drawLine(r, t, r, t + corner, strokePaint)
            // Bottom-left corner
            c.drawLine(l, b - corner, l, b, strokePaint)
            c.drawLine(l, b, l + corner, b, strokePaint)

            // Two text lines inside frame
            c.drawLine(l + s * 0.13f, cy - s * 0.10f, r - s * 0.14f, cy - s * 0.10f, strokePaint)
            c.drawLine(l + s * 0.13f, cy + s * 0.06f, cx + s * 0.02f, cy + s * 0.06f, strokePaint)

            // Touch point circle + outer halo in bottom-right
            val tx = cx + s * 0.22f
            val ty = cy + s * 0.20f
            c.drawCircle(tx, ty, s * 0.13f, strokePaint)
            c.drawCircle(tx, ty, s * 0.055f, fillPaint)
        }

        private fun drawBrowser(c: Canvas, cx: Float, cy: Float, s: Float) {
            // Magnifying glass icon for Browser
            val r = s * 0.25f
            val lcx = cx - s * 0.08f
            val lcy = cy - s * 0.08f
            c.drawCircle(lcx, lcy, r, strokePaint)
            val cos45 = 0.7071f
            val startX = lcx + r * cos45
            val startY = lcy + r * cos45
            val endX = cx + s * 0.34f
            val endY = cy + s * 0.34f
            c.drawLine(startX, startY, endX, endY, strokePaint)
        }

        private fun drawHome(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.64f
            val h = s * 0.62f
            val left = cx - w / 2f
            val right = cx + w / 2f
            val top = cy - h / 2f
            val bottom = cy + h / 2f
            val eaveY = cy - s * 0.04f
            val path = Path().apply {
                moveTo(left, eaveY)
                lineTo(cx, top)
                lineTo(right, eaveY)
                moveTo(left + w * 0.14f, eaveY - s * 0.03f)
                lineTo(left + w * 0.14f, bottom)
                lineTo(cx - w * 0.14f, bottom)
                lineTo(cx - w * 0.14f, bottom - h * 0.34f)
                lineTo(cx + w * 0.14f, bottom - h * 0.34f)
                lineTo(cx + w * 0.14f, bottom)
                lineTo(right - w * 0.14f, bottom)
                lineTo(right - w * 0.14f, eaveY - s * 0.03f)
            }
            c.drawPath(path, strokePaint)
        }

        private fun drawMoreVert(c: Canvas, cx: Float, cy: Float, s: Float) {
            val r = (s * 0.072f).coerceAtLeast(2.2f)
            val dy = s * 0.24f
            c.drawCircle(cx, cy - dy, r, fillPaint)
            c.drawCircle(cx, cy, r, fillPaint)
            c.drawCircle(cx, cy + dy, r, fillPaint)
        }

        private fun drawNewTab(c: Canvas, cx: Float, cy: Float, s: Float) {
            val half = s * 0.33f
            val r = s * 0.10f
            c.drawRoundRect(RectF(cx - half, cy - half, cx + half, cy + half), r, r, strokePaint)
            val plusHalf = s * 0.16f
            c.drawLine(cx - plusHalf, cy, cx + plusHalf, cy, strokePaint)
            c.drawLine(cx, cy - plusHalf, cx, cy + plusHalf, strokePaint)
        }

        private fun drawZoomInMagnifier(c: Canvas, cx: Float, cy: Float, s: Float) {
            val r = s * 0.27f
            val lcx = cx - s * 0.07f
            val lcy = cy - s * 0.07f
            c.drawCircle(lcx, lcy, r, strokePaint)
            val plusR = s * 0.13f
            val prevW = strokePaint.strokeWidth
            strokePaint.strokeWidth = (s * 0.078f).coerceAtLeast(1.8f)
            c.drawLine(lcx - plusR, lcy, lcx + plusR, lcy, strokePaint)
            c.drawLine(lcx, lcy - plusR, lcx, lcy + plusR, strokePaint)
            strokePaint.strokeWidth = prevW
            val cos45 = 0.7071f
            val startX = lcx + r * cos45
            val startY = lcy + r * cos45
            c.drawLine(startX, startY, cx + s * 0.34f, cy + s * 0.34f, strokePaint)
        }

        private fun drawDesktopSite(c: Canvas, cx: Float, cy: Float, s: Float) {
            val w = s * 0.70f
            val h = s * 0.46f
            val left = cx - w / 2f
            val top = cy - s * 0.28f
            val rect = RectF(left, top, left + w, top + h)
            c.drawRoundRect(rect, s * 0.07f, s * 0.07f, strokePaint)
            val standTop = rect.bottom
            val baseY = cy + s * 0.30f
            c.drawLine(cx, standTop, cx, baseY, strokePaint)
            c.drawLine(cx - s * 0.20f, baseY, cx + s * 0.20f, baseY, strokePaint)
        }

        override fun setAlpha(alpha: Int) {
            strokePaint.alpha = alpha
            fillPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            strokePaint.colorFilter = colorFilter
            fillPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class TabCountDrawable(
        private val count: Int,
        private val color: Int,
        private val sizePx: Int
    ) : Drawable() {

        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = this@TabCountDrawable.color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = this@TabCountDrawable.color
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        override fun getIntrinsicWidth(): Int = sizePx
        override fun getIntrinsicHeight(): Int = sizePx

        override fun draw(canvas: Canvas) {
            val w = bounds.width().takeIf { it > 0 }?.toFloat() ?: sizePx.toFloat()
            val h = bounds.height().takeIf { it > 0 }?.toFloat() ?: sizePx.toFloat()
            val s = minOf(w, h)
            val cx = bounds.left + w / 2f
            val cy = bounds.top + h / 2f

            strokePaint.strokeWidth = (s * 0.088f).coerceAtLeast(2f)
            val half = s * 0.35f
            val radius = s * 0.12f
            canvas.drawRoundRect(RectF(cx - half, cy - half, cx + half, cy + half), radius, radius, strokePaint)

            val label = if (count > 99) "99+" else count.toString()
            textPaint.textSize = when {
                label.length >= 3 -> s * 0.27f
                label.length == 2 -> s * 0.35f
                else -> s * 0.42f
            }
            val fm = textPaint.fontMetrics
            val baseline = cy - (fm.ascent + fm.descent) / 2f
            canvas.drawText(label, cx, baseline, textPaint)
        }

        override fun setAlpha(alpha: Int) {
            strokePaint.alpha = alpha
            textPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            strokePaint.colorFilter = colorFilter
            textPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
