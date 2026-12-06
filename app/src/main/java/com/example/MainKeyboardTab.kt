package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

class MainKeyboardTab(
    private val activity: Activity,
    private val onSharedPrefsChanged: () -> Unit,
    private val onPickCustomSound: () -> Unit,
    private val onOpenTestKeyboard: () -> Unit
) {

    private var isRefreshing = false

    // Compact IME status bar
    private lateinit var imeReadyCard: LinearLayout
    private lateinit var imeReadyText: TextView
    private lateinit var setupActionCard: LinearLayout
    private lateinit var statusEnableLabel: TextView
    private lateinit var statusSelectLabel: TextView
    private lateinit var btnEnableIme: Button
    private lateinit var btnPickIme: Button

    // Segmented language pills
    private lateinit var btnModeTelex: Button
    private lateinit var btnModeEnglish: Button

    // Collapsible section summaries & toggles
    private lateinit var smartSummaryLabel: TextView
    private lateinit var nextWordSwitch: LightToggleView
    private lateinit var emojiPredictSwitch: LightToggleView
    private lateinit var autoCapSwitch: LightToggleView

    // Popular visual quick-toggle cards ("Cài đặt phổ biến")
    private lateinit var popularNumberCard: LinearLayout
    private lateinit var popularNumberBadge: PopularCheckBadge
    private lateinit var popularHintsCard: LinearLayout
    private lateinit var popularHintsBadge: PopularCheckBadge
    private lateinit var popularPopupCard: LinearLayout
    private lateinit var popularPopupBadge: PopularCheckBadge

    private lateinit var gestureSummaryLabel: TextView
    private lateinit var heightLabel: TextView
    private lateinit var heightSeekBar: SeekBar
    private lateinit var numberRowSwitch: LightToggleView
    private lateinit var keyHintsSwitch: LightToggleView
    private lateinit var dedicatedEmojiSwitch: LightToggleView
    private lateinit var keyBordersSwitch: LightToggleView
    private lateinit var keyPopupSwitch: LightToggleView
    private lateinit var spaceCursorSwitch: LightToggleView
    private lateinit var swipeDeleteSwitch: LightToggleView

    private lateinit var soundSummaryLabel: TextView
    private lateinit var soundSwitch: LightToggleView
    private lateinit var soundVolumeLabel: TextView
    private lateinit var soundVolumeIcon: ImageView
    private lateinit var soundVolumeSeekBar: SeekBar
    private lateinit var customSoundInfoLabel: TextView
    private lateinit var btnUploadSound: Button
    private lateinit var btnTestSound: Button
    private lateinit var hapticSwitch: LightToggleView
    private lateinit var hapticDurationLabel: TextView
    private lateinit var hapticDurationIcon: ImageView
    private lateinit var hapticSeekBar: SeekBar
    private val soundPresetButtons = mutableMapOf<String, Button>()
    private var soundAccordionCard: LinearLayout? = null
    private var soundAccordionExpandAction: (() -> Unit)? = null

    // Touch-to-Copy Accessibility card UI
    private lateinit var touchCopyStatusLabel: TextView
    private lateinit var btnTouchCopySetup: Button
    private lateinit var btnTouchCopyStart: Button
    private lateinit var touchCopyFloatingSwitch: LightToggleView

    private fun dp(v: Int): Int = GboardStyle.dp(activity, v)

    fun buildView(): LinearLayout {
        val bodyFont = LightKeyboardUi.bodyTypeface(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(72)) // Room for floating "Thử ngay" pill
        }

        // Slim ready banner (shown when LightKeyboard is both enabled & active)
        imeReadyCard = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GboardStyle.rounded(
                Color.parseColor("#1A22C55E"),
                dp(16),
                Color.parseColor("#5522C55E"),
                dp(1)
            )
            setPadding(dp(14), dp(10), dp(12), dp(10))
            visibility = View.GONE
        }
        imeReadyText = TextView(activity).apply {
            text = "✓  LightKeyboard đang được sử dụng"
            setTextColor(Color.parseColor("#4ADE80"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
        }
        imeReadyCard.addView(imeReadyText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        imeReadyCard.addView(Button(activity).apply {
            text = "Đổi bàn phím"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(Color.parseColor("#2A3548"), Color.parseColor("#3B475C"), dp(12))
            minHeight = dp(38)
            minimumHeight = dp(38)
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener {
                val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        })
        root.addView(imeReadyCard, marginBottom(12))

        // Setup prompt card (shown only when IME is not yet enabled or selected)
        setupActionCard = LightKeyboardUi.createGlassCard(activity, "KÍCH HOẠT BÀN PHÍM")
        val enableRow = buildSetupStepRow(
            font = bodyFont,
            buttonText = "Bật ngay",
            onLabelCreated = { statusEnableLabel = it },
            onButtonCreated = { btnEnableIme = it }
        ) {
            val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        }
        setupActionCard.addView(enableRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        setupActionCard.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

        val selectRow = buildSetupStepRow(
            font = bodyFont,
            buttonText = "Chọn ngay",
            onLabelCreated = { statusSelectLabel = it },
            onButtonCreated = { btnPickIme = it }
        ) {
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }
        setupActionCard.addView(selectRow)
        root.addView(setupActionCard, marginBottom(14))

        // Language & Input Mode (Clean segmented pill control)
        root.addView(createSectionHeader("NGÔN NGỮ GÕ", bodyFont))
        val langTrack = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GboardStyle.rounded(LightKeyboardUi.cardSurface, dp(18), LightKeyboardUi.cardBorder, dp(1))
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        btnModeTelex = createModePill("Tiếng Việt (Việt Nam) (QWERTY)", bodyFont) {
            KeyboardPrefs.setVietnameseEnabled(activity, true)
            refreshInputMethodUi()
            onSharedPrefsChanged()
        }
        btnModeEnglish = createModePill("English", bodyFont) {
            KeyboardPrefs.setVietnameseEnabled(activity, false)
            refreshInputMethodUi()
            onSharedPrefsChanged()
        }
        langTrack.addView(btnModeTelex, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.45f).apply { marginEnd = dp(4) })
        langTrack.addView(btnModeEnglish, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.55f))
        root.addView(langTrack, marginBottom(16))

        // Touch-to-Copy Card ("CHẠM ĐỂ CHÉP (TRỢ NĂNG IM LẶNG)")
        root.addView(buildTouchCopyCard(bodyFont), marginBottom(16))

        // Popular Quick Settings Card ("Cài đặt phổ biến")
        root.addView(buildPopularSettingsCard(bodyFont), marginBottom(16))

        // Section 1: GÕ & GỢI Ý THÔNG MINH (Open by default, spacious M3 rows)
        root.addView(createSectionHeader("GÕ & GỢI Ý THÔNG MINH", bodyFont))
        root.addView(buildAccordionCard(
            title = "Gợi ý từ, Emoji & viết hoa",
            expandedInitially = true,
            font = bodyFont,
            onSummaryCreated = { smartSummaryLabel = it }
        ) { body ->
            body.addView(buildM3ToggleRow(
                title = "Đề xuất từ tiếp theo",
                subtitle = "Hiện gợi ý từ phù hợp ngay trên thanh công cụ khi gõ",
                font = bodyFont,
                onCreated = { nextWordSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setNextWordSuggestions(activity, checked)
                    updateSectionSummaries()
                }
            ))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            body.addView(buildM3ToggleRow(
                title = "Dự đoán Emoji",
                subtitle = "Gợi ý emoji liên quan trực tiếp trên thanh dự đoán",
                font = bodyFont,
                onCreated = { emojiPredictSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setEmojiSuggestions(activity, checked)
                    updateSectionSummaries()
                }
            ))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            body.addView(buildM3ToggleRow(
                title = "Tự động viết hoa",
                subtitle = "Viết hoa chữ cái đầu câu và đầu dòng",
                font = bodyFont,
                onCreated = { autoCapSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setAutoCapitalize(activity, checked)
                    updateSectionSummaries()
                }
            ))
        }, marginBottom(14))

        // Section 2: BỐ CỤC, CỬ CHỈ & GIỌNG NÓI
        root.addView(createSectionHeader("BỐ CỤC, CỬ CHỈ & GIỌNG NÓI", bodyFont))
        root.addView(buildAccordionCard(
            title = "Hàng số, cử chỉ vuốt & nhập giọng nói",
            expandedInitially = false,
            font = bodyFont,
            onSummaryCreated = { gestureSummaryLabel = it }
        ) { body ->
            val curHeight = KeyboardPrefs.getKeyHeightDp(activity)
            heightLabel = TextView(activity).apply {
                text = "Chiều cao phím: ${curHeight}dp"
                setTextColor(LightKeyboardUi.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                setPadding(0, dp(6), 0, dp(4))
            }
            body.addView(heightLabel)
            heightSeekBar = SeekBar(activity).apply {
                max = KeyboardPrefs.MAX_KEY_HEIGHT_DP - KeyboardPrefs.MIN_KEY_HEIGHT_DP
                progress = curHeight - KeyboardPrefs.MIN_KEY_HEIGHT_DP
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val h = KeyboardPrefs.MIN_KEY_HEIGHT_DP + progress
                        heightLabel.text = "Chiều cao phím: ${h}dp"
                        if (fromUser && !isRefreshing) {
                            KeyboardPrefs.setKeyHeightDp(activity, h)
                            updateSectionSummaries()
                            onSharedPrefsChanged()
                        }
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            }
            body.addView(heightSeekBar, marginBottom(6))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            body.addView(buildM3ToggleRow(
                title = "Hàng số (1–0)",
                subtitle = "Hiển thị hàng số cố định phía trên hàng chữ",
                font = bodyFont,
                onCreated = { numberRowSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setShowNumberRow(activity, checked)
                    refreshPopularSettingsUi()
                    updateSectionSummaries()
                    onSharedPrefsChanged()
                }
            ))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            body.addView(buildM3ToggleRow(
                title = "Ký tự phụ trên phím (@, #, *)",
                subtitle = "Hiển thị số và ký tự đặc biệt ở góc phím chữ, nhấn giữ để nhập",
                font = bodyFont,
                onCreated = { keyHintsSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setShowKeyHints(activity, checked)
                    refreshPopularSettingsUi()
                    updateSectionSummaries()
                    onSharedPrefsChanged()
                }
            ))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            body.addView(buildM3ToggleRow(
                title = "Phím emoji riêng",
                subtitle = "Hiển thị phím mở Emoji cạnh Space ở hàng dưới cùng",
                font = bodyFont,
                onCreated = { dedicatedEmojiSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setDedicatedEmojiKey(activity, checked)
                    updateSectionSummaries()
                    onSharedPrefsChanged()
                }
            ))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            body.addView(buildM3ToggleRow(
                title = "Đường viền phím",
                subtitle = "Bật viền phím rõ nét hoặc tắt để nổi chữ trên ảnh nền",
                font = bodyFont,
                onCreated = { keyBordersSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setKeyBordersEnabled(activity, checked)
                    updateSectionSummaries()
                    onSharedPrefsChanged()
                }
            ))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            body.addView(buildM3ToggleRow(
                title = "Cửa sổ bật lên phím",
                subtitle = "Phóng to ký tự nổi phía trên khi chạm phím",
                font = bodyFont,
                onCreated = { keyPopupSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setKeyPopupEnabled(activity, checked)
                    refreshPopularSettingsUi()
                    updateSectionSummaries()
                    onSharedPrefsChanged()
                }
            ))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            body.addView(buildM3ToggleRow(
                title = "Điều khiển con trỏ",
                subtitle = "Nhấn giữ hoặc trượt phím Space để di chuyển con trỏ",
                font = bodyFont,
                onCreated = { spaceCursorSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setSpaceCursorControl(activity, checked)
                    updateSectionSummaries()
                }
            ))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            body.addView(buildM3ToggleRow(
                title = "Xóa nhanh",
                subtitle = "Trượt sang trái từ phím Delete để chọn và xóa nhiều từ",
                font = bodyFont,
                onCreated = { swipeDeleteSwitch = it },
                onChanged = { checked ->
                    KeyboardPrefs.setSwipeDeleteEnabled(activity, checked)
                    updateSectionSummaries()
                }
            ))
        }, marginBottom(14))

        // Section 3: ÂM THANH & RUNG KHI NHẤN PHÍM
        root.addView(createSectionHeader("ÂM THANH & PHẢN HỒI XÚC GIÁC", bodyFont))
        val soundCard = buildAccordionCard(
            title = "Âm thanh & Rung",
            expandedInitially = false,
            font = bodyFont,
            onSummaryCreated = { soundSummaryLabel = it },
            onBindExpander = { expandAction -> soundAccordionExpandAction = expandAction }
        ) { body ->
            val curVol = KeyboardPrefs.getSoundVolumePct(activity)
            val soundHeaderRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(2))
            }
            val soundTextCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
            }
            soundTextCol.addView(TextView(activity).apply {
                text = "Âm lượng khi nhấn phím"
                setTextColor(LightKeyboardUi.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
            })
            soundVolumeLabel = TextView(activity).apply {
                text = if (KeyboardPrefs.isSoundEnabled(activity)) "Mức âm lượng: ${curVol}%" else "Đang tắt âm"
                setTextColor(LightKeyboardUi.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = bodyFont
                setPadding(0, dp(2), 0, 0)
            }
            soundTextCol.addView(soundVolumeLabel)
            soundHeaderRow.addView(soundTextCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            })

            soundSwitch = LightToggleView(activity).apply {
                contentDescription = "Âm lượng khi nhấn phím"
                onCheckedChanged = { checked ->
                    if (!isRefreshing) {
                        KeyboardPrefs.setSoundEnabled(activity, checked)
                        if (checked) {
                            if (KeyboardPrefs.getSoundVolumePct(activity) <= 0) {
                                KeyboardPrefs.setSoundVolumePct(activity, KeyboardPrefs.DEFAULT_SOUND_VOLUME_PCT)
                            }
                            KeyboardFeedbackManager.previewSound(activity, KeyboardPrefs.getSoundPreset(activity))
                        }
                        refreshFeedbackUi()
                        updateSectionSummaries()
                        onSharedPrefsChanged()
                    }
                }
            }
            soundHeaderRow.addView(soundSwitch)
            body.addView(soundHeaderRow)

            val soundSliderRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(8))
            }
            soundVolumeIcon = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = "Biểu tượng âm lượng"
            }
            soundSliderRow.addView(soundVolumeIcon, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) })

            var lastSoundPreviewMs = 0L
            soundVolumeSeekBar = SeekBar(activity).apply {
                max = 100
                progress = curVol
                contentDescription = "Thanh chỉnh âm lượng khi nhấn phím"
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser && !isRefreshing) {
                            KeyboardPrefs.setSoundVolumePct(activity, progress)
                            soundVolumeLabel.text = if (KeyboardPrefs.isSoundEnabled(activity)) "Mức âm lượng: ${progress}%" else "Đang tắt âm"
                            if (KeyboardPrefs.isSoundEnabled(activity) && progress > 0) {
                                val now = System.currentTimeMillis()
                                if (now - lastSoundPreviewMs >= 110L) {
                                    lastSoundPreviewMs = now
                                    KeyboardFeedbackManager.previewSoundWithVolume(
                                        activity,
                                        KeyboardPrefs.getSoundPreset(activity),
                                        progress
                                    )
                                }
                            }
                            updateSectionSummaries()
                        }
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {
                        lastSoundPreviewMs = 0L
                    }
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        if (KeyboardPrefs.isSoundEnabled(activity)) {
                            val vol = KeyboardPrefs.getSoundVolumePct(activity)
                            if (vol > 0) {
                                KeyboardFeedbackManager.previewSoundWithVolume(
                                    activity,
                                    KeyboardPrefs.getSoundPreset(activity),
                                    vol
                                )
                            }
                        }
                        onSharedPrefsChanged()
                    }
                })
            }
            soundSliderRow.addView(soundVolumeSeekBar, LinearLayout.LayoutParams(0, dp(36), 1f))
            body.addView(soundSliderRow)

            val presetScroll = HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(0, dp(2), 0, dp(6))
            }
            val presetRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            soundPresetButtons.clear()
            for (opt in KeyboardFeedbackManager.soundOptions) {
                val btn = Button(activity).apply {
                    text = opt.label
                    isAllCaps = false
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    typeface = Typeface.create(bodyFont, Typeface.BOLD)
                    minHeight = dp(42)
                    minimumHeight = dp(42)
                    minWidth = 0
                    minimumWidth = 0
                    setPadding(dp(14), 0, dp(14), 0)
                    setOnClickListener {
                        if (opt.id == "custom" && !KeyboardFeedbackManager.hasCustomSound(activity)) {
                            onPickCustomSound()
                            return@setOnClickListener
                        }
                        KeyboardPrefs.setSoundPreset(activity, opt.id)
                        KeyboardPrefs.setSoundEnabled(activity, true)
                        KeyboardFeedbackManager.previewSound(activity, opt.id)
                        refreshFeedbackUi()
                        updateSectionSummaries()
                        onSharedPrefsChanged()
                    }
                }
                soundPresetButtons[opt.id] = btn
                presetRow.addView(btn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)).apply {
                    marginEnd = dp(8)
                })
            }
            presetScroll.addView(presetRow)
            body.addView(presetScroll)

            customSoundInfoLabel = TextView(activity).apply {
                setTextColor(LightKeyboardUi.textMuted)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = bodyFont
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setPadding(0, dp(2), 0, dp(8))
            }
            body.addView(customSoundInfoLabel)

            val soundActionRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            btnUploadSound = Button(activity).apply {
                text = "+ Tải âm thanh riêng"
                isAllCaps = false
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                background = GboardStyle.stateRounded(LightKeyboardUi.blueActive, LightKeyboardUi.blueActivePressed, dp(16))
                minHeight = dp(46)
                minimumHeight = dp(46)
                setOnClickListener { onPickCustomSound() }
            }
            btnTestSound = Button(activity).apply {
                text = "▶ Nghe thử"
                isAllCaps = false
                setTextColor(LightKeyboardUi.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
                background = GboardStyle.stateRounded(Color.parseColor("#334155"), Color.parseColor("#475569"), dp(16))
                minHeight = dp(46)
                minimumHeight = dp(46)
                setOnClickListener {
                    KeyboardFeedbackManager.previewSound(activity, KeyboardPrefs.getSoundPreset(activity))
                }
            }
            soundActionRow.addView(btnUploadSound, LinearLayout.LayoutParams(0, dp(46), 1.4f).apply { marginEnd = dp(8) })
            soundActionRow.addView(btnTestSound, LinearLayout.LayoutParams(0, dp(46), 1f))
            body.addView(soundActionRow, marginBottom(8))
            body.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

            val curDurationMs = KeyboardPrefs.getHapticDurationMs(activity)
            val hapticHeaderRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(2))
            }
            val hapticTextCol = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
            }
            hapticTextCol.addView(TextView(activity).apply {
                text = "Thời gian rung khi nhấn phím"
                setTextColor(LightKeyboardUi.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.create(bodyFont, Typeface.BOLD)
            })
            hapticDurationLabel = TextView(activity).apply {
                text = if (KeyboardPrefs.isHapticEnabled(activity)) "Thời gian rung: ${curDurationMs} ms" else "Đang tắt rung"
                setTextColor(LightKeyboardUi.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = bodyFont
                setPadding(0, dp(2), 0, 0)
            }
            hapticTextCol.addView(hapticDurationLabel)
            hapticHeaderRow.addView(hapticTextCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            })

            hapticSwitch = LightToggleView(activity).apply {
                contentDescription = "Thời gian rung khi nhấn phím"
                onCheckedChanged = { checked ->
                    if (!isRefreshing) {
                        KeyboardPrefs.setHapticEnabled(activity, checked)
                        if (checked) {
                            KeyboardFeedbackManager.previewHapticDuration(
                                activity,
                                KeyboardPrefs.getHapticDurationMs(activity),
                                hapticSwitch
                            )
                        }
                        refreshFeedbackUi()
                        updateSectionSummaries()
                        onSharedPrefsChanged()
                    }
                }
            }
            hapticHeaderRow.addView(hapticSwitch)
            body.addView(hapticHeaderRow)

            val hapticSliderRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            hapticDurationIcon = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = "Biểu tượng thời gian rung"
            }
            hapticSliderRow.addView(hapticDurationIcon, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) })

            val durationRange = KeyboardPrefs.MAX_HAPTIC_DURATION_MS - KeyboardPrefs.MIN_HAPTIC_DURATION_MS
            hapticSeekBar = SeekBar(activity).apply {
                max = durationRange
                progress = (curDurationMs - KeyboardPrefs.MIN_HAPTIC_DURATION_MS).coerceIn(0, durationRange)
                contentDescription = "Thanh chỉnh thời gian rung khi nhấn phím"
                var lastPreviewMs = 0L
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val ms = (KeyboardPrefs.MIN_HAPTIC_DURATION_MS + progress)
                            .coerceIn(KeyboardPrefs.MIN_HAPTIC_DURATION_MS, KeyboardPrefs.MAX_HAPTIC_DURATION_MS)
                        hapticDurationLabel.text = if (KeyboardPrefs.isHapticEnabled(activity)) "Thời gian rung: ${ms} ms" else "Đang tắt rung"
                        if (fromUser && !isRefreshing) {
                            KeyboardPrefs.setHapticDurationMs(activity, ms)
                            if (KeyboardPrefs.isHapticEnabled(activity)) {
                                val now = System.currentTimeMillis()
                                if (now - lastPreviewMs >= 65L) {
                                    lastPreviewMs = now
                                    KeyboardFeedbackManager.previewHapticDuration(activity, ms, seekBar)
                                }
                            }
                            updateSectionSummaries()
                        }
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {
                        lastPreviewMs = 0L
                    }
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {
                        if (KeyboardPrefs.isHapticEnabled(activity)) {
                            KeyboardFeedbackManager.previewHapticDuration(
                                activity,
                                KeyboardPrefs.getHapticDurationMs(activity),
                                seekBar
                            )
                        }
                        onSharedPrefsChanged()
                    }
                })
            }
            hapticSliderRow.addView(hapticSeekBar, LinearLayout.LayoutParams(0, dp(36), 1f))
            body.addView(hapticSliderRow)
        }
        soundAccordionCard = soundCard
        root.addView(soundCard, marginBottom(14))

        // Quick jump button card (convenient in addition to floating "Thử ngay" FAB)
        root.addView(Button(activity).apply {
            text = "⌨  Mở khung gõ thử ngay"
            isAllCaps = false
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create(bodyFont, Typeface.BOLD)
            background = GboardStyle.stateRounded(
                LightKeyboardUi.cardSurface,
                LightKeyboardUi.tilePressed,
                dp(18),
                LightKeyboardUi.cardBorder,
                dp(1)
            )
            minHeight = dp(50)
            minimumHeight = dp(50)
            setOnClickListener { onOpenTestKeyboard() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)))

        refresh()
        return root
    }

    fun refresh() {
        isRefreshing = true
        try {
            refreshImeStatus()
            refreshInputMethodUi()
            refreshTouchCopyUi()
            refreshPopularSettingsUi()
            if (::nextWordSwitch.isInitialized) {
                nextWordSwitch.setChecked(KeyboardPrefs.isNextWordSuggestions(activity))
                emojiPredictSwitch.setChecked(KeyboardPrefs.isEmojiSuggestions(activity))
                autoCapSwitch.setChecked(KeyboardPrefs.isAutoCapitalize(activity))
            }
            if (::heightSeekBar.isInitialized) {
                val h = KeyboardPrefs.getKeyHeightDp(activity)
                heightSeekBar.progress = h - KeyboardPrefs.MIN_KEY_HEIGHT_DP
                heightLabel.text = "Chiều cao phím: ${h}dp"
                numberRowSwitch.setChecked(KeyboardPrefs.isShowNumberRow(activity))
                keyHintsSwitch.setChecked(KeyboardPrefs.isShowKeyHints(activity))
                dedicatedEmojiSwitch.setChecked(KeyboardPrefs.isDedicatedEmojiKey(activity))
                keyBordersSwitch.setChecked(KeyboardPrefs.isKeyBordersEnabled(activity))
                keyPopupSwitch.setChecked(KeyboardPrefs.isKeyPopupEnabled(activity))
                spaceCursorSwitch.setChecked(KeyboardPrefs.isSpaceCursorControl(activity))
                swipeDeleteSwitch.setChecked(KeyboardPrefs.isSwipeDeleteEnabled(activity))
            }
            refreshFeedbackUi()
            updateSectionSummaries()
        } finally {
            isRefreshing = false
        }
    }

    private fun updateSectionSummaries() {
        if (::smartSummaryLabel.isInitialized) {
            val activeCount = listOf(
                KeyboardPrefs.isNextWordSuggestions(activity),
                KeyboardPrefs.isEmojiSuggestions(activity),
                KeyboardPrefs.isAutoCapitalize(activity)
            ).count { it }
            smartSummaryLabel.text = "Đang bật $activeCount/3 tính năng thông minh"
        }
        if (::gestureSummaryLabel.isInitialized) {
            val h = KeyboardPrefs.getKeyHeightDp(activity)
            val num = if (KeyboardPrefs.isShowNumberRow(activity)) "Có hàng số" else "Ẩn hàng số"
            val borders = if (KeyboardPrefs.isKeyBordersEnabled(activity)) "Có viền phím" else "Không viền"
            gestureSummaryLabel.text = "Cỡ phím ${h}dp • $num • $borders"
        }
        if (::soundSummaryLabel.isInitialized) {
            val sndLabel = if (KeyboardPrefs.isSoundEnabled(activity)) {
                "Âm lượng ${KeyboardPrefs.getSoundVolumePct(activity)}%"
            } else {
                "Tắt âm"
            }
            val hapLabel = if (KeyboardPrefs.isHapticEnabled(activity)) {
                "Rung ${KeyboardPrefs.getHapticDurationMs(activity)}ms"
            } else {
                "Tắt rung"
            }
            soundSummaryLabel.text = "$sndLabel • $hapLabel"
        }
    }

    private fun refreshFeedbackUi() {
        if (!::soundSwitch.isInitialized) return
        val activeColor = Color.parseColor("#93C5FD")
        val mutedColor = Color.parseColor("#64748B")
        val trackBg = Color.parseColor("#334155")

        val soundOn = KeyboardPrefs.isSoundEnabled(activity)
        val volPct = KeyboardPrefs.getSoundVolumePct(activity)
        soundSwitch.setChecked(soundOn)
        soundVolumeLabel.text = if (soundOn) "Mức âm lượng: ${volPct}%" else "Đang tắt âm"
        soundVolumeIcon.setImageDrawable(
            GboardIcons.drawable(
                GboardIcons.Type.SOUND_HAPTIC,
                if (soundOn) activeColor else mutedColor,
                dp(22)
            )
        )
        soundVolumeSeekBar.progress = volPct
        soundVolumeSeekBar.isEnabled = soundOn
        soundVolumeSeekBar.alpha = if (soundOn) 1f else 0.45f
        val soundTint = ColorStateList.valueOf(if (soundOn) activeColor else mutedColor)
        soundVolumeSeekBar.progressTintList = soundTint
        soundVolumeSeekBar.thumbTintList = soundTint
        soundVolumeSeekBar.progressBackgroundTintList = ColorStateList.valueOf(trackBg)

        val activePreset = KeyboardPrefs.getSoundPreset(activity)
        for ((id, btn) in soundPresetButtons) {
            val selected = id == activePreset
            btn.background = GboardStyle.stateRounded(
                if (selected) LightKeyboardUi.tabActiveBg else Color.parseColor("#2A3348"),
                LightKeyboardUi.tilePressed,
                dp(18)
            )
            btn.setTextColor(if (selected) LightKeyboardUi.tabActiveFg else LightKeyboardUi.textPrimary)
        }
        val customName = KeyboardPrefs.getCustomSoundName(activity)
        customSoundInfoLabel.text = if (customName.isNotEmpty() && KeyboardFeedbackManager.hasCustomSound(activity)) {
            "Tệp âm thanh đã tải: $customName"
        } else {
            "Hỗ trợ MP3, WAV, OGG hoặc M4A (tối đa 2MB)"
        }

        val hapticOn = KeyboardPrefs.isHapticEnabled(activity)
        hapticSwitch.setChecked(hapticOn)
        val durationMs = KeyboardPrefs.getHapticDurationMs(activity)
        hapticDurationLabel.text = if (hapticOn) "Thời gian rung: ${durationMs} ms" else "Đang tắt rung"
        hapticDurationIcon.setImageDrawable(
            GboardIcons.drawable(
                GboardIcons.Type.HAPTIC_PHONE,
                if (hapticOn) activeColor else mutedColor,
                dp(22)
            )
        )
        hapticSeekBar.progress = (durationMs - KeyboardPrefs.MIN_HAPTIC_DURATION_MS)
            .coerceIn(0, KeyboardPrefs.MAX_HAPTIC_DURATION_MS - KeyboardPrefs.MIN_HAPTIC_DURATION_MS)
        hapticSeekBar.isEnabled = hapticOn
        hapticSeekBar.alpha = if (hapticOn) 1f else 0.45f
        val hapticTint = ColorStateList.valueOf(if (hapticOn) activeColor else mutedColor)
        hapticSeekBar.progressTintList = hapticTint
        hapticSeekBar.thumbTintList = hapticTint
        hapticSeekBar.progressBackgroundTintList = ColorStateList.valueOf(trackBg)
    }

    private fun refreshImeStatus() {
        if (!::imeReadyCard.isInitialized) return
        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val isEnabled = imm.enabledInputMethodList.any { it.packageName == activity.packageName }
        val defaultIme = Settings.Secure.getString(activity.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        val isSelected = defaultIme.startsWith("${activity.packageName}/")

        if (isEnabled && isSelected) {
            imeReadyCard.visibility = View.VISIBLE
            setupActionCard.visibility = View.GONE
        } else {
            imeReadyCard.visibility = View.GONE
            setupActionCard.visibility = View.VISIBLE

            statusEnableLabel.text = if (isEnabled) "1. Bật LightKeyboard — Hoàn tất ✓" else "1. Bật LightKeyboard trong Cài đặt hệ thống"
            statusEnableLabel.setTextColor(Color.parseColor(if (isEnabled) "#4ADE80" else "#F8FAFC"))
            btnEnableIme.text = if (isEnabled) "Đã bật" else "Bật ngay"
            btnEnableIme.background = GboardStyle.stateRounded(
                if (isEnabled) Color.parseColor("#16A34A") else LightKeyboardUi.greenAction,
                LightKeyboardUi.greenActionPressed,
                dp(14)
            )
            btnEnableIme.setTextColor(if (isEnabled) Color.WHITE else Color.parseColor("#052E16"))

            statusSelectLabel.text = if (isSelected) "2. Chọn mặc định — Hoàn tất ✓" else "2. Chọn LightKeyboard làm bàn phím"
            statusSelectLabel.setTextColor(Color.parseColor(if (isSelected) "#4ADE80" else "#F8FAFC"))
            btnPickIme.text = if (isSelected) "Đã chọn" else "Chọn ngay"
            btnPickIme.background = GboardStyle.stateRounded(
                if (isSelected) LightKeyboardUi.blueActive else LightKeyboardUi.greenAction,
                if (isSelected) LightKeyboardUi.blueActivePressed else LightKeyboardUi.greenActionPressed,
                dp(14)
            )
            btnPickIme.setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#052E16"))
        }
    }

    private fun refreshInputMethodUi() {
        if (!::btnModeTelex.isInitialized) return
        val vieOn = KeyboardPrefs.isVietnameseEnabled(activity)

        btnModeTelex.background = GboardStyle.stateRounded(
            if (vieOn) LightKeyboardUi.tabActiveBg else Color.TRANSPARENT,
            LightKeyboardUi.tilePressed,
            dp(14)
        )
        btnModeTelex.setTextColor(if (vieOn) LightKeyboardUi.tabActiveFg else LightKeyboardUi.textSecondary)

        btnModeEnglish.background = GboardStyle.stateRounded(
            if (!vieOn) LightKeyboardUi.tabActiveBg else Color.TRANSPARENT,
            LightKeyboardUi.tilePressed,
            dp(14)
        )
        btnModeEnglish.setTextColor(if (!vieOn) LightKeyboardUi.tabActiveFg else LightKeyboardUi.textSecondary)
    }

    private fun createSectionHeader(text: String, font: Typeface): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(Color.parseColor("#93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(font, Typeface.BOLD)
            letterSpacing = 0.06f
            setPadding(dp(4), 0, dp(4), dp(8))
        }
    }

    fun expandAndFindSoundSection(): View? {
        soundAccordionExpandAction?.invoke()
        return soundAccordionCard
    }

    private fun buildAccordionCard(
        title: String,
        expandedInitially: Boolean,
        font: Typeface,
        onSummaryCreated: (TextView) -> Unit,
        onBindExpander: ((() -> Unit) -> Unit)? = null,
        populate: (LinearLayout) -> Unit
    ): LinearLayout {
        val card = LightKeyboardUi.createGlassCard(activity)
        var expanded = expandedInitially

        val headerRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            isClickable = true
            isFocusable = true
        }
        val titleCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleCol.addView(TextView(activity).apply {
            text = title
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
        })
        val summaryTv = TextView(activity).apply {
            setTextColor(LightKeyboardUi.textMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = font
            setPadding(0, dp(2), 0, 0)
        }
        onSummaryCreated(summaryTv)
        titleCol.addView(summaryTv)
        headerRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })

        val chevronTv = TextView(activity).apply {
            text = if (expanded) "▴" else "▾"
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            background = GboardStyle.circleState(Color.parseColor("#243049"), LightKeyboardUi.tilePressed)
        }
        headerRow.addView(chevronTv, LinearLayout.LayoutParams(dp(34), dp(34)))

        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (expanded) View.VISIBLE else View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        populate(body)

        onBindExpander?.invoke {
            if (!expanded) {
                expanded = true
                body.visibility = View.VISIBLE
                chevronTv.text = "▴"
            }
        }

        headerRow.setOnClickListener {
            expanded = !expanded
            body.visibility = if (expanded) View.VISIBLE else View.GONE
            chevronTv.text = if (expanded) "▴" else "▾"
        }

        card.addView(headerRow)
        card.addView(body)
        return card
    }

    private fun buildM3ToggleRow(
        title: String,
        subtitle: String,
        font: Typeface,
        onCreated: (LightToggleView) -> Unit,
        onChanged: (Boolean) -> Unit
    ): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(58)
            setPadding(0, dp(8), 0, dp(8))
            isClickable = true
            isFocusable = true
        }
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }
        col.addView(TextView(activity).apply {
            text = title
            setTextColor(LightKeyboardUi.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
        })
        col.addView(TextView(activity).apply {
            text = subtitle
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = font
            setPadding(0, dp(2), 0, 0)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(12)
        })

        val toggle = LightToggleView(activity).apply {
            contentDescription = title
            onCheckedChanged = { checked ->
                if (!isRefreshing) {
                    onChanged(checked)
                }
            }
        }
        onCreated(toggle)
        row.setOnClickListener { toggle.performClick() }
        row.addView(toggle)
        return row
    }

    private fun buildSetupStepRow(
        font: Typeface,
        buttonText: String,
        onLabelCreated: (TextView) -> Unit,
        onButtonCreated: (Button) -> Unit,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(0, dp(4), 0, dp(4))
        }
        val labelTv = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(font, Typeface.BOLD)
        }
        onLabelCreated(labelTv)
        row.addView(labelTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(10)
        })

        val actionBtn = Button(activity).apply {
            text = buttonText
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(font, Typeface.BOLD)
            minHeight = dp(42)
            minimumHeight = dp(42)
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { onClick() }
        }
        onButtonCreated(actionBtn)
        row.addView(actionBtn)
        return row
    }

    private fun createModePill(label: String, font: Typeface, onClick: () -> Unit): Button {
        return Button(activity).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            minHeight = dp(48)
            minimumHeight = dp(48)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener { onClick() }
        }
    }

    private fun dividerParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
            topMargin = dp(4)
            bottomMargin = dp(4)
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

    private fun buildTouchCopyCard(font: Typeface): LinearLayout {
        val card = LightKeyboardUi.createGlassCard(activity, "CHẠM ĐỂ CHÉP (TRỢ NĂNG)")
        touchCopyStatusLabel = TextView(activity).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            setPadding(0, dp(6), 0, dp(4))
        }
        card.addView(touchCopyStatusLabel)

        card.addView(TextView(activity).apply {
            text = "Chạm trực tiếp vào bất kỳ chữ nào trên màn hình (kể cả app bảo mật) để chọn và quét sao chép im lặng, không đọc thành tiếng."
            setTextColor(LightKeyboardUi.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = font
            setLineSpacing(0f, 1.15f)
            setPadding(0, 0, 0, dp(10))
        })

        val actionRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        btnTouchCopySetup = Button(activity).apply {
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(font, Typeface.BOLD)
            minHeight = dp(44)
            minimumHeight = dp(44)
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener {
                TouchCopyAccessibilityService.openAccessibilitySettings(activity)
            }
        }
        btnTouchCopyStart = Button(activity).apply {
            text = "Chạm chọn ngay"
            isAllCaps = false
            setTextColor(Color.parseColor("#052E16"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(font, Typeface.BOLD)
            background = GboardStyle.stateRounded(
                Color.parseColor("#4ADE80"),
                Color.parseColor("#22C55E"),
                dp(14)
            )
            minHeight = dp(44)
            minimumHeight = dp(44)
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener {
                if (!TouchCopyAccessibilityService.startPickMode(activity)) {
                    refreshTouchCopyUi()
                }
            }
        }
        actionRow.addView(btnTouchCopySetup, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) })
        actionRow.addView(btnTouchCopyStart, LinearLayout.LayoutParams(0, dp(44), 1f))
        card.addView(actionRow, marginBottom(8))

        card.addView(LightKeyboardUi.createHairlineDivider(activity), dividerParams())

        card.addView(buildM3ToggleRow(
            title = "Nút nổi Chạm để chép",
            subtitle = "Hiện nút tròn nhỏ di chuyển được trên màn hình để quét chữ nhanh mọi lúc",
            font = font,
            onCreated = { touchCopyFloatingSwitch = it },
            onChanged = { checked ->
                KeyboardPrefs.setTouchCopyFloatingButtonEnabled(activity, checked)
                TouchCopyAccessibilityService.refreshFloatingBubble(activity)
                if (checked && !TouchCopyAccessibilityService.isServiceEnabled(activity)) {
                    TouchCopyAccessibilityService.openPermissionGuide(activity)
                }
            }
        ))
        return card
    }

    private fun refreshTouchCopyUi() {
        if (!::touchCopyStatusLabel.isInitialized) return
        val enabled = TouchCopyAccessibilityService.isServiceEnabled(activity)
        if (enabled) {
            touchCopyStatusLabel.text = "✓  Đã bật Trợ năng — Sẵn sàng chạm để chép"
            touchCopyStatusLabel.setTextColor(Color.parseColor("#4ADE80"))
            btnTouchCopySetup.text = "Cài đặt Trợ năng"
            btnTouchCopySetup.background = GboardStyle.stateRounded(
                Color.parseColor("#243049"),
                LightKeyboardUi.tilePressed,
                dp(14)
            )
            btnTouchCopySetup.setTextColor(LightKeyboardUi.textPrimary)
            btnTouchCopyStart.alpha = 1f
        } else {
            touchCopyStatusLabel.text = "Chưa bật dịch vụ Trợ năng 'LightKeyboard — Chạm để chép'"
            touchCopyStatusLabel.setTextColor(Color.parseColor("#FBBF24"))
            btnTouchCopySetup.text = "Bật Trợ năng ngay"
            btnTouchCopySetup.background = GboardStyle.stateRounded(
                LightKeyboardUi.blueActive,
                LightKeyboardUi.blueActivePressed,
                dp(14)
            )
            btnTouchCopySetup.setTextColor(Color.WHITE)
            btnTouchCopyStart.alpha = 0.65f
        }
        if (::touchCopyFloatingSwitch.isInitialized) {
            touchCopyFloatingSwitch.setChecked(KeyboardPrefs.isTouchCopyFloatingButtonEnabled(activity))
        }
    }

    private fun buildPopularSettingsCard(font: Typeface): LinearLayout {
        val outer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GboardStyle.rounded(
                Color.parseColor("#0A1B24"),
                dp(22),
                Color.parseColor("#1D3947"),
                dp(1)
            )
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        outer.addView(TextView(activity).apply {
            text = "Cài đặt phổ biến"
            setTextColor(Color.parseColor("#F1F5F9"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f)
            typeface = Typeface.create(font, Typeface.BOLD)
            setPadding(dp(2), 0, dp(2), dp(12))
        })

        val row1 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val (numCard, numBadge) = buildPopularToggleTile(
            title = "Hàng số bổ sung",
            type = PopularIllustrationType.NUMBER_ROW,
            font = font,
            contentDesc = "Hàng số bổ sung"
        ) {
            val next = !KeyboardPrefs.isShowNumberRow(activity)
            KeyboardPrefs.setShowNumberRow(activity, next)
            if (::numberRowSwitch.isInitialized) {
                isRefreshing = true
                numberRowSwitch.setChecked(next)
                isRefreshing = false
            }
            refreshPopularSettingsUi()
            updateSectionSummaries()
            onSharedPrefsChanged()
        }
        popularNumberCard = numCard
        popularNumberBadge = numBadge

        val (hintsCard, hintsBadge) = buildPopularToggleTile(
            title = "Các ký tự đặc biệt — @, #, *",
            type = PopularIllustrationType.KEY_HINTS,
            font = font,
            contentDesc = "Các ký tự đặc biệt — @, #, *"
        ) {
            val next = !KeyboardPrefs.isShowKeyHints(activity)
            KeyboardPrefs.setShowKeyHints(activity, next)
            if (::keyHintsSwitch.isInitialized) {
                isRefreshing = true
                keyHintsSwitch.setChecked(next)
                isRefreshing = false
            }
            refreshPopularSettingsUi()
            updateSectionSummaries()
            onSharedPrefsChanged()
        }
        popularHintsCard = hintsCard
        popularHintsBadge = hintsBadge

        row1.addView(numCard, LinearLayout.LayoutParams(0, dp(156), 1f).apply { marginEnd = dp(10) })
        row1.addView(hintsCard, LinearLayout.LayoutParams(0, dp(156), 1f))
        outer.addView(row1, marginBottom(10))

        val row2 = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }
        val (popupCard, popupBadge) = buildPopularToggleTile(
            title = "Cửa sổ bật lên khi nhấn phím",
            type = PopularIllustrationType.KEY_POPUP,
            font = font,
            contentDesc = "Cửa sổ bật lên khi nhấn phím"
        ) {
            val next = !KeyboardPrefs.isKeyPopupEnabled(activity)
            KeyboardPrefs.setKeyPopupEnabled(activity, next)
            if (::keyPopupSwitch.isInitialized) {
                isRefreshing = true
                keyPopupSwitch.setChecked(next)
                isRefreshing = false
            }
            refreshPopularSettingsUi()
            updateSectionSummaries()
            onSharedPrefsChanged()
        }
        popularPopupCard = popupCard
        popularPopupBadge = popupBadge

        row2.addView(popupCard, LinearLayout.LayoutParams(0, dp(156), 1f).apply { marginEnd = dp(10) })
        row2.addView(View(activity), LinearLayout.LayoutParams(0, dp(156), 1f))
        outer.addView(row2)
        return outer
    }

    private fun buildPopularToggleTile(
        title: String,
        type: PopularIllustrationType,
        font: Typeface,
        contentDesc: String,
        onClick: () -> Unit
    ): Pair<LinearLayout, PopularCheckBadge> {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            contentDescription = contentDesc
            isClickable = true
            isFocusable = true
            setPadding(dp(11), dp(10), dp(11), dp(11))
            setOnClickListener { onClick() }
        }
        val illustrationFrame = FrameLayout(activity)
        illustrationFrame.addView(
            PopularIllustrationView(activity, type),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        val badge = PopularCheckBadge(activity)
        illustrationFrame.addView(
            badge,
            FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(2)
                marginEnd = dp(2)
            }
        )
        card.addView(illustrationFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            bottomMargin = dp(8)
        })
        card.addView(TextView(activity).apply {
            text = title
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = font
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.08f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return card to badge
    }

    private fun refreshPopularSettingsUi() {
        if (!::popularNumberCard.isInitialized) return
        applyPopularTileState(popularNumberCard, popularNumberBadge, KeyboardPrefs.isShowNumberRow(activity))
        applyPopularTileState(popularHintsCard, popularHintsBadge, KeyboardPrefs.isShowKeyHints(activity))
        applyPopularTileState(popularPopupCard, popularPopupBadge, KeyboardPrefs.isKeyPopupEnabled(activity))
    }

    private fun applyPopularTileState(card: LinearLayout, badge: PopularCheckBadge, active: Boolean) {
        val bgColor = if (active) Color.parseColor("#0D3342") else Color.parseColor("#0C2530")
        val borderColor = if (active) Color.parseColor("#7DD3FC") else Color.parseColor("#1D4353")
        val borderWidth = if (active) dp(2) else dp(1)
        card.background = GboardStyle.stateRounded(
            bgColor,
            Color.parseColor("#164659"),
            dp(18),
            borderColor,
            borderWidth
        )
        badge.setChecked(active)
    }

    private enum class PopularIllustrationType {
        NUMBER_ROW,
        KEY_HINTS,
        KEY_POPUP
    }

    private inner class PopularCheckBadge(context: Context) : View(context) {
        private var checked = false
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(1.5f)
            color = Color.parseColor("#7DD3FC")
        }
        private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2.1f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.parseColor("#062938")
        }
        private val tickPath = Path()

        private fun dp(v: Float): Float = v * resources.displayMetrics.density

        fun setChecked(isChecked: Boolean) {
            if (checked != isChecked) {
                checked = isChecked
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = (minOf(width, height) / 2f) - dp(1.5f)
            if (checked) {
                fillPaint.color = Color.parseColor("#7DD3FC")
                canvas.drawCircle(cx, cy, r, fillPaint)
                tickPath.reset()
                tickPath.moveTo(cx - r * 0.42f, cy + r * 0.04f)
                tickPath.lineTo(cx - r * 0.10f, cy + r * 0.36f)
                tickPath.lineTo(cx + r * 0.44f, cy - r * 0.28f)
                canvas.drawPath(tickPath, tickPaint)
            } else {
                fillPaint.color = Color.parseColor("#071C24")
                canvas.drawCircle(cx, cy, r, fillPaint)
                canvas.drawCircle(cx, cy, r, strokePaint)
            }
        }
    }

    private inner class PopularIllustrationView(
        context: Context,
        private val type: PopularIllustrationType
    ) : View(context) {
        private val rect = RectF()
        private val path = Path()
        private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2B2F34") }
        private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#474B50") }
        private val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1F2327") }
        private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(1f)
            color = Color.parseColor("#5B636D")
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F1F5F9")
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        private val handPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#CBD5E1") }

        private fun dp(v: Float): Float = v * resources.displayMetrics.density

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val boardTop = h * 0.14f
            val boardLeft = dp(2f)
            val boardRight = w - dp(2f)
            val boardBottom = h - dp(2f)
            rect.set(boardLeft, boardTop, boardRight, boardBottom)
            canvas.drawRoundRect(rect, dp(7f), dp(7f), basePaint)

            // Mini top toolbar circle + pill
            val pillTop = boardTop + dp(6f)
            val pillH = dp(7f)
            canvas.drawCircle(boardLeft + dp(11f), pillTop + pillH / 2f, dp(4f), keyPaint)
            rect.set(boardLeft + dp(20f), pillTop, boardRight - dp(24f), pillTop + pillH)
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, keyPaint)

            // 3 rows of mini keyboard caps
            val gridTop = pillTop + pillH + dp(7f)
            val cols = 7
            val gapX = dp(4f)
            val gapY = dp(4f)
            val usableW = (boardRight - boardLeft) - dp(14f) - gapX * (cols - 1)
            val capW = (usableW / cols).coerceAtLeast(dp(4f))
            val capH = ((boardBottom - gridTop - dp(6f) - gapY * 2) / 3f).coerceAtLeast(dp(5f))
            val startX = boardLeft + dp(7f)
            for (r in 0 until 3) {
                val top = gridTop + r * (capH + gapY)
                for (c in 0 until cols) {
                    val left = startX + c * (capW + gapX)
                    rect.set(left, top, left + capW, top + capH)
                    canvas.drawRoundRect(rect, dp(2.2f), dp(2.2f), keyPaint)
                }
            }

            when (type) {
                PopularIllustrationType.NUMBER_ROW -> {
                    val stripTop = gridTop - dp(5f)
                    val stripBottom = stripTop + dp(19f)
                    rect.set(boardLeft - dp(1f), stripTop, boardRight + dp(1f), stripBottom)
                    canvas.drawRoundRect(rect, dp(5f), dp(5f), accentBarPaint)
                    canvas.drawRoundRect(rect, dp(5f), dp(5f), badgeStrokePaint)
                    textPaint.textSize = dp(10.5f)
                    textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    val nums = arrayOf("1", "2", "3", "4", "5", "6")
                    val step = (rect.width() - dp(12f)) / nums.size
                    val baseY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
                    nums.forEachIndexed { idx, s ->
                        canvas.drawText(s, rect.left + dp(6f) + step * (idx + 0.5f), baseY, textPaint)
                    }
                }
                PopularIllustrationType.KEY_HINTS -> {
                    val boxSize = minOf(w * 0.34f, h * 0.46f)
                    val left = w * 0.30f
                    val top = boardTop + (boardBottom - boardTop - boxSize) * 0.44f
                    rect.set(left, top, left + boxSize, top + boxSize)
                    canvas.drawRoundRect(rect, dp(5f), dp(5f), accentBarPaint)
                    canvas.drawRoundRect(rect, dp(5f), dp(5f), badgeStrokePaint)

                    textPaint.textSize = boxSize * 0.54f
                    textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    canvas.drawText("a", rect.centerX() - boxSize * 0.12f, rect.bottom - boxSize * 0.22f, textPaint)

                    textPaint.textSize = boxSize * 0.28f
                    textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    canvas.drawText("%", rect.right - boxSize * 0.24f, rect.top + boxSize * 0.34f, textPaint)
                }
                PopularIllustrationType.KEY_POPUP -> {
                    val boxW = dp(34f)
                    val boxH = dp(36f)
                    val left = w * 0.36f
                    val top = dp(2f)
                    rect.set(left, top, left + boxW, top + boxH)
                    canvas.drawRoundRect(rect, dp(7f), dp(7f), accentBarPaint)
                    canvas.drawRoundRect(rect, dp(7f), dp(7f), badgeStrokePaint)

                    // Small bottom pointer triangle
                    path.reset()
                    path.moveTo(rect.centerX() - dp(5f), rect.bottom - dp(0.5f))
                    path.lineTo(rect.centerX() + dp(5f), rect.bottom - dp(0.5f))
                    path.lineTo(rect.centerX(), rect.bottom + dp(6f))
                    path.close()
                    canvas.drawPath(path, accentBarPaint)

                    textPaint.textSize = dp(18f)
                    textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    val ty = rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
                    canvas.drawText("B", rect.centerX(), ty, textPaint)

                    // Simple stylized hand tapping below popup
                    val hx = rect.centerX() + dp(3f)
                    val hy = rect.bottom + dp(8f)
                    rect.set(hx - dp(2.5f), hy, hx + dp(2.5f), hy + dp(12f))
                    canvas.drawRoundRect(rect, dp(2.5f), dp(2.5f), handPaint)
                    rect.set(hx - dp(7f), hy + dp(6f), hx + dp(9f), hy + dp(17f))
                    canvas.drawRoundRect(rect, dp(5f), dp(5f), handPaint)
                }
            }
        }
    }
}
