package com.example

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class MainActivity : Activity() {

    companion object {
        const val EXTRA_DESTINATION = "extra_destination"
        private const val REQ_PICK_BG_IMAGE = 1001
        private const val REQ_PICK_NOTEBOOK_DOC = 1002
        private const val REQ_PICK_CUSTOM_SOUND = 1003
    }

    private data class TabEntry(
        val title: String,
        val contentView: View
    )

    private lateinit var starCornerView: StarFourPointView
    private lateinit var tabScrollView: HorizontalScrollView
    private lateinit var btnPrevTab: Button
    private lateinit var btnNextTab: Button
    private lateinit var pageHostFrame: FrameLayout
    private lateinit var btnTryKeyboardFab: Button
    private lateinit var crashCard: LinearLayout
    private lateinit var crashTextView: TextView

    private lateinit var keyboardTab: MainKeyboardTab
    private lateinit var themeTab: MainThemeTab
    private lateinit var geminiTab: MainGeminiTab
    private lateinit var notebookTab: MainNotebookSection

    private val tabButtons = mutableListOf<Button>()
    private val tabs = mutableListOf<TabEntry>()
    private var currentTabIndex = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        KeyboardPrefs.installCrashLogger(this)
        KeyboardFeedbackManager.warmUp(this)

        val displayFont = LightKeyboardUi.displayTypeface(this)
        val bodyFont = LightKeyboardUi.bodyTypeface(this)

        val outerFrame = FrameLayout(this).apply {
            background = LightKeyboardUi.createAtmosphericDrawable()
        }

        starCornerView = StarFourPointView(this).apply {
            contentDescription = "LightKeyboard Star"
            isClickable = true
            setOnClickListener { rotateQuarterTurn(clockwise = true) }
        }
        val starSize = dp(132)
        outerFrame.addView(starCornerView, FrameLayout.LayoutParams(starSize, starSize).apply {
            gravity = Gravity.TOP or Gravity.START
            leftMargin = -dp(26)
            topMargin = -dp(18)
        })

        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(22), dp(16), dp(10))
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            mainCol.setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left + dp(16), bars.top + dp(18), bars.right + dp(16), bars.bottom + dp(8))
                insets
            }
        } else {
            @Suppress("DEPRECATION")
            outerFrame.fitsSystemWindows = true
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(dp(64), dp(8), dp(6), dp(54))
        }
        val brandTitle = TextView(this).apply {
            val sb = SpannableStringBuilder("LIGHTKEYBOARD")
            sb.setSpan(
                ForegroundColorSpan(LightKeyboardUi.starGoldMain),
                0,
                5,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(LightKeyboardUi.titleCoralRed),
                5,
                13,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            text = sb
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f)
            typeface = Typeface.create(displayFont, Typeface.BOLD)
            letterSpacing = 0.03f
            setShadowLayer(8f, 0f, 3f, Color.parseColor("#88000000"))
        }
        titleRow.addView(brandTitle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        mainCol.addView(titleRow)

        crashCard = LightKeyboardUi.createGlassCard(this, "NHẬT KÝ LỖI GẦN NHẤT").apply {
            background = GboardStyle.rounded(GboardStyle.errorBg, dp(16), GboardStyle.errorText, dp(1))
            visibility = View.GONE
        }
        crashTextView = TextView(this).apply {
            setTextColor(GboardStyle.errorText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(0, dp(6), 0, dp(8))
            setTextIsSelectable(true)
        }
        crashCard.addView(crashTextView)
        crashCard.addView(Button(this).apply {
            text = "Xoá thông báo lỗi"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            background = GboardStyle.stateRounded(LightKeyboardUi.tileSurface, LightKeyboardUi.tilePressed, dp(16))
            minHeight = dp(40)
            setOnClickListener {
                KeyboardPrefs.clearLastCrash(this@MainActivity)
                crashCard.visibility = View.GONE
            }
        })
        mainCol.addView(crashCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        keyboardTab = MainKeyboardTab(
            activity = this,
            onSharedPrefsChanged = {
                if (::themeTab.isInitialized) themeTab.refresh()
            },
            onPickCustomSound = { launchAudioPicker() },
            onOpenTestKeyboard = { showKeyboardTestDialog() }
        )
        themeTab = MainThemeTab(
            activity = this,
            onPickBgPhoto = { launchPhotoPicker() },
            onPickCustomSound = { launchAudioPicker() },
            onSharedPrefsChanged = {
                if (::keyboardTab.isInitialized) keyboardTab.refresh()
            }
        )
        geminiTab = MainGeminiTab(this)
        notebookTab = MainNotebookSection(this) { launchDocumentPicker() }

        tabs.clear()
        tabs.add(TabEntry("Cài đặt bàn phím", wrapInScroll(keyboardTab.buildView())))
        tabs.add(TabEntry("Chủ đề & Hình nền", wrapInScroll(themeTab.buildView())))
        tabs.add(TabEntry("Gemini AI", wrapInScroll(geminiTab.buildView())))
        tabs.add(TabEntry("NotebookLM", wrapInScroll(notebookTab.buildCard())))

        // Scrollable tab slider bar with < and > arrow pills
        mainCol.addView(buildUnifiedTabBar(bodyFont), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(46)
        ).apply { bottomMargin = dp(12) })

        // Content area + floating "Thử ngay" pill FAB
        val contentHost = FrameLayout(this)
        pageHostFrame = buildSwipeablePageHost()
        for ((idx, entry) in tabs.withIndex()) {
            entry.contentView.visibility = if (idx == 0) View.VISIBLE else View.GONE
            pageHostFrame.addView(entry.contentView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        contentHost.addView(pageHostFrame, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        btnTryKeyboardFab = Button(this).apply {
            text = "⌨  Thử ngay"
            isAllCaps = false
            setTextColor(Color.parseColor("#0B1D3A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(
                Color.parseColor("#93C5FD"),
                Color.parseColor("#60A5FA"),
                dp(22)
            )
            elevation = dp(6).toFloat()
            minHeight = dp(46)
            minimumHeight = dp(46)
            setPadding(dp(18), 0, dp(18), 0)
            contentDescription = "Mở ô gõ thử bàn phím"
            setOnClickListener { showKeyboardTestDialog() }
        }
        contentHost.addView(btnTryKeyboardFab, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(46),
            Gravity.BOTTOM or Gravity.END
        ).apply {
            bottomMargin = dp(10)
            marginEnd = dp(4)
        })

        mainCol.addView(contentHost, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        outerFrame.addView(mainCol, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val hasDestination = !intent?.getStringExtra(EXTRA_DESTINATION).isNullOrEmpty()
        if (savedInstanceState == null && !hasDestination) {
            attachLaunchSplashOverlay(outerFrame)
        }

        setContentView(outerFrame)
        setDarkSystemBars(light = false)

        selectTab(0, animateStar = false)
        applyDestinationIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyDestinationIntent(intent)
    }

    private fun applyDestinationIntent(targetIntent: Intent?) {
        val dest = targetIntent?.getStringExtra(EXTRA_DESTINATION) ?: return
        targetIntent.removeExtra(EXTRA_DESTINATION)
        when (dest) {
            "theme" -> {
                selectTab(1, animateStar = false)
                if (::themeTab.isInitialized) themeTab.openThemeGallery()
            }
            "font", "font_size" -> {
                selectTab(1, animateStar = false)
                if (::themeTab.isInitialized) themeTab.openFontEditor()
            }
            "sound_haptic" -> {
                selectTab(0, animateStar = false)
                if (::keyboardTab.isInitialized) {
                    val soundView = keyboardTab.expandAndFindSoundSection()
                    val scroll = tabs.getOrNull(0)?.contentView as? ScrollView
                    if (soundView != null && scroll != null) {
                        scroll.post { scroll.smoothScrollTo(0, soundView.top) }
                    }
                }
            }
            "settings" -> {
                selectTab(0, animateStar = false)
                val scroll = tabs.getOrNull(0)?.contentView as? ScrollView
                scroll?.post { scroll.scrollTo(0, 0) }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (currentTabIndex == 1 && ::themeTab.isInitialized && themeTab.isInEditorMode()) {
            themeTab.exitEditorMode()
            return
        }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    private fun showKeyboardTestDialog() {
        val bodyFont = LightKeyboardUi.bodyTypeface(this)
        val input = EditText(this).apply {
            hint = "Nhập thử Telex, Emoji hoặc Giao diện mới..."
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = bodyFont
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Thử nghiệm LightKeyboard")
            .setView(input)
            .setPositiveButton("Xong", null)
            .create()

        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
        input.post {
            input.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun attachLaunchSplashOverlay(root: FrameLayout) {
        val splashOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isClickable = true
            isFocusable = true
        }
        val splashStar = StarFourPointView(this).apply {
            contentDescription = "LightKeyboard Launch Star"
        }
        splashOverlay.addView(
            splashStar,
            FrameLayout.LayoutParams(dp(116), dp(116), Gravity.CENTER)
        )
        root.addView(
            splashOverlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        splashOverlay.postDelayed({
            if (isFinishing || isDestroyed) return@postDelayed
            setDarkSystemBars(light = false)
            splashStar.animate()
                .scaleX(7.5f)
                .scaleY(7.5f)
                .rotationBy(45f)
                .alpha(0f)
                .setDuration(440L)
                .setInterpolator(AccelerateInterpolator(1.35f))
                .start()
            splashOverlay.animate()
                .alpha(0f)
                .setStartDelay(90L)
                .setDuration(360L)
                .withEndAction {
                    runCatching { root.removeView(splashOverlay) }
                }
                .start()
        }, 120L)
    }

    private fun setDarkSystemBars(light: Boolean) {
        runCatching {
            val win = window ?: return
            if (Build.VERSION.SDK_INT < 35) {
                @Suppress("DEPRECATION")
                win.statusBarColor = if (light) Color.WHITE else Color.parseColor("#161A3E")
                @Suppress("DEPRECATION")
                win.navigationBarColor = if (light) Color.WHITE else Color.parseColor("#2A2229")
            }
            val decor = win.peekDecorView() ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val applyAppearance = {
                    runCatching {
                        win.insetsController?.setSystemBarsAppearance(
                            if (light) WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS else 0,
                            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        )
                    }
                }
                if (decor.isAttachedToWindow) {
                    applyAppearance()
                } else {
                    decor.post { applyAppearance() }
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                @Suppress("DEPRECATION")
                val flags = decor.systemUiVisibility
                @Suppress("DEPRECATION")
                decor.systemUiVisibility = if (light) {
                    flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                } else {
                    flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::keyboardTab.isInitialized) keyboardTab.refresh()
        if (::themeTab.isInitialized) themeTab.refresh()
        if (::geminiTab.isInitialized) geminiTab.refresh()
        if (::notebookTab.isInitialized) notebookTab.refresh()
        if (::crashCard.isInitialized) {
            val crash = KeyboardPrefs.getLastCrash(this)
            if (crash.isNotEmpty()) {
                crashTextView.text = crash.take(900)
                crashCard.visibility = View.VISIBLE
            } else {
                crashCard.visibility = View.GONE
            }
        }
        PinnedKeyboardOverlayService.refreshIfShowing(this)
    }

    override fun onPause() {
        PinnedKeyboardOverlayService.refreshIfShowing(this)
        super.onPause()
    }

    private fun buildUnifiedTabBar(bodyFont: Typeface): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        btnPrevTab = Button(this).apply {
            text = "‹"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(0, 0, 0, dp(2))
            contentDescription = "Thẻ trước"
            setOnClickListener {
                if (currentTabIndex > 0) {
                    selectTab(currentTabIndex - 1, animateStar = true)
                }
            }
        }
        bar.addView(btnPrevTab, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
            marginEnd = dp(6)
        })

        tabScrollView = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tabButtons.clear()
        for ((index, tab) in tabs.withIndex()) {
            val btn = Button(this).apply {
                text = tab.title
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                maxLines = 1
                minHeight = dp(40)
                minimumHeight = dp(40)
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(16), 0, dp(16), 0)
                setOnClickListener { selectTab(index, animateStar = true) }
            }
            tabButtons.add(btn)
            strip.addView(btn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(40)
            ).apply {
                if (index < tabs.lastIndex) marginEnd = dp(6)
            })
        }
        tabScrollView.addView(strip)
        bar.addView(tabScrollView, LinearLayout.LayoutParams(0, dp(42), 1f))

        btnNextTab = Button(this).apply {
            text = "›"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(0, 0, 0, dp(2))
            contentDescription = "Thẻ tiếp theo"
            setOnClickListener {
                if (currentTabIndex < tabs.lastIndex) {
                    selectTab(currentTabIndex + 1, animateStar = true)
                }
            }
        }
        bar.addView(btnNextTab, LinearLayout.LayoutParams(dp(34), dp(34)).apply {
            marginStart = dp(6)
        })

        return bar
    }

    private fun selectTab(newIndex: Int, animateStar: Boolean) {
        val clamped = newIndex.coerceIn(0, tabs.lastIndex)
        val prevIndex = currentTabIndex
        val changed = clamped != prevIndex

        currentTabIndex = clamped

        when (clamped) {
            0 -> if (::keyboardTab.isInitialized) keyboardTab.refresh()
            1 -> if (::themeTab.isInitialized) themeTab.refresh()
            2 -> if (::geminiTab.isInitialized) geminiTab.refresh()
            3 -> if (::notebookTab.isInitialized) notebookTab.refresh()
        }

        for ((idx, btn) in tabButtons.withIndex()) {
            val selected = idx == clamped
            btn.background = if (selected) {
                GboardStyle.rounded(LightKeyboardUi.tabActiveBg, dp(20))
            } else {
                GboardStyle.stateRounded(Color.TRANSPARENT, Color.parseColor("#26FFFFFF"), dp(20))
            }
            btn.setTextColor(if (selected) LightKeyboardUi.tabActiveFg else LightKeyboardUi.textSecondary)
        }

        if (::btnPrevTab.isInitialized && ::btnNextTab.isInitialized) {
            val canPrev = clamped > 0
            val canNext = clamped < tabs.lastIndex
            btnPrevTab.background = GboardStyle.circleState(
                Color.parseColor(if (canPrev) "#DDE2E8F0" else "#4D94A3B8"),
                Color.WHITE
            )
            btnPrevTab.setTextColor(Color.parseColor(if (canPrev) "#0F172A" else "#475569"))
            btnPrevTab.isEnabled = canPrev

            btnNextTab.background = GboardStyle.circleState(
                Color.parseColor(if (canNext) "#DDE2E8F0" else "#4D94A3B8"),
                Color.WHITE
            )
            btnNextTab.setTextColor(Color.parseColor(if (canNext) "#0F172A" else "#475569"))
            btnNextTab.isEnabled = canNext
        }

        if (::tabScrollView.isInitialized && clamped in tabButtons.indices) {
            val targetBtn = tabButtons[clamped]
            tabScrollView.post {
                val scrollW = tabScrollView.width
                if (scrollW > 0) {
                    val targetX = (targetBtn.left - (scrollW - targetBtn.width) / 2).coerceAtLeast(0)
                    tabScrollView.smoothScrollTo(targetX, 0)
                }
            }
        }

        if (::btnTryKeyboardFab.isInitialized) {
            btnTryKeyboardFab.visibility = if (clamped == 0 || clamped == 1) View.VISIBLE else View.GONE
        }

        if (changed) {
            val forward = clamped > prevIndex
            val oldView = tabs[prevIndex].contentView
            val newView = tabs[clamped].contentView

            oldView.animate().cancel()
            newView.animate().cancel()
            oldView.visibility = View.GONE
            oldView.translationX = 0f
            oldView.alpha = 1f

            val slideOffset = dp(36).toFloat() * if (forward) 1f else -1f
            newView.visibility = View.VISIBLE
            newView.translationX = slideOffset
            newView.alpha = 0f
            newView.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(240L)
                .setInterpolator(DecelerateInterpolator())
                .start()

            if (animateStar && ::starCornerView.isInitialized) {
                starCornerView.rotateQuarterTurn(clockwise = forward)
            }
        } else {
            for ((idx, entry) in tabs.withIndex()) {
                entry.contentView.visibility = if (idx == clamped) View.VISIBLE else View.GONE
            }
        }
    }

    private fun buildSwipeablePageHost(): FrameLayout {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y
                if (abs(dx) > abs(dy) * 1.4f && (abs(dx) > dp(48) || abs(velocityX) > 450f)) {
                    if (dx < 0 && currentTabIndex < tabs.lastIndex) {
                        selectTab(currentTabIndex + 1, animateStar = true)
                        return true
                    } else if (dx > 0 && currentTabIndex > 0) {
                        selectTab(currentTabIndex - 1, animateStar = true)
                        return true
                    }
                }
                return false
            }
        })

        return object : FrameLayout(this@MainActivity) {
            private var downX = 0f
            private var downY = 0f
            private var handlingSwipe = false

            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                detector.onTouchEvent(ev)
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.x
                        downY = ev.y
                        handlingSwipe = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = abs(ev.x - downX)
                        val dy = abs(ev.y - downY)
                        if (dx > touchSlop * 2 && dx > dy * 1.6f) {
                            handlingSwipe = true
                            return true
                        }
                    }
                }
                return super.onInterceptTouchEvent(ev)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (detector.onTouchEvent(event)) return true
                if (event.actionMasked == MotionEvent.ACTION_UP && handlingSwipe) {
                    val dx = event.x - downX
                    if (abs(dx) > dp(64)) {
                        if (dx < 0 && currentTabIndex < tabs.lastIndex) {
                            selectTab(currentTabIndex + 1, animateStar = true)
                        } else if (dx > 0 && currentTabIndex > 0) {
                            selectTab(currentTabIndex - 1, animateStar = true)
                        }
                    }
                    handlingSwipe = false
                    return true
                }
                return handlingSwipe || super.onTouchEvent(event)
            }
        }
    }

    private fun wrapInScroll(content: View): ScrollView {
        return ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(content, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_PICK_BG_IMAGE -> {
                val ok = KeyboardTheme.saveBackgroundFromUri(this, uri)
                if (ok) {
                    themeTab.refresh()
                    Toast.makeText(this, "Đã cập nhật ảnh nền bàn phím", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Không thể đọc ảnh đã chọn", Toast.LENGTH_SHORT).show()
                }
            }
            REQ_PICK_NOTEBOOK_DOC -> {
                notebookTab.handlePickedDocumentUri(uri)
            }
            REQ_PICK_CUSTOM_SOUND -> {
                val res = KeyboardFeedbackManager.importCustomSoundUri(this, uri)
                if (res.isSuccess) {
                    val fileName = res.getOrNull() ?: "âm thanh"
                    KeyboardFeedbackManager.previewSound(this, "custom")
                    if (::keyboardTab.isInitialized) keyboardTab.refresh()
                    if (::themeTab.isInitialized) themeTab.refresh()
                    Toast.makeText(this, "Đã tải lên: $fileName", Toast.LENGTH_SHORT).show()
                } else {
                    val err = res.exceptionOrNull()?.message ?: "Không thể nhập tệp âm thanh"
                    Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun launchDocumentPicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(
                    Intent.EXTRA_MIME_TYPES,
                    arrayOf(
                        "application/pdf",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "text/plain",
                        "text/markdown",
                        "text/csv"
                    )
                )
            }
            startActivityForResult(intent, REQ_PICK_NOTEBOOK_DOC)
        } catch (_: Throwable) {
            val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(fallback, REQ_PICK_NOTEBOOK_DOC)
        }
    }

    private fun launchPhotoPicker() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Intent(MediaStore.ACTION_PICK_IMAGES).apply {
                    type = "image/*"
                }
            } else {
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
            }
            startActivityForResult(intent, REQ_PICK_BG_IMAGE)
        } catch (_: Throwable) {
            val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/*"
            }
            startActivityForResult(fallback, REQ_PICK_BG_IMAGE)
        }
    }

    private fun launchAudioPicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
            }
            startActivityForResult(intent, REQ_PICK_CUSTOM_SOUND)
        } catch (_: Throwable) {
            val fallback = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
            }
            startActivityForResult(fallback, REQ_PICK_CUSTOM_SOUND)
        }
    }

    private fun dp(value: Int): Int = GboardStyle.dp(this, value)
}
