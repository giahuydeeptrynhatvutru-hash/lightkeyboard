package com.example

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainThemeTab(
    private val activity: Activity,
    private val onPickBgPhoto: () -> Unit,
    private val onPickCustomSound: () -> Unit,
    private val onSharedPrefsChanged: () -> Unit
) {

    private enum class StudioView {
        GALLERY,
        EDITOR
    }

    private enum class EditorTab {
        BACKGROUND,
        KEYS,
        FONT,
        SOUND
    }

    private var currentView = StudioView.GALLERY
    private var currentEditorTab = EditorTab.BACKGROUND
    private var isRefreshing = false

    private lateinit var galleryContainer: LinearLayout
    private lateinit var editorContainer: LinearLayout

    // Gallery views
    private lateinit var myThemesScrollRow: LinearLayout
    private lateinit var activeCustomActionsBar: LinearLayout
    private lateinit var activeCustomNameLabel: TextView
    private lateinit var presetGridContainer: LinearLayout

    // Editor views
    private lateinit var livePreview: ThemePreviewWidget.LivePreviewBanner
    private val editorTabButtons = mutableMapOf<EditorTab, Button>()
    private val editorSubPages = mutableMapOf<EditorTab, LinearLayout>()

    // Background & Colors page
    private lateinit var bgBrightnessContainer: LinearLayout
    private lateinit var bgBrightnessLabel: TextView
    private lateinit var bgBrightnessSeekBar: SeekBar
    private lateinit var keyAlphaContainer: LinearLayout
    private lateinit var keyAlphaLabel: TextView
    private lateinit var keyAlphaSeekBar: SeekBar
    private lateinit var btnClearBgImage: Button
    private val bgSwatchViews = mutableListOf<Pair<Int, View>>()
    private val keySwatchViews = mutableListOf<Pair<Int, View>>()
    private val accentSwatchViews = mutableListOf<Pair<Int, View>>()

    // Keys & Size page
    private lateinit var keyBordersToggle: LightToggleView
    private lateinit var cornerRadiusLabel: TextView
    private lateinit var cornerRadiusSeekBar: SeekBar
    private lateinit var keyHeightLabel: TextView
    private lateinit var keyHeightSeekBar: SeekBar

    // Fonts page (2-column grid matching friendly showcase)
    private val fontCards = mutableMapOf<String, LinearLayout>()
    private lateinit var fontSizeLabel: TextView
    private lateinit var fontSizeSeekBar: SeekBar

    // Sound page
    private val soundPresetCards = mutableMapOf<String, Button>()
    private lateinit var customSoundInfoLabel: TextView

    private fun dp(v: Int): Int = GboardStyle.dp(activity, v)

    fun isInEditorMode(): Boolean = currentView == StudioView.EDITOR

    fun exitEditorMode() {
        if (currentView == StudioView.EDITOR) {
            switchStudioView(StudioView.GALLERY)
        }
    }

    fun openThemeGallery() {
        if (::galleryContainer.isInitialized && currentView != StudioView.GALLERY) {
            switchStudioView(StudioView.GALLERY)
        }
    }

    fun openFontEditor() {
        if (!::editorContainer.isInitialized) return
        if (currentView != StudioView.EDITOR) {
            switchStudioView(StudioView.EDITOR)
        }
        selectEditorTab(EditorTab.FONT)
    }

    fun buildView(): LinearLayout {
        val bodyFont = LightKeyboardUi.bodyTypeface(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(72)) // Room for floating "Thử ngay" pill
        }

        galleryContainer = buildGalleryView(bodyFont)
        editorContainer = buildEditorView(bodyFont)
        editorContainer.visibility = View.GONE

        root.addView(galleryContainer)
        root.addView(editorContainer)

        refresh()
        return root
    }

    // ------------------------------------------------------------------------
    // Gallery Mode ("Giao diện của tôi" + "Mặc định & Màu sắc")
    // ------------------------------------------------------------------------

    private fun buildGalleryView(font: Typeface): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // "Giao diện của tôi" Header + quick Edit active theme button
        val myHeader = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(8))
        }
        myHeader.addView(TextView(activity).apply {
            text = "Giao diện của tôi"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create(font, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        myHeader.addView(Button(activity).apply {
            text = "✎  Tuỳ chỉnh"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(LightKeyboardUi.blueActive, LightKeyboardUi.blueActivePressed, dp(16))
            minHeight = dp(38)
            minimumHeight = dp(38)
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { switchStudioView(StudioView.EDITOR) }
        })
        col.addView(myHeader)

        // Horizontal scroll row of miniature custom theme cards (incl. "+" New card)
        val myThemesScroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
        }
        myThemesScrollRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        myThemesScroll.addView(myThemesScrollRow)
        col.addView(myThemesScroll, marginBottom(8))

        // Active Custom Theme action bar (name + Edit + Delete) shown cleanly when a saved theme is active
        activeCustomActionsBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GboardStyle.rounded(LightKeyboardUi.cardSurface, dp(16), LightKeyboardUi.cardBorder, dp(1))
            setPadding(dp(14), dp(8), dp(10), dp(8))
            visibility = View.GONE
        }
        activeCustomNameLabel = TextView(activity).apply {
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
        }
        activeCustomActionsBar.addView(activeCustomNameLabel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        activeCustomActionsBar.addView(Button(activity).apply {
            text = "Sửa"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(LightKeyboardUi.blueActive, LightKeyboardUi.blueActivePressed, dp(12))
            minHeight = dp(38)
            minimumHeight = dp(38)
            minWidth = dp(56)
            minimumWidth = dp(56)
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener { switchStudioView(StudioView.EDITOR) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)).apply { marginEnd = dp(6) })
        activeCustomActionsBar.addView(Button(activity).apply {
            text = "Xoá"
            isAllCaps = false
            setTextColor(GboardStyle.errorText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(GboardStyle.errorBg, Color.parseColor("#5F1D1D"), dp(12))
            minHeight = dp(38)
            minimumHeight = dp(38)
            minWidth = dp(56)
            minimumWidth = dp(56)
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                val activeId = KeyboardPrefs.getActiveCustomThemeId(activity)
                val profile = CustomThemeStore.list(activity).firstOrNull { it.id == activeId }
                if (profile != null) confirmDeleteProfile(profile)
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
        col.addView(activeCustomActionsBar, marginBottom(14))

        // Section: "Mặc định & Màu sắc" (2-column visual miniature card grid)
        col.addView(TextView(activity).apply {
            text = "Mặc định & Màu sắc"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create(font, Typeface.BOLD)
            setPadding(dp(2), dp(4), dp(2), dp(10))
        })

        presetGridContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        col.addView(presetGridContainer)

        return col
    }

    // ------------------------------------------------------------------------
    // Studio Editor Mode (Docked Live Preview + 4 Icon/Label Sub-Tabs)
    // ------------------------------------------------------------------------

    private fun buildEditorView(font: Typeface): LinearLayout {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // Top Bar: [← Thư viện]   Tuỳ chỉnh   [Lưu mẫu]
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topBar.addView(Button(activity).apply {
            text = "← Thư viện"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(Color.parseColor("#2A3348"), Color.parseColor("#3B475C"), dp(16))
            minHeight = dp(40)
            minimumHeight = dp(40)
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { switchStudioView(StudioView.GALLERY) }
        })
        topBar.addView(TextView(activity).apply {
            text = "Studio Tuỳ chỉnh"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create(font, Typeface.BOLD)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(Button(activity).apply {
            text = "Lưu mẫu"
            isAllCaps = false
            setTextColor(Color.parseColor("#052E16"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(LightKeyboardUi.greenAction, LightKeyboardUi.greenActionPressed, dp(16))
            minHeight = dp(40)
            minimumHeight = dp(40)
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { promptSaveCustomProfile() }
        })
        col.addView(topBar, marginBottom(10))

        // Live Interactive Keyboard Preview (always visible at top of Editor)
        livePreview = ThemePreviewWidget.LivePreviewBanner(activity)
        col.addView(livePreview.rootFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(152)
        ).apply { bottomMargin = dp(12) })

        // 4 Clean Studio Sub-Tabs (Nền & Màu | Phím & Cỡ | Nét chữ | Âm thanh)
        val subTabStrip = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GboardStyle.rounded(LightKeyboardUi.cardSurface, dp(16), LightKeyboardUi.cardBorder, dp(1))
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val tabDefs = listOf(
            EditorTab.BACKGROUND to "Nền & Màu",
            EditorTab.KEYS to "Phím & Cỡ",
            EditorTab.FONT to "Nét chữ",
            EditorTab.SOUND to "Âm thanh"
        )
        editorTabButtons.clear()
        for ((tab, title) in tabDefs) {
            val btn = Button(activity).apply {
                text = title
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create(font, Typeface.BOLD)
                minHeight = dp(40)
                minimumHeight = dp(40)
                minWidth = 0
                minimumWidth = 0
                setPadding(dp(6), 0, dp(6), 0)
                setOnClickListener { selectEditorTab(tab) }
            }
            editorTabButtons[tab] = btn
            subTabStrip.addView(btn, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(2) })
        }
        col.addView(subTabStrip, marginBottom(12))

        // Sub-pages container
        val card = LightKeyboardUi.createGlassCard(activity)
        val bgPage = buildEditorBackgroundPage(font)
        val keysPage = buildEditorKeysPage(font)
        val fontPage = buildEditorFontPage(font)
        val soundPage = buildEditorSoundPage(font)

        editorSubPages.clear()
        editorSubPages[EditorTab.BACKGROUND] = bgPage
        editorSubPages[EditorTab.KEYS] = keysPage
        editorSubPages[EditorTab.FONT] = fontPage
        editorSubPages[EditorTab.SOUND] = soundPage

        card.addView(bgPage)
        card.addView(keysPage)
        card.addView(fontPage)
        card.addView(soundPage)
        col.addView(card)

        selectEditorTab(EditorTab.BACKGROUND)
        return col
    }

    private fun buildEditorBackgroundPage(font: Typeface): LinearLayout {
        val page = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        val bgBtnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnPickBg = Button(activity).apply {
            text = "Tải ảnh nền lên"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(LightKeyboardUi.blueActive, LightKeyboardUi.blueActivePressed, dp(18))
            minHeight = dp(48)
            setOnClickListener { onPickBgPhoto() }
        }
        btnClearBgImage = Button(activity).apply {
            text = "Xoá ảnh"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(Color.parseColor("#334155"), Color.parseColor("#475569"), dp(18))
            minHeight = dp(48)
            setOnClickListener {
                KeyboardTheme.clearBackgroundImage(activity)
                refresh()
                Toast.makeText(activity, "Đã xoá ảnh nền bàn phím", Toast.LENGTH_SHORT).show()
            }
        }
        bgBtnRow.addView(btnPickBg, LinearLayout.LayoutParams(0, dp(48), 1.4f).apply { marginEnd = dp(8) })
        bgBtnRow.addView(btnClearBgImage, LinearLayout.LayoutParams(0, dp(48), 1f))
        page.addView(bgBtnRow, marginBottom(12))

        // Photo Brightness slider (Screenshot 4!)
        bgBrightnessContainer = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val curBright = KeyboardPrefs.getBgBrightnessPct(activity)
        bgBrightnessLabel = TextView(activity).apply {
            text = "Điều chỉnh độ sáng ảnh nền: ${curBright}%"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = font
            setPadding(0, dp(2), 0, dp(4))
        }
        bgBrightnessContainer.addView(bgBrightnessLabel)
        bgBrightnessSeekBar = SeekBar(activity).apply {
            max = 80
            progress = (curBright - 20).coerceIn(0, 80)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val pct = 20 + progress
                    bgBrightnessLabel.text = "Điều chỉnh độ sáng ảnh nền: ${pct}%"
                    if (fromUser && !isRefreshing) {
                        KeyboardPrefs.setBgBrightnessPct(activity, pct)
                        livePreview.bindCurrent()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        bgBrightnessContainer.addView(bgBrightnessSeekBar)
        page.addView(bgBrightnessContainer, marginBottom(10))

        // Key Opacity slider
        keyAlphaContainer = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val curAlpha = KeyboardPrefs.getKeyAlphaPct(activity)
        keyAlphaLabel = TextView(activity).apply {
            text = "Độ đục phím trên ảnh nền: ${curAlpha}%"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = font
            setPadding(0, dp(2), 0, dp(4))
        }
        keyAlphaContainer.addView(keyAlphaLabel)
        keyAlphaSeekBar = SeekBar(activity).apply {
            max = 65
            progress = (curAlpha - 35).coerceIn(0, 65)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val pct = 35 + progress
                    keyAlphaLabel.text = "Độ đục phím trên ảnh nền: ${pct}%"
                    if (fromUser && !isRefreshing) {
                        KeyboardPrefs.setKeyAlphaPct(activity, pct)
                        livePreview.bindCurrent()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        keyAlphaContainer.addView(keyAlphaSeekBar)
        page.addView(keyAlphaContainer, marginBottom(12))

        page.addView(createSubLabel("Màu nền bàn phím", font))
        page.addView(buildColorSwatchRow(KeyboardTheme.bgColorSwatches, bgSwatchViews) { color ->
            KeyboardPrefs.setCustomBgColor(activity, color)
            refresh()
        }, marginBottom(12))

        page.addView(createSubLabel("Màu nút phím", font))
        page.addView(buildColorSwatchRow(KeyboardTheme.keyColorSwatches, keySwatchViews) { color ->
            KeyboardPrefs.setCustomKeyColor(activity, color)
            refresh()
        }, marginBottom(12))

        page.addView(createSubLabel("Màu điểm nhấn (Enter / Space)", font))
        page.addView(buildColorSwatchRow(KeyboardTheme.accentColorSwatches, accentSwatchViews) { color ->
            KeyboardPrefs.setCustomAccentColor(activity, color)
            refresh()
        })

        return page
    }

    private fun buildEditorKeysPage(font: Typeface): LinearLayout {
        val page = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        // Key Borders Toggle ("Đường viền phím" - Screenshot 6!)
        val borderRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56)
            setPadding(0, dp(4), 0, dp(8))
            isClickable = true
            isFocusable = true
        }
        val borderCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        borderCol.addView(TextView(activity).apply {
            text = "Đường viền phím"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
        })
        borderCol.addView(TextView(activity).apply {
            text = "Tắt để chữ nổi trong suốt trực tiếp trên ảnh nền"
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = font
        })
        borderRow.addView(borderCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(10)
        })
        keyBordersToggle = LightToggleView(activity).apply {
            contentDescription = "Đường viền phím"
            onCheckedChanged = { checked ->
                if (!isRefreshing) {
                    KeyboardPrefs.setKeyBordersEnabled(activity, checked)
                    refresh()
                    onSharedPrefsChanged()
                }
            }
        }
        borderRow.setOnClickListener { keyBordersToggle.performClick() }
        borderRow.addView(keyBordersToggle)
        page.addView(borderRow)
        page.addView(LightKeyboardUi.createHairlineDivider(activity), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(1)
        ).apply { bottomMargin = dp(10) })

        val curRadius = KeyboardPrefs.getKeyCornerRadiusDp(activity)
        cornerRadiusLabel = TextView(activity).apply {
            text = "Bo góc nút: ${curRadius}dp"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(4))
        }
        page.addView(cornerRadiusLabel)
        cornerRadiusSeekBar = SeekBar(activity).apply {
            max = KeyboardPrefs.MAX_CORNER_RADIUS_DP - KeyboardPrefs.MIN_CORNER_RADIUS_DP
            progress = curRadius - KeyboardPrefs.MIN_CORNER_RADIUS_DP
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val r = KeyboardPrefs.MIN_CORNER_RADIUS_DP + progress
                    cornerRadiusLabel.text = "Bo góc nút: ${r}dp"
                    if (fromUser && !isRefreshing) {
                        KeyboardPrefs.setKeyCornerRadiusDp(activity, r)
                        livePreview.bindCurrent()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        page.addView(cornerRadiusSeekBar, marginBottom(12))

        val curHeight = KeyboardPrefs.getKeyHeightDp(activity)
        keyHeightLabel = TextView(activity).apply {
            text = "Chiều cao nút phím: ${curHeight}dp"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(4))
        }
        page.addView(keyHeightLabel)
        keyHeightSeekBar = SeekBar(activity).apply {
            max = KeyboardPrefs.MAX_KEY_HEIGHT_DP - KeyboardPrefs.MIN_KEY_HEIGHT_DP
            progress = curHeight - KeyboardPrefs.MIN_KEY_HEIGHT_DP
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val h = KeyboardPrefs.MIN_KEY_HEIGHT_DP + progress
                    keyHeightLabel.text = "Chiều cao nút phím: ${h}dp"
                    if (fromUser && !isRefreshing) {
                        KeyboardPrefs.setKeyHeightDp(activity, h)
                        onSharedPrefsChanged()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        page.addView(keyHeightSeekBar)
        return page
    }

    private fun buildEditorFontPage(font: Typeface): LinearLayout {
        val page = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        val curFontSize = KeyboardPrefs.getKeyFontSizeSp(activity)
        fontSizeLabel = TextView(activity).apply {
            text = "Cỡ chữ phím: ${curFontSize}sp"
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(4))
        }
        page.addView(fontSizeLabel)
        fontSizeSeekBar = SeekBar(activity).apply {
            max = KeyboardPrefs.MAX_FONT_SIZE_SP - KeyboardPrefs.MIN_FONT_SIZE_SP
            progress = curFontSize - KeyboardPrefs.MIN_FONT_SIZE_SP
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val sp = KeyboardPrefs.MIN_FONT_SIZE_SP + progress
                    fontSizeLabel.text = "Cỡ chữ phím: ${sp}sp"
                    if (fromUser && !isRefreshing) {
                        KeyboardPrefs.setKeyFontSizeSp(activity, sp)
                        livePreview.bindCurrent()
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        page.addView(fontSizeSeekBar, marginBottom(12))

        page.addView(createSubLabel("Chọn phông chữ (2 cột trực quan)", font))

        // 2-column spacious font cards (inspired by Screenshot 1!)
        fontCards.clear()
        val opts = KeyboardFonts.options
        var i = 0
        while (i < opts.size) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (c in 0..1) {
                if (i + c < opts.size) {
                    val opt = opts[i + c]
                    val previewTf = KeyboardFonts.resolveTypeface(activity, opt.id)
                    val card = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(10), dp(12), dp(10), dp(12))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            KeyboardPrefs.setKeyFontFamily(activity, opt.id)
                            refresh()
                        }
                    }
                    card.addView(TextView(activity).apply {
                        text = opt.label
                        setTextColor(LightKeyboardUi.textPrimary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                        typeface = previewTf
                        gravity = Gravity.CENTER
                    })
                    card.addView(TextView(activity).apply {
                        text = "Aa Bb Tiếng Việt"
                        setTextColor(LightKeyboardUi.textSecondary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        typeface = previewTf
                        gravity = Gravity.CENTER
                        setPadding(0, dp(2), 0, 0)
                    })
                    fontCards[opt.id] = card
                    row.addView(card, LinearLayout.LayoutParams(0, dp(64), 1f).apply {
                        if (c == 0) marginEnd = dp(8)
                    })
                } else {
                    row.addView(View(activity), LinearLayout.LayoutParams(0, dp(64), 1f))
                }
            }
            page.addView(row, marginBottom(8))
            i += 2
        }

        return page
    }

    private fun buildEditorSoundPage(font: Typeface): LinearLayout {
        val page = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

        page.addView(createSubLabel("Chọn kiểu âm thanh khi nhấn phím", font))

        soundPresetCards.clear()
        val opts = KeyboardFeedbackManager.soundOptions
        var i = 0
        while (i < opts.size) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0..1) {
                if (i + c < opts.size) {
                    val opt = opts[i + c]
                    val btn = Button(activity).apply {
                        text = opt.label
                        isAllCaps = false
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        typeface = Typeface.create(font, Typeface.BOLD)
                        minHeight = dp(48)
                        minimumHeight = dp(48)
                        setOnClickListener {
                            if (opt.id == "custom" && !KeyboardFeedbackManager.hasCustomSound(activity)) {
                                onPickCustomSound()
                                return@setOnClickListener
                            }
                            KeyboardPrefs.setSoundPreset(activity, opt.id)
                            KeyboardPrefs.setSoundEnabled(activity, true)
                            KeyboardFeedbackManager.previewSound(activity, opt.id)
                            refresh()
                            onSharedPrefsChanged()
                        }
                    }
                    soundPresetCards[opt.id] = btn
                    row.addView(btn, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        if (c == 0) marginEnd = dp(8)
                    })
                } else {
                    row.addView(View(activity), LinearLayout.LayoutParams(0, dp(48), 1f))
                }
            }
            page.addView(row, marginBottom(8))
            i += 2
        }

        customSoundInfoLabel = TextView(activity).apply {
            setTextColor(LightKeyboardUi.textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = font
            setPadding(0, dp(2), 0, dp(8))
        }
        page.addView(customSoundInfoLabel)

        val btnRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(Button(activity).apply {
            text = "+ Tải âm thanh riêng"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(LightKeyboardUi.blueActive, LightKeyboardUi.blueActivePressed, dp(16))
            minHeight = dp(48)
            setOnClickListener { onPickCustomSound() }
        }, LinearLayout.LayoutParams(0, dp(48), 1.4f).apply { marginEnd = dp(8) })
        btnRow.addView(Button(activity).apply {
            text = "▶ Nghe thử"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(Color.parseColor("#334155"), Color.parseColor("#475569"), dp(16))
            minHeight = dp(48)
            setOnClickListener { KeyboardFeedbackManager.previewSound(activity, KeyboardPrefs.getSoundPreset(activity)) }
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        page.addView(btnRow)
        return page
    }

    // ------------------------------------------------------------------------
    // Refresh & State Binding
    // ------------------------------------------------------------------------

    fun refresh() {
        if (!::galleryContainer.isInitialized) return
        isRefreshing = true
        try {
            renderGalleryCards()
            if (::livePreview.isInitialized) {
                livePreview.bindCurrent()
            }
            refreshEditorControls()
        } finally {
            isRefreshing = false
        }
    }

    private fun switchStudioView(target: StudioView) {
        currentView = target
        galleryContainer.visibility = if (target == StudioView.GALLERY) View.VISIBLE else View.GONE
        editorContainer.visibility = if (target == StudioView.EDITOR) View.VISIBLE else View.GONE
        refresh()
    }

    private fun selectEditorTab(tab: EditorTab) {
        currentEditorTab = tab
        for ((t, btn) in editorTabButtons) {
            val active = t == tab
            btn.background = GboardStyle.stateRounded(
                if (active) LightKeyboardUi.tabActiveBg else Color.TRANSPARENT,
                LightKeyboardUi.tilePressed,
                dp(12)
            )
            btn.setTextColor(if (active) LightKeyboardUi.tabActiveFg else LightKeyboardUi.textSecondary)
        }
        for ((t, page) in editorSubPages) {
            page.visibility = if (t == tab) View.VISIBLE else View.GONE
        }
    }

    private fun renderGalleryCards() {
        val bodyFont = LightKeyboardUi.bodyTypeface(activity)
        val profiles = CustomThemeStore.list(activity)
        val activeCustomId = KeyboardPrefs.getActiveCustomThemeId(activity)

        // 1. Horizontal scroll: "+" Create card + Saved Custom Theme thumbnail cards
        myThemesScrollRow.removeAllViews()

        val addTile = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GboardStyle.stateRounded(
                LightKeyboardUi.cardSurface,
                LightKeyboardUi.tilePressed,
                dp(16),
                LightKeyboardUi.blueActive,
                dp(1)
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { switchStudioView(StudioView.EDITOR) }
        }
        addTile.addView(TextView(activity).apply {
            text = "+"
            setTextColor(Color.parseColor("#93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            gravity = Gravity.CENTER
        })
        addTile.addView(TextView(activity).apply {
            text = "Tạo mới"
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
        })
        myThemesScrollRow.addView(addTile, LinearLayout.LayoutParams(dp(106), dp(92)).apply { marginEnd = dp(10) })

        for (profile in profiles) {
            val selected = profile.id == activeCustomId
            val preset = KeyboardTheme.presets.firstOrNull { it.id == profile.presetId } ?: KeyboardTheme.presets.first()
            val bgFile = CustomThemeStore.bgImageFileForProfile(activity, profile)
            val previewPalette = KeyboardTheme.resolvePreset(preset, profile.keyBordersEnabled).let { base ->
                val bg = if (profile.customBgColor != 0) profile.customBgColor else base.bgCanvas
                val key = if (profile.customKeyColor != 0) profile.customKeyColor else base.bgKey
                val acc = if (profile.customAccentColor != 0) profile.customAccentColor else base.bgEnterPill
                base.copy(
                    bgCanvas = bg,
                    bgKey = if (profile.keyBordersEnabled) key else Color.TRANSPARENT,
                    bgEnterPill = acc,
                    keyBordersEnabled = profile.keyBordersEnabled,
                    bgScrimAlpha = ((100 - profile.bgBrightnessPct) * 2.4f).toInt().coerceIn(10, 215)
                )
            }

            val holder = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (CustomThemeStore.applyProfile(activity, profile.id)) {
                        refresh()
                        onSharedPrefsChanged()
                        Toast.makeText(activity, "Đã áp dụng: ${profile.name}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            val thumb = ThemePreviewWidget.buildMiniKeyboardCanvas(
                context = activity,
                palette = previewPalette,
                bgPhotoFile = bgFile,
                isSelected = selected,
                cornerRadiusDp = profile.cornerRadiusDp
            )
            holder.addView(thumb, LinearLayout.LayoutParams(dp(124), dp(80)))
            holder.addView(TextView(activity).apply {
                text = profile.name
                setTextColor(if (selected) LightKeyboardUi.starGoldMain else LightKeyboardUi.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(4), dp(2), 0)
            })
            myThemesScrollRow.addView(holder, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(10) })
        }

        val activeProfile = profiles.firstOrNull { it.id == activeCustomId }
        if (activeProfile != null) {
            activeCustomActionsBar.visibility = View.VISIBLE
            activeCustomNameLabel.text = "Đang dùng: ${activeProfile.name}"
        } else {
            activeCustomActionsBar.visibility = View.GONE
        }

        // 2. Built-in Presets in 2-column visual card grid (Screenshot 3 style!)
        presetGridContainer.removeAllViews()
        val activePresetId = KeyboardPrefs.getThemePresetId(activity)
        val hasCustomOverrides = KeyboardPrefs.getCustomBgColor(activity) != 0 ||
            KeyboardPrefs.getCustomKeyColor(activity) != 0 ||
            KeyboardPrefs.getCustomAccentColor(activity) != 0 ||
            KeyboardTheme.bgImageFile(activity).exists() ||
            activeCustomId.isNotEmpty()
        val bordersOn = KeyboardPrefs.isKeyBordersEnabled(activity)

        var idx = 0
        while (idx < KeyboardTheme.presets.size) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0..1) {
                if (idx + c < KeyboardTheme.presets.size) {
                    val preset = KeyboardTheme.presets[idx + c]
                    val selected = !hasCustomOverrides && preset.id == activePresetId
                    val pPalette = KeyboardTheme.resolvePreset(preset, bordersOn)

                    val card = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        background = GboardStyle.stateRounded(
                            LightKeyboardUi.cardSurface,
                            LightKeyboardUi.tilePressed,
                            dp(16),
                            if (selected) LightKeyboardUi.starGoldMain else LightKeyboardUi.cardBorder,
                            dp(if (selected) 2 else 1)
                        )
                        setPadding(dp(8), dp(8), dp(8), dp(8))
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            KeyboardTheme.clearBackgroundImage(activity)
                            KeyboardPrefs.setThemePresetId(activity, preset.id)
                            refresh()
                        }
                    }

                    val thumb = ThemePreviewWidget.buildMiniKeyboardCanvas(
                        context = activity,
                        palette = pPalette,
                        bgPhotoFile = null,
                        isSelected = selected,
                        cornerRadiusDp = KeyboardPrefs.getKeyCornerRadiusDp(activity)
                    )
                    card.addView(thumb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(88)))

                    val footer = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(2), dp(8), dp(2), dp(2))
                    }
                    footer.addView(TextView(activity).apply {
                        text = preset.name
                        setTextColor(LightKeyboardUi.textPrimary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        typeface = Typeface.create(bodyFont, Typeface.BOLD)
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

                    footer.addView(TextView(activity).apply {
                        text = if (selected) "◉" else "○"
                        setTextColor(if (selected) LightKeyboardUi.starGoldMain else LightKeyboardUi.textMuted)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                        gravity = Gravity.CENTER
                    })
                    card.addView(footer)

                    row.addView(card, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c == 0) marginEnd = dp(10)
                    })
                } else {
                    row.addView(View(activity), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }
            }
            presetGridContainer.addView(row, marginBottom(10))
            idx += 2
        }
    }

    private fun refreshEditorControls() {
        val palette = KeyboardTheme.resolve(activity)
        val customBg = KeyboardPrefs.getCustomBgColor(activity)
        val customKey = KeyboardPrefs.getCustomKeyColor(activity)
        val customAccent = KeyboardPrefs.getCustomAccentColor(activity)

        bgBrightnessContainer.visibility = if (palette.hasBackgroundImage) View.VISIBLE else View.GONE
        bgBrightnessSeekBar.progress = (palette.bgBrightnessPct - 20).coerceIn(0, 80)
        bgBrightnessLabel.text = "Điều chỉnh độ sáng ảnh nền: ${palette.bgBrightnessPct}%"

        keyAlphaContainer.visibility = if (palette.hasBackgroundImage) View.VISIBLE else View.GONE
        keyAlphaSeekBar.progress = (palette.keyAlphaPct - 35).coerceIn(0, 65)
        keyAlphaLabel.text = "Độ đục phím trên ảnh nền: ${palette.keyAlphaPct}%"

        btnClearBgImage.isEnabled = palette.hasBackgroundImage
        btnClearBgImage.alpha = if (palette.hasBackgroundImage) 1f else 0.45f

        updateSwatchBorders(bgSwatchViews, customBg)
        updateSwatchBorders(keySwatchViews, customKey)
        updateSwatchBorders(accentSwatchViews, customAccent)

        keyBordersToggle.setChecked(palette.keyBordersEnabled)

        val radiusDp = KeyboardPrefs.getKeyCornerRadiusDp(activity)
        cornerRadiusLabel.text = "Bo góc nút: ${radiusDp}dp"
        cornerRadiusSeekBar.progress = (radiusDp - KeyboardPrefs.MIN_CORNER_RADIUS_DP).coerceIn(0, cornerRadiusSeekBar.max)

        val heightDp = KeyboardPrefs.getKeyHeightDp(activity)
        keyHeightLabel.text = "Chiều cao nút phím: ${heightDp}dp"
        keyHeightSeekBar.progress = (heightDp - KeyboardPrefs.MIN_KEY_HEIGHT_DP).coerceIn(0, keyHeightSeekBar.max)

        val fontSizeSp = KeyboardPrefs.getKeyFontSizeSp(activity)
        fontSizeLabel.text = "Cỡ chữ phím: ${fontSizeSp}sp"
        fontSizeSeekBar.progress = (fontSizeSp - KeyboardPrefs.MIN_FONT_SIZE_SP).coerceIn(0, fontSizeSeekBar.max)

        val activeFontId = KeyboardPrefs.getKeyFontFamily(activity)
        for ((fid, card) in fontCards) {
            val selected = fid == activeFontId
            card.background = GboardStyle.stateRounded(
                if (selected) Color.parseColor("#2A3B63") else LightKeyboardUi.innerSurface,
                LightKeyboardUi.tilePressed,
                dp(16),
                if (selected) LightKeyboardUi.starGoldMain else LightKeyboardUi.innerBorder,
                dp(if (selected) 2 else 1)
            )
        }

        val activeSound = KeyboardPrefs.getSoundPreset(activity)
        for ((sid, btn) in soundPresetCards) {
            val selected = sid == activeSound
            btn.background = GboardStyle.stateRounded(
                if (selected) LightKeyboardUi.tabActiveBg else Color.parseColor("#2A3348"),
                LightKeyboardUi.tilePressed,
                dp(16)
            )
            btn.setTextColor(if (selected) LightKeyboardUi.tabActiveFg else LightKeyboardUi.textPrimary)
        }
        val customName = KeyboardPrefs.getCustomSoundName(activity)
        customSoundInfoLabel.text = if (customName.isNotEmpty() && KeyboardFeedbackManager.hasCustomSound(activity)) {
            "Tệp âm thanh đã tải: $customName"
        } else {
            "Hỗ trợ MP3, WAV, OGG hoặc M4A (tối đa 2MB)"
        }
    }

    private fun promptSaveCustomProfile() {
        val input = EditText(activity).apply {
            hint = "Ví dụ: Gõ đêm Neon, Tối giản..."
            setText("Giao diện #${CustomThemeStore.list(activity).size + 1}")
            setSelection(text.length)
            setSingleLine(true)
        }
        AlertDialog.Builder(activity)
            .setTitle("Lưu vào Giao diện của tôi")
            .setMessage("Lưu trọn bộ ảnh nền, độ sáng, viền phím, phông chữ, kích cỡ và âm thanh hiện tại:")
            .setView(input)
            .setPositiveButton("Lưu") { _, _ ->
                val profile = CustomThemeStore.saveCurrentAsProfile(activity, input.text.toString())
                switchStudioView(StudioView.GALLERY)
                Toast.makeText(activity, "Đã lưu mẫu: ${profile.name}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Hủy", null)
            .show()
    }

    private fun confirmDeleteProfile(profile: CustomThemeProfile) {
        AlertDialog.Builder(activity)
            .setTitle("Xoá giao diện?")
            .setMessage("Bạn có chắc muốn xoá mẫu \"${profile.name}\"?")
            .setPositiveButton("Xoá") { _, _ ->
                CustomThemeStore.deleteProfile(activity, profile.id)
                refresh()
            }
            .setNegativeButton("Huỷ", null)
            .show()
    }

    private fun buildColorSwatchRow(
        swatches: List<Pair<Int, String>>,
        holder: MutableList<Pair<Int, View>>,
        onPick: (Int) -> Unit
    ): HorizontalScrollView {
        val scroll = HorizontalScrollView(activity).apply {
            isHorizontalScrollBarEnabled = false
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        holder.clear()
        for ((colorVal, desc) in swatches) {
            val view = TextView(activity).apply {
                text = if (colorVal == 0) "↺" else ""
                setTextColor(LightKeyboardUi.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                contentDescription = desc
                isClickable = true
                isFocusable = true
                setOnClickListener { onPick(colorVal) }
            }
            holder.add(colorVal to view)
            row.addView(view, LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                marginEnd = dp(8)
            })
        }
        scroll.addView(row)
        return scroll
    }

    private fun updateSwatchBorders(views: List<Pair<Int, View>>, selectedColor: Int) {
        for ((colorVal, v) in views) {
            val selected = colorVal == selectedColor
            val fill = if (colorVal == 0) Color.parseColor("#334155") else colorVal
            val strokeColor = if (selected) LightKeyboardUi.starGoldMain else LightKeyboardUi.cardBorder
            val strokeWidth = if (selected) dp(3) else dp(1)
            v.background = GboardStyle.rounded(fill, dp(22), strokeColor, strokeWidth)
        }
    }

    private fun createSubLabel(text: String, font: Typeface): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(font, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(8))
        }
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
