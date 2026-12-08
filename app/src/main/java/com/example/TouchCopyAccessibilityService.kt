package com.example

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * TalkBack-style silent Touch-to-Copy AccessibilityService.
 * Dynamically enables FLAG_REQUEST_TOUCH_EXPLORATION_MODE ONLY while pick mode is active,
 * draws a green focus rectangle around touched elements, and immediately restores normal touch
 * upon release to open the selectable text sheet (works even on FLAG_SECURE screens).
 */
class TouchCopyAccessibilityService : AccessibilityService() {

    private enum class HudAction {
        NONE,
        CANCEL,
        SCAN_ALL
    }

    companion object {
        @Volatile
        var instance: TouchCopyAccessibilityService? = null
            private set

        @Volatile
        var isPickModeActive: Boolean = false
            private set

        fun isServiceEnabled(context: Context): Boolean {
            if (instance != null) return true
            return try {
                val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                val expected = ComponentName(context, TouchCopyAccessibilityService::class.java)
                val enabledList = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                if (enabledList?.any {
                        val si = it.resolveInfo?.serviceInfo
                        si != null && si.packageName == expected.packageName && si.name == expected.className
                    } == true
                ) {
                    return true
                }
                val raw = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                raw.split(':').any { entry ->
                    val comp = ComponentName.unflattenFromString(entry.trim())
                    comp == expected
                }
            } catch (_: Throwable) {
                false
            }
        }

        fun openAccessibilitySettings(context: Context) {
            try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Throwable) {
            }
        }

        fun startPickMode(context: Context, appendToText: String = ""): Boolean {
            val svc = instance
            if (svc == null) {
                openPermissionGuide(context)
                return false
            }
            svc.beginPickSession(appendToText)
            return true
        }

        fun stopPickMode() {
            instance?.endPickSession(restoreOverlays = true)
        }

        fun refreshFloatingBubble(context: Context) {
            instance?.syncFloatingBubbleVisibility(context)
        }

        fun openPermissionGuide(context: Context) {
            Toast.makeText(
                context,
                "Vào Trợ năng → Ứng dụng đã tải xuống → bật 'LightKeyboard — Chạm để chép'",
                Toast.LENGTH_LONG
            ).show()
            openAccessibilitySettings(context)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null

    private var highlightView: TouchHighlightCanvasView? = null
    private var hudOverlayRoot: LinearLayout? = null
    private var hudStatusLabel: TextView? = null
    private var floatingBubbleView: FrameLayout? = null
    internal var activeResultOverlay: View? = null
        private set
    internal var activeResultRefs: TouchCopySweepSheet.SheetRefs? = null
        private set

    private var currentAppendPrefix: String = ""
    private var lastHoveredCapture: TouchCopyNodeExtractor.NodeCapture? = null
    private var pendingHudAction: HudAction = HudAction.NONE
    private var pickStartMs: Long = 0L
    internal var currentServiceFlags: Int = 0
        private set

    private val screenWidthPx: Int
        get() = resources.displayMetrics.widthPixels.coerceAtLeast(1)
    private val screenHeightPx: Int
        get() = resources.displayMetrics.heightPixels.coerceAtLeast(1)

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        setTouchExplorationActive(false)
        syncFloatingBubbleVisibility(this)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        endPickSession(restoreOverlays = false)
        removeResultOverlay()
        removeFloatingBubble()
        PinnedKeyboardOverlayHost.onHostDestroyed("a11y")
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        endPickSession(restoreOverlays = false)
        removeResultOverlay()
        removeFloatingBubble()
        PinnedKeyboardOverlayHost.onHostDestroyed("a11y")
        instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {
        if (isPickModeActive) {
            endPickSession(restoreOverlays = true)
        }
        removeResultOverlay()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            if (isPickModeActive) {
                endPickSession(restoreOverlays = true)
                return true
            }
            if (activeResultOverlay != null) {
                removeResultOverlay()
                KeyboardService.resumeAfterScreenTool(this)
                syncFloatingBubbleVisibility(this)
                return true
            }
        }
        return super.onKeyEvent(event)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !isPickModeActive) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_HOVER_ENTER,
            AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED -> {
                val src = event.source
                val pkg = event.packageName?.toString() ?: src?.packageName?.toString() ?: ""

                if (pkg == packageName && src != null && TouchCopyNodeExtractor.isOwnTouchCopyOverlay(src, packageName)) {
                    val desc = src.contentDescription?.toString() ?: ""
                    when (desc) {
                        TouchCopyNodeExtractor.HUD_ACTION_CANCEL_DESC -> {
                            pendingHudAction = HudAction.CANCEL
                            lastHoveredCapture = null
                            highlightView?.clearBox()
                            hudStatusLabel?.text = "Thả tay để huỷ chọn"
                        }
                        TouchCopyNodeExtractor.HUD_ACTION_SCAN_ALL_DESC -> {
                            pendingHudAction = HudAction.SCAN_ALL
                            lastHoveredCapture = null
                            highlightView?.clearBox()
                            hudStatusLabel?.text = "Thả tay để quét toàn màn hình"
                        }
                        else -> {
                            pendingHudAction = HudAction.NONE
                        }
                    }
                    return
                }

                pendingHudAction = HudAction.NONE
                val captured = TouchCopyNodeExtractor.extractFromHoveredNode(
                    source = src,
                    screenWidthPx = screenWidthPx,
                    screenHeightPx = screenHeightPx
                )
                if (captured != null && captured.text.isNotBlank()) {
                    lastHoveredCapture = captured
                    highlightView?.showTarget(captured.bounds, captured.text)
                    val compact = captured.text.replace('\n', ' ').take(42)
                    hudStatusLabel?.text = "Đã bắt: $compact"
                } else if (src != null) {
                    val fallbackRect = Rect().also { src.getBoundsInScreen(it) }
                    if (fallbackRect.width() < screenWidthPx * 0.85f && fallbackRect.height() < screenHeightPx * 0.85f) {
                        highlightView?.showEmptyOutline(fallbackRect)
                    } else {
                        highlightView?.clearBox()
                    }
                    lastHoveredCapture = null
                    hudStatusLabel?.text = "Vùng này không có chữ — trượt sang vùng có chữ"
                }
            }

            AccessibilityEvent.TYPE_TOUCH_EXPLORATION_GESTURE_END,
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_END -> {
                if (System.currentTimeMillis() - pickStartMs < 140L) return
                when (pendingHudAction) {
                    HudAction.CANCEL -> {
                        pendingHudAction = HudAction.NONE
                        endPickSession(restoreOverlays = true)
                    }
                    HudAction.SCAN_ALL -> {
                        pendingHudAction = HudAction.NONE
                        captureFullScreenAndFinish()
                    }
                    HudAction.NONE -> {
                        val capture = lastHoveredCapture
                        if (capture != null && capture.text.isNotBlank()) {
                            completePickWithText(capture.text)
                        }
                    }
                }
            }
        }
    }

    private fun beginPickSession(appendToText: String) {
        removeResultOverlay()
        currentAppendPrefix = appendToText
        lastHoveredCapture = null
        pendingHudAction = HudAction.NONE
        isPickModeActive = true
        pickStartMs = System.currentTimeMillis()

        removeFloatingBubble()
        KeyboardService.pauseForScreenTool()
        KeyboardService.activeInstance?.let { ime ->
            if (ime.isImeViewCurrentlyShown) {
                ime.requestHideSelf(0)
            }
        }
        PinnedKeyboardOverlayService.setTemporarilyHiddenForPick(this, true)

        showPickOverlays()
        setTouchExplorationActive(true)
    }

    private fun endPickSession(restoreOverlays: Boolean) {
        isPickModeActive = false
        pendingHudAction = HudAction.NONE
        lastHoveredCapture = null
        setTouchExplorationActive(false)
        removePickOverlays()
        if (restoreOverlays && activeResultOverlay == null) {
            KeyboardService.resumeAfterScreenTool(this)
            syncFloatingBubbleVisibility(this)
        }
    }

    private fun completePickWithText(selectedText: String) {
        val merged = mergeWithPrefix(currentAppendPrefix, selectedText)
        currentAppendPrefix = ""
        endPickSession(restoreOverlays = false)
        showResultOverlay(merged)
    }

    private fun captureFullScreenAndFinish() {
        val allText = TouchCopyNodeExtractor.extractAllScreenText(
            windows = try { windows } catch (_: Throwable) { null },
            rootFallback = try { rootInActiveWindow } catch (_: Throwable) { null },
            selfPackageName = packageName
        )
        if (allText.isBlank()) {
            Toast.makeText(this, "Không tìm thấy chữ đọc được trên màn hình", Toast.LENGTH_SHORT).show()
            endPickSession(restoreOverlays = true)
            return
        }
        val merged = mergeWithPrefix(currentAppendPrefix, allText)
        currentAppendPrefix = ""
        endPickSession(restoreOverlays = false)
        showResultOverlay(merged)
    }

    private fun mergeWithPrefix(prefix: String, addition: String): String {
        val cleanAdd = addition.trim()
        val cleanPrefix = prefix.trim()
        return when {
            cleanPrefix.isEmpty() -> cleanAdd
            cleanAdd.isEmpty() -> cleanPrefix
            else -> "$cleanPrefix\n\n$cleanAdd"
        }
    }

    internal fun showResultOverlay(capturedText: String) {
        removeResultOverlay()
        val wm = windowManager
            ?: (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.also { windowManager = it }
            ?: return
        val themedContext = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault)
        val refs = TouchCopySweepSheet.build(
            context = themedContext,
            capturedText = capturedText,
            host = object : TouchCopySweepSheet.Host {
                override fun onDismiss() {
                    removeResultOverlay()
                    KeyboardService.resumeAfterScreenTool(this@TouchCopyAccessibilityService)
                    syncFloatingBubbleVisibility(this@TouchCopyAccessibilityService)
                }

                override fun onAddMore(currentText: String) {
                    removeResultOverlay()
                    mainHandler.postDelayed({ beginPickSession(currentText) }, 60L)
                }

                override fun onCopied(copiedText: String) {
                    removeResultOverlay()
                    KeyboardService.resumeAfterScreenTool(this@TouchCopyAccessibilityService)
                    syncFloatingBubbleVisibility(this@TouchCopyAccessibilityService)
                }
            }
        )
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        activeResultRefs = refs
        activeResultOverlay = refs.rootView
        runCatching { wm.addView(refs.rootView, lp) }
    }

    internal fun removeResultOverlay() {
        val wm = windowManager
        activeResultOverlay?.let { v ->
            if (wm != null) runCatching { wm.removeView(v) }
        }
        activeResultOverlay = null
        activeResultRefs = null
    }

    internal fun cancelAndClearUi() {
        removeResultOverlay()
        endPickSession(restoreOverlays = true)
    }

    private fun setTouchExplorationActive(active: Boolean) {
        try {
            val info = serviceInfo ?: AccessibilityServiceInfo()
            info.eventTypes = AccessibilityEvent.TYPES_ALL_MASK
            info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            info.notificationTimeout = 30
            var flags = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            if (active) {
                flags = flags or
                    AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                    AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            }
            info.flags = flags
            currentServiceFlags = flags
            serviceInfo = info
        } catch (_: Throwable) {
        }
    }

    private fun showPickOverlays() {
        val wm = windowManager ?: return
        removePickOverlays()

        val highlight = TouchHighlightCanvasView(this)
        highlightView = highlight
        val highlightLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        runCatching { wm.addView(highlight, highlightLp) }

        val hud = buildHudPill()
        hudOverlayRoot = hud
        val maxHudWidth = (screenWidthPx - dp(20)).coerceAtLeast(dp(260))
        val hudLp = WindowManager.LayoutParams(
            maxHudWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(42)
        }
        runCatching { wm.addView(hud, hudLp) }
    }

    private fun removePickOverlays() {
        val wm = windowManager ?: return
        highlightView?.let { v ->
            runCatching { wm.removeView(v) }
        }
        highlightView = null
        hudOverlayRoot?.let { v ->
            runCatching { wm.removeView(v) }
        }
        hudOverlayRoot = null
        hudStatusLabel = null
    }

    private fun buildHudPill(): LinearLayout {
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = TouchCopyNodeExtractor.OVERLAY_HUD_MARKER
            background = GboardStyle.rounded(
                Color.parseColor("#EA0F172A"),
                dp(24),
                Color.parseColor("#FF22C55E"),
                dp(1)
            )
            elevation = dp(10).toFloat()
            setPadding(dp(12), dp(8), dp(8), dp(8))
        }

        pill.addView(ImageView(this).apply {
            setImageDrawable(GboardIcons.drawable(GboardIcons.Type.TOUCH_COPY, Color.parseColor("#4ADE80"), dp(20)))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = TouchCopyNodeExtractor.OVERLAY_HUD_MARKER
        }, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(8) })

        val status = TextView(this).apply {
            text = "Chạm vào chữ để chọn"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            contentDescription = TouchCopyNodeExtractor.OVERLAY_HUD_MARKER
        }
        hudStatusLabel = status
        pill.addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })

        val btnScanAll = Button(this).apply {
            text = "Quét hết"
            isAllCaps = false
            setTextColor(Color.parseColor("#052E16"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            background = GboardStyle.stateRounded(Color.parseColor("#4ADE80"), Color.parseColor("#22C55E"), dp(14))
            maxLines = 1
            isSingleLine = true
            includeFontPadding = false
            minHeight = dp(32)
            minimumHeight = dp(32)
            minWidth = 0
            minimumWidth = 0
            setPadding(dp(10), 0, dp(10), 0)
            contentDescription = TouchCopyNodeExtractor.HUD_ACTION_SCAN_ALL_DESC
            setOnHoverListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_HOVER_ENTER) {
                    pendingHudAction = HudAction.SCAN_ALL
                    lastHoveredCapture = null
                    highlightView?.clearBox()
                    hudStatusLabel?.text = "Thả tay để quét toàn màn hình"
                }
                false
            }
            setOnClickListener { captureFullScreenAndFinish() }
        }
        pill.addView(btnScanAll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply {
            marginEnd = dp(6)
        })

        val btnCancel = Button(this).apply {
            text = "Huỷ"
            isAllCaps = false
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            background = GboardStyle.stateRounded(Color.parseColor("#334155"), Color.parseColor("#475569"), dp(14))
            maxLines = 1
            isSingleLine = true
            includeFontPadding = false
            minHeight = dp(32)
            minimumHeight = dp(32)
            minWidth = dp(46)
            minimumWidth = dp(46)
            setPadding(dp(12), 0, dp(12), 0)
            contentDescription = TouchCopyNodeExtractor.HUD_ACTION_CANCEL_DESC
            setOnHoverListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_HOVER_ENTER) {
                    pendingHudAction = HudAction.CANCEL
                    lastHoveredCapture = null
                    highlightView?.clearBox()
                    hudStatusLabel?.text = "Thả tay để huỷ chọn"
                }
                false
            }
            setOnClickListener { endPickSession(restoreOverlays = true) }
        }
        pill.addView(btnCancel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)))

        return pill
    }

    private fun syncFloatingBubbleVisibility(context: Context) {
        val shouldShow = KeyboardPrefs.isTouchCopyFloatingButtonEnabled(context) &&
            !isPickModeActive &&
            activeResultOverlay == null
        if (shouldShow) {
            showFloatingBubble()
        } else {
            removeFloatingBubble()
        }
    }

    private fun showFloatingBubble() {
        val wm = windowManager ?: return
        if (floatingBubbleView != null) return

        val sizePx = dp(48)
        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenWidthPx - sizePx - dp(12)).coerceAtLeast(0)
            y = (screenHeightPx * 0.42f).toInt()
        }

        val bubble = FrameLayout(this).apply {
            background = GboardStyle.circleState(
                Color.parseColor("#DD0F172A"),
                Color.parseColor("#EE1E293B"),
                Color.parseColor("#FF22C55E"),
                dp(2)
            )
            elevation = dp(8).toFloat()
            contentDescription = "Nút nổi Chạm để chép"
            addView(ImageView(this@TouchCopyAccessibilityService).apply {
                setImageDrawable(GboardIcons.drawable(GboardIcons.Type.TOUCH_COPY, Color.parseColor("#4ADE80"), dp(22)))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = "Chạm để chép"
            }, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragged = false

        bubble.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = lp.x
                    startY = lp.y
                    dragged = false
                    v.isPressed = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragged && (abs(dx) > slop || abs(dy) > slop)) {
                        dragged = true
                        v.isPressed = false
                    }
                    if (dragged) {
                        lp.x = (startX + dx.toInt()).coerceIn(0, (screenWidthPx - sizePx).coerceAtLeast(0))
                        lp.y = (startY + dy.toInt()).coerceIn(dp(24), (screenHeightPx - sizePx - dp(24)).coerceAtLeast(dp(24)))
                        runCatching { wm.updateViewLayout(bubble, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    if (!dragged) {
                        beginPickSession("")
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    true
                }
                else -> false
            }
        }

        floatingBubbleView = bubble
        runCatching { wm.addView(bubble, lp) }
    }

    private fun removeFloatingBubble() {
        val wm = windowManager ?: return
        floatingBubbleView?.let { v ->
            runCatching { wm.removeView(v) }
        }
        floatingBubbleView = null
    }

    private fun dp(v: Int): Int = GboardStyle.dp(this, v)

    /**
     * Renders TalkBack-style bright green bounding box over the inspected UI element.
     */
    private class TouchHighlightCanvasView(context: Context) : View(context) {
        private val targetBounds = RectF()
        private var hasTarget = false
        private var isTextTarget = false
        private val locOnScreen = IntArray(2)

        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = GboardStyle.dp(context, 3).toFloat()
            color = Color.parseColor("#22C55E")
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#2422C55E")
        }
        private val emptyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = GboardStyle.dp(context, 2).toFloat()
            color = Color.parseColor("#9994A3B8")
        }
        private val cornerRadius = GboardStyle.dp(context, 8).toFloat()

        fun showTarget(screenRect: Rect, @Suppress("UNUSED_PARAMETER") previewText: String) {
            updateLocalRect(screenRect)
            hasTarget = !targetBounds.isEmpty
            isTextTarget = true
            invalidate()
        }

        fun showEmptyOutline(screenRect: Rect) {
            updateLocalRect(screenRect)
            hasTarget = !targetBounds.isEmpty
            isTextTarget = false
            invalidate()
        }

        fun clearBox() {
            if (hasTarget) {
                hasTarget = false
                invalidate()
            }
        }

        private fun updateLocalRect(screenRect: Rect) {
            getLocationOnScreen(locOnScreen)
            val ox = locOnScreen[0].toFloat()
            val oy = locOnScreen[1].toFloat()
            val pad = GboardStyle.dp(context, 2).toFloat()
            targetBounds.set(
                screenRect.left - ox - pad,
                screenRect.top - oy - pad,
                screenRect.right - ox + pad,
                screenRect.bottom - oy + pad
            )
        }

        override fun onDraw(canvas: Canvas) {
            if (!hasTarget) return
            if (isTextTarget) {
                canvas.drawRoundRect(targetBounds, cornerRadius, cornerRadius, fillPaint)
                canvas.drawRoundRect(targetBounds, cornerRadius, cornerRadius, strokePaint)
            } else {
                canvas.drawRoundRect(targetBounds, cornerRadius, cornerRadius, emptyStrokePaint)
            }
        }
    }
}
