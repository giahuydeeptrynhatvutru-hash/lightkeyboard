package com.example

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView

object LightKeyboardUi {

    // Cohesive twilight-aurora & frosted glass palette
    val cardSurface = Color.parseColor("#CC161B30")
    val cardBorder = Color.parseColor("#30FFFFFF")
    val innerSurface = Color.parseColor("#B30F1324")
    val innerBorder = Color.parseColor("#24FFFFFF")
    val tileSurface = Color.parseColor("#38FFFFFF")
    val tilePressed = Color.parseColor("#52FFFFFF")

    val starGoldLight = Color.parseColor("#FDE047")
    val starGoldMain = Color.parseColor("#FACC15")
    val starGoldAmber = Color.parseColor("#F59E0B")
    val titleCoralRed = Color.parseColor("#FF5757")

    val textPrimary = Color.parseColor("#F8FAFC")
    val textSecondary = Color.parseColor("#CBD5E1")
    val textMuted = Color.parseColor("#94A3B8")

    val tabActiveBg = Color.parseColor("#FFFFFF")
    val tabActiveFg = Color.parseColor("#0F172A")

    val greenAction = Color.parseColor("#22C55E")
    val greenActionPressed = Color.parseColor("#16A34A")
    val blueActive = Color.parseColor("#3B82F6")
    val blueActivePressed = Color.parseColor("#2563EB")

    // NotebookLM dark surface tones matching reference screenshot
    val nbSurface = Color.parseColor("#1B1C1E")
    val nbCard = Color.parseColor("#24262A")
    val nbPill = Color.parseColor("#2B2D31")
    val nbPillPressed = Color.parseColor("#3B3E45")
    val nbBorder = Color.parseColor("#3A3D45")

    private var cachedDisplayFont: Typeface? = null
    private var cachedBodyFont: Typeface? = null

    fun displayTypeface(context: Context): Typeface {
        cachedDisplayFont?.let { return it }
        val tf = Typeface.create("sans-serif-medium", Typeface.BOLD)
        cachedDisplayFont = tf
        return tf
    }

    fun bodyTypeface(context: Context): Typeface {
        cachedBodyFont?.let { return it }
        val tf = Typeface.SANS_SERIF
        cachedBodyFont = tf
        return tf
    }

    fun createGlassCard(context: Context, title: String? = null): LinearLayout {
        val dp = { v: Int -> GboardStyle.dp(context, v) }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GboardStyle.rounded(cardSurface, dp(20), cardBorder, dp(1))
            setPadding(dp(16), dp(14), dp(16), dp(16))
            if (!title.isNullOrBlank()) {
                addView(TextView(context).apply {
                    text = title
                    setTextColor(textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    typeface = Typeface.create(bodyTypeface(context), Typeface.BOLD)
                    letterSpacing = 0.06f
                })
            }
        }
    }

    fun createHairlineDivider(context: Context): View {
        return View(context).apply {
            setBackgroundColor(Color.parseColor("#1FFFFFFF"))
        }
    }

    fun createAtmosphericDrawable(): Drawable = object : Drawable() {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glowTopLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glowBottomRightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var lastW = -1
        private var lastH = -1

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width()
            val h = b.height()
            if (w <= 0 || h <= 0) return

            if (w != lastW || h != lastH) {
                lastW = w
                lastH = h
                bgPaint.shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(
                        Color.parseColor("#161A3E"),
                        Color.parseColor("#141933"),
                        Color.parseColor("#1D1A36"),
                        Color.parseColor("#2A2229")
                    ),
                    floatArrayOf(0f, 0.38f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                glowTopLeftPaint.shader = RadialGradient(
                    w * 0.12f,
                    h * 0.06f,
                    w * 0.72f,
                    Color.parseColor("#554F46E5"),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                glowBottomRightPaint.shader = RadialGradient(
                    w * 0.88f,
                    h * 0.92f,
                    w * 0.75f,
                    Color.parseColor("#3CF59E0B"),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }

            canvas.drawRect(b, bgPaint)
            canvas.drawRect(b, glowTopLeftPaint)
            canvas.drawRect(b, glowBottomRightPaint)
        }

        override fun setAlpha(alpha: Int) {
            bgPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            bgPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }
}

class StarFourPointView(context: Context) : View(context) {

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55FFFFFF")
    }
    private val path = Path()
    private val innerPath = Path()
    private var accumulatedRotation = 0f

    fun rotateQuarterTurn(clockwise: Boolean = true) {
        accumulatedRotation += if (clockwise) 90f else -90f
        animate()
            .rotation(accumulatedRotation)
            .setDuration(380L)
            .setInterpolator(OvershootInterpolator(1.05f))
            .start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w / 2f
        val cy = h / 2f
        val r = (minOf(w, h) / 2f) * 0.92f
        val inner = r * 0.22f

        glowPaint.shader = RadialGradient(
            cx, cy, r * 1.05f,
            Color.parseColor("#44FACC15"),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, glowPaint)

        starPaint.shader = LinearGradient(
            cx - r * 0.4f, cy - r,
            cx + r * 0.4f, cy + r,
            LightKeyboardUi.starGoldLight,
            LightKeyboardUi.starGoldAmber,
            Shader.TileMode.CLAMP
        )

        buildFourPointPath(path, cx, cy, r, inner)
        canvas.drawPath(path, starPaint)

        buildFourPointPath(innerPath, cx, cy, r * 0.42f, inner * 0.42f)
        canvas.drawPath(innerPath, innerHighlightPaint)
    }

    private fun buildFourPointPath(target: Path, cx: Float, cy: Float, outerR: Float, innerR: Float) {
        target.reset()
        target.moveTo(cx, cy - outerR)
        target.quadTo(cx + innerR * 0.45f, cy - innerR * 0.45f, cx + outerR, cy)
        target.quadTo(cx + innerR * 0.45f, cy + innerR * 0.45f, cx, cy + outerR)
        target.quadTo(cx - innerR * 0.45f, cy + innerR * 0.45f, cx - outerR, cy)
        target.quadTo(cx - innerR * 0.45f, cy - innerR * 0.45f, cx, cy - outerR)
        target.close()
    }
}

class LightToggleView(context: Context) : View(context) {

    var activeTrackColor: Int = Color.parseColor("#93C5FD")
    var activeBorderColor: Int = Color.parseColor("#93C5FD")
    var activeThumbColor: Int = Color.parseColor("#0B1D3A")
    var inactiveTrackColor: Int = Color.parseColor("#2B3147")
    var inactiveBorderColor: Int = Color.parseColor("#64748B")
    var inactiveThumbColor: Int = Color.parseColor("#CBD5E1")

    var isChecked: Boolean = false
        private set

    var onCheckedChanged: ((Boolean) -> Unit)? = null

    private var thumbProgress = 0f
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = android.graphics.RectF()
    private var anim: android.animation.ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
        setOnClickListener {
            setChecked(!isChecked, animate = true, notify = true)
        }
    }

    fun setChecked(checked: Boolean, animate: Boolean = false, notify: Boolean = false) {
        if (isChecked == checked && (!animate && thumbProgress == if (checked) 1f else 0f)) {
            return
        }
        isChecked = checked
        val target = if (checked) 1f else 0f
        anim?.cancel()
        if (animate) {
            anim = android.animation.ValueAnimator.ofFloat(thumbProgress, target).apply {
                duration = 160L
                addUpdateListener {
                    thumbProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            thumbProgress = target
            invalidate()
        }
        if (notify) {
            onCheckedChanged?.invoke(checked)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = GboardStyle.dp(context, 52)
        val h = GboardStyle.dp(context, 32)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val strokeW = GboardStyle.dp(context, 2).toFloat()
        val pad = strokeW / 2f
        trackRect.set(pad, pad, w - pad, h - pad)
        val radius = h / 2f

        trackPaint.color = blendArgb(inactiveTrackColor, activeTrackColor, thumbProgress)
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

        strokePaint.strokeWidth = strokeW
        strokePaint.color = blendArgb(inactiveBorderColor, activeBorderColor, thumbProgress)
        canvas.drawRoundRect(trackRect, radius, radius, strokePaint)

        val offThumbR = h * 0.27f
        val onThumbR = h * 0.37f
        val thumbR = offThumbR + (onThumbR - offThumbR) * thumbProgress
        val minCx = h * 0.5f
        val maxCx = w - h * 0.5f
        val cx = minCx + (maxCx - minCx) * thumbProgress
        val cy = h / 2f

        thumbPaint.color = blendArgb(inactiveThumbColor, activeThumbColor, thumbProgress)
        canvas.drawCircle(cx, cy, thumbR, thumbPaint)
    }

    private fun blendArgb(c1: Int, c2: Int, t: Float): Int {
        val inv = 1f - t
        return Color.argb(
            (Color.alpha(c1) * inv + Color.alpha(c2) * t).toInt().coerceIn(0, 255),
            (Color.red(c1) * inv + Color.red(c2) * t).toInt().coerceIn(0, 255),
            (Color.green(c1) * inv + Color.green(c2) * t).toInt().coerceIn(0, 255),
            (Color.blue(c1) * inv + Color.blue(c2) * t).toInt().coerceIn(0, 255)
        )
    }
}

