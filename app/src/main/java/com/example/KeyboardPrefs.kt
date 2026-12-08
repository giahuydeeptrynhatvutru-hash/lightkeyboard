package com.example

import android.content.Context
import android.content.SharedPreferences

object KeyboardPrefs {
    const val PREFS_NAME = "telex_ai_prefs"
    const val KEY_API_KEY = "gemini_api_key"
    const val KEY_CLIPBOARD_ITEMS = "clipboard_items"
    const val KEY_HEIGHT_DP = "keyboard_key_height_dp"
    const val KEY_SHOW_NUMBER_ROW = "show_number_row"
    const val KEY_TRANSLATE_SRC = "translate_src_lang"
    const val KEY_TRANSLATE_DST = "translate_dst_lang"
    const val KEY_LAST_CRASH = "last_crash_trace"

    const val KEY_AI_HEIGHT_DP = "ai_panel_height_dp"
    const val KEY_THEME_PRESET = "theme_preset_id"
    const val KEY_CUSTOM_BG_COLOR = "custom_bg_color"
    const val KEY_CUSTOM_KEY_COLOR = "custom_key_color"
    const val KEY_CUSTOM_ACCENT_COLOR = "custom_accent_color"
    const val KEY_KEY_ALPHA_PCT = "custom_key_alpha_pct"
    const val KEY_BG_IMAGE_VERSION = "bg_image_version"
    const val KEY_RECENT_EMOJIS = "recent_emojis"
    const val KEY_NOTEBOOK_MODE = "ai_notebook_mode"
    const val KEY_VIETNAMESE_ENABLED = "vietnamese_enabled_default"
    const val KEY_TOOLBAR_ITEMS = "toolbar_pinned_items"
    const val KEY_RIGHT_PIN_ITEM = "toolbar_right_quick_pin_item"
    const val KEY_HUB_ORDER = "hub_feature_order"

    // Typing intelligence & gesture toggles
    const val KEY_AUTO_CAPITALIZE = "typing_auto_capitalize"
    const val KEY_NEXT_WORD_SUGGESTIONS = "typing_next_word_suggestions"
    const val KEY_EMOJI_SUGGESTIONS = "typing_emoji_suggestions"
    const val KEY_DEDICATED_EMOJI_KEY = "keyboard_dedicated_emoji_key"
    const val KEY_SPACE_CURSOR_CONTROL = "keyboard_space_cursor_control"
    const val KEY_SWIPE_DELETE = "keyboard_swipe_delete"
    const val KEY_KEY_POPUP_ENABLED = "keyboard_key_popup_enabled"
    const val KEY_SHOW_KEY_HINTS = "keyboard_show_key_hints"

    // Layout mode & persistent pin
    const val KEY_KEYBOARD_MODE = "keyboard_layout_mode"
    const val KEY_ONE_HANDED_SIDE = "keyboard_one_handed_side"
    const val KEY_KEYBOARD_PINNED = "keyboard_pinned_on_screen"
    const val MODE_STANDARD = "standard"
    const val MODE_FLOATING = "floating"
    const val MODE_SPLIT = "split"
    const val MODE_ONE_HANDED = "one_handed"

    // Key typography, shape, sound & vibration
    const val KEY_FONT_FAMILY = "keyboard_font_family"
    const val KEY_FONT_SIZE_SP = "keyboard_font_size_sp"
    const val KEY_CORNER_RADIUS_DP = "keyboard_corner_radius_dp"
    const val KEY_SOUND_ENABLED = "keyboard_sound_enabled"
    const val KEY_SOUND_VOLUME_PCT = "keyboard_sound_volume_pct"
    const val KEY_SOUND_PRESET = "keyboard_sound_preset"
    const val KEY_CUSTOM_SOUND_NAME = "keyboard_custom_sound_name"
    const val KEY_SOUND_VERSION = "keyboard_sound_version"
    const val KEY_HAPTIC_ENABLED = "keyboard_haptic_enabled"
    const val KEY_HAPTIC_STRENGTH_PCT = "keyboard_haptic_strength_pct"
    const val KEY_HAPTIC_DURATION_MS = "keyboard_haptic_duration_ms"
    const val KEY_ACTIVE_CUSTOM_THEME_ID = "active_custom_theme_id"
    const val KEY_KEY_BORDERS_ENABLED = "keyboard_key_borders_enabled"
    const val KEY_BG_BRIGHTNESS_PCT = "keyboard_bg_brightness_pct"

    const val DEFAULT_SOUND_VOLUME_PCT = 80
    const val MIN_HAPTIC_DURATION_MS = 5
    const val DEFAULT_HAPTIC_DURATION_MS = 22
    const val MAX_HAPTIC_DURATION_MS = 100

    const val MIN_KEY_HEIGHT_DP = 36
    const val DEFAULT_KEY_HEIGHT_DP = 48
    const val MAX_KEY_HEIGHT_DP = 64

    const val MIN_FONT_SIZE_SP = 14
    const val DEFAULT_FONT_SIZE_SP = 19
    const val MAX_FONT_SIZE_SP = 24

    const val MIN_CORNER_RADIUS_DP = 4
    const val DEFAULT_CORNER_RADIUS_DP = 8
    const val MAX_CORNER_RADIUS_DP = 18

    const val KEY_GEMINI_MODEL = "gemini_selected_model"
    const val KEY_AI_CUSTOM_INSTRUCTIONS = "gemini_custom_instructions"

    const val MIN_AI_HEIGHT_DP = 104
    const val DEFAULT_AI_HEIGHT_DP = 156
    const val MAX_AI_HEIGHT_DP = 280

    const val KEY_BROWSER_HEIGHT_DP = "browser_panel_height_dp"
    const val MIN_BROWSER_HEIGHT_DP = 170
    const val DEFAULT_BROWSER_HEIGHT_DP = 250
    const val MAX_BROWSER_HEIGHT_DP = 460

    val GEMINI_MODEL_OPTIONS: List<Pair<String, String>> = listOf(
        "gemini-3.5-flash" to "Gemini 3.5 Flash",
        "gemini-3.8-flash" to "Gemini 3.8 Flash",
        "gemini-3.5-flash-lite" to "Gemini 3.5 Flash-Lite"
    )
    const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash"

    const val KEY_KEYBOARD_BOTTOM_OFFSET_DP = "keyboard_bottom_offset_dp"
    const val KEY_KEYBOARD_LEFT_INSET_DP = "keyboard_left_inset_dp"
    const val KEY_KEYBOARD_RIGHT_INSET_DP = "keyboard_right_inset_dp"
    const val KEY_TOUCH_COPY_FLOATING_BUTTON = "touch_copy_floating_button"
    const val MAX_BOTTOM_OFFSET_DP = 120
    const val MAX_SIDE_INSET_DP = 88

    val DEFAULT_TOOLBAR_ITEMS = listOf("emoji", "clipboard", "ai", "translate")
    val VALID_FEATURE_IDS = setOf(
        "resize",
        "mode",
        "pin_keyboard",
        "vi_en",
        "number_row",
        "emoji",
        "clipboard",
        "touch_copy",
        "text_edit",
        "translate",
        "ai",
        "notebook",
        "browser",
        "theme",
        "font",
        "font_size",
        "sound_haptic",
        "settings"
    )
    val DEFAULT_HUB_ORDER = listOf(
        "theme",
        "font",
        "clipboard",
        "touch_copy",
        "text_edit",
        "mode",
        "pin_keyboard",
        "vi_en",
        "number_row",
        "sound_haptic",
        "emoji",
        "resize",
        "font_size",
        "translate",
        "ai",
        "notebook",
        "browser",
        "settings"
    )
    val VALID_HUB_IDS = DEFAULT_HUB_ORDER.toSet()
    const val MAX_TOOLBAR_ITEMS = 5

    @Volatile
    private var crashHandlerInstalled = false

    fun prefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun installCrashLogger(context: Context) {
        if (crashHandlerInstalled) return
        synchronized(this) {
            if (crashHandlerInstalled) return
            val appContext = context.applicationContext
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val stack = android.util.Log.getStackTraceString(throwable)
                    prefs(appContext).edit()
                        .putString(KEY_LAST_CRASH, stack.take(3000))
                        .commit()
                } catch (_: Throwable) {
                }
                previous?.uncaughtException(thread, throwable)
            }
            crashHandlerInstalled = true
        }
    }

    fun getLastCrash(context: Context): String = prefs(context).getString(KEY_LAST_CRASH, "") ?: ""

    fun clearLastCrash(context: Context) {
        prefs(context).edit().remove(KEY_LAST_CRASH).apply()
    }

    fun getKeyHeightDp(context: Context): Int {
        return prefs(context).getInt(KEY_HEIGHT_DP, DEFAULT_KEY_HEIGHT_DP)
            .coerceIn(MIN_KEY_HEIGHT_DP, MAX_KEY_HEIGHT_DP)
    }

    fun setKeyHeightDp(context: Context, dp: Int) {
        prefs(context).edit()
            .putInt(KEY_HEIGHT_DP, dp.coerceIn(MIN_KEY_HEIGHT_DP, MAX_KEY_HEIGHT_DP))
            .apply()
    }

    fun getKeyboardBottomOffsetDp(context: Context): Int {
        return prefs(context).getInt(KEY_KEYBOARD_BOTTOM_OFFSET_DP, 0)
            .coerceIn(0, MAX_BOTTOM_OFFSET_DP)
    }

    fun setKeyboardBottomOffsetDp(context: Context, dp: Int) {
        prefs(context).edit()
            .putInt(KEY_KEYBOARD_BOTTOM_OFFSET_DP, dp.coerceIn(0, MAX_BOTTOM_OFFSET_DP))
            .apply()
    }

    fun getKeyboardLeftInsetDp(context: Context): Int {
        return prefs(context).getInt(KEY_KEYBOARD_LEFT_INSET_DP, 0)
            .coerceIn(0, MAX_SIDE_INSET_DP)
    }

    fun setKeyboardLeftInsetDp(context: Context, dp: Int) {
        prefs(context).edit()
            .putInt(KEY_KEYBOARD_LEFT_INSET_DP, dp.coerceIn(0, MAX_SIDE_INSET_DP))
            .apply()
    }

    fun getKeyboardRightInsetDp(context: Context): Int {
        return prefs(context).getInt(KEY_KEYBOARD_RIGHT_INSET_DP, 0)
            .coerceIn(0, MAX_SIDE_INSET_DP)
    }

    fun setKeyboardRightInsetDp(context: Context, dp: Int) {
        prefs(context).edit()
            .putInt(KEY_KEYBOARD_RIGHT_INSET_DP, dp.coerceIn(0, MAX_SIDE_INSET_DP))
            .apply()
    }

    fun resetKeyboardGeometry(context: Context) {
        prefs(context).edit()
            .putInt(KEY_HEIGHT_DP, DEFAULT_KEY_HEIGHT_DP)
            .putInt(KEY_KEYBOARD_BOTTOM_OFFSET_DP, 0)
            .putInt(KEY_KEYBOARD_LEFT_INSET_DP, 0)
            .putInt(KEY_KEYBOARD_RIGHT_INSET_DP, 0)
            .apply()
    }

    fun maxSafeAiHeightDp(context: Context): Int {
        val dm = context.resources.displayMetrics
        val density = dm.density.coerceAtLeast(1f)
        val screenHeightDp = (dm.heightPixels / density).toInt()
        if (screenHeightDp <= 0) return MAX_AI_HEIGHT_DP
        // Never allow dragging chat body tall enough to cover the whole screen / host app
        val screenCapped = (screenHeightDp * 0.38f).toInt()
        return screenCapped.coerceIn(MIN_AI_HEIGHT_DP + 24, MAX_AI_HEIGHT_DP)
    }

    fun getAiHeightDp(context: Context): Int {
        return prefs(context).getInt(KEY_AI_HEIGHT_DP, DEFAULT_AI_HEIGHT_DP)
            .coerceIn(MIN_AI_HEIGHT_DP, maxSafeAiHeightDp(context))
    }

    fun setAiHeightDp(context: Context, dp: Int) {
        prefs(context).edit()
            .putInt(KEY_AI_HEIGHT_DP, dp.coerceIn(MIN_AI_HEIGHT_DP, maxSafeAiHeightDp(context)))
            .apply()
    }

    fun maxSafeBrowserHeightDp(context: Context): Int {
        val dm = context.resources.displayMetrics
        val density = dm.density.coerceAtLeast(1f)
        val screenHeightDp = (dm.heightPixels / density).toInt()
        if (screenHeightDp <= 0) return MAX_BROWSER_HEIGHT_DP
        val screenCapped = (screenHeightDp * 0.54f).toInt()
        return screenCapped.coerceIn(MIN_BROWSER_HEIGHT_DP + 40, MAX_BROWSER_HEIGHT_DP)
    }

    fun getBrowserHeightDp(context: Context): Int {
        return prefs(context).getInt(KEY_BROWSER_HEIGHT_DP, DEFAULT_BROWSER_HEIGHT_DP)
            .coerceIn(MIN_BROWSER_HEIGHT_DP, maxSafeBrowserHeightDp(context))
    }

    fun setBrowserHeightDp(context: Context, dp: Int) {
        prefs(context).edit()
            .putInt(KEY_BROWSER_HEIGHT_DP, dp.coerceIn(MIN_BROWSER_HEIGHT_DP, maxSafeBrowserHeightDp(context)))
            .apply()
    }

    fun isShowNumberRow(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_NUMBER_ROW, false)
    fun setShowNumberRow(context: Context, show: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_NUMBER_ROW, show).apply()
    }

    fun getApiKey(context: Context): String = prefs(context).getString(KEY_API_KEY, "")?.trim() ?: ""
    fun setApiKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY_API_KEY, key.trim()).apply()
    }

    fun getGeminiModel(context: Context): String {
        val saved = prefs(context).getString(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL)?.trim().orEmpty()
        val validIds = GEMINI_MODEL_OPTIONS.map { it.first }
        return if (saved in validIds) saved else DEFAULT_GEMINI_MODEL
    }

    fun setGeminiModel(context: Context, modelId: String) {
        val validIds = GEMINI_MODEL_OPTIONS.map { it.first }
        val clean = if (modelId in validIds) modelId else DEFAULT_GEMINI_MODEL
        prefs(context).edit().putString(KEY_GEMINI_MODEL, clean).apply()
    }

    fun getGeminiModelLabel(modelId: String): String {
        return GEMINI_MODEL_OPTIONS.firstOrNull { it.first == modelId }?.second ?: modelId
    }

    fun getAiCustomInstructions(context: Context): String {
        return prefs(context).getString(KEY_AI_CUSTOM_INSTRUCTIONS, "")?.trim() ?: ""
    }

    fun setAiCustomInstructions(context: Context, instructions: String) {
        prefs(context).edit().putString(KEY_AI_CUSTOM_INSTRUCTIONS, instructions.trim()).apply()
    }

    fun getThemePresetId(context: Context): String = prefs(context).getString(KEY_THEME_PRESET, "gboard_dark") ?: "gboard_dark"

    fun setThemePresetId(context: Context, presetId: String) {
        prefs(context).edit()
            .putString(KEY_THEME_PRESET, presetId)
            .putInt(KEY_CUSTOM_BG_COLOR, 0)
            .putInt(KEY_CUSTOM_KEY_COLOR, 0)
            .putInt(KEY_CUSTOM_ACCENT_COLOR, 0)
            .putString(KEY_ACTIVE_CUSTOM_THEME_ID, "")
            .apply()
    }

    fun getCustomBgColor(context: Context): Int = prefs(context).getInt(KEY_CUSTOM_BG_COLOR, 0)
    fun setCustomBgColor(context: Context, color: Int) {
        prefs(context).edit().putInt(KEY_CUSTOM_BG_COLOR, color).putString(KEY_ACTIVE_CUSTOM_THEME_ID, "").apply()
    }

    fun getCustomKeyColor(context: Context): Int = prefs(context).getInt(KEY_CUSTOM_KEY_COLOR, 0)
    fun setCustomKeyColor(context: Context, color: Int) {
        prefs(context).edit().putInt(KEY_CUSTOM_KEY_COLOR, color).putString(KEY_ACTIVE_CUSTOM_THEME_ID, "").apply()
    }

    fun getCustomAccentColor(context: Context): Int = prefs(context).getInt(KEY_CUSTOM_ACCENT_COLOR, 0)
    fun setCustomAccentColor(context: Context, color: Int) {
        prefs(context).edit().putInt(KEY_CUSTOM_ACCENT_COLOR, color).putString(KEY_ACTIVE_CUSTOM_THEME_ID, "").apply()
    }

    fun getKeyAlphaPct(context: Context): Int = prefs(context).getInt(KEY_KEY_ALPHA_PCT, 85).coerceIn(35, 100)
    fun setKeyAlphaPct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_KEY_ALPHA_PCT, pct.coerceIn(35, 100)).apply()
    }

    fun getBgImageVersion(context: Context): Long = prefs(context).getLong(KEY_BG_IMAGE_VERSION, 0L)
    fun bumpBgImageVersion(context: Context) {
        prefs(context).edit().putLong(KEY_BG_IMAGE_VERSION, System.currentTimeMillis()).apply()
    }

    fun getKeyFontFamily(context: Context): String = prefs(context).getString(KEY_FONT_FAMILY, "system") ?: "system"
    fun setKeyFontFamily(context: Context, fontId: String) {
        prefs(context).edit().putString(KEY_FONT_FAMILY, fontId).apply()
    }

    fun getKeyFontSizeSp(context: Context): Int {
        return prefs(context).getInt(KEY_FONT_SIZE_SP, DEFAULT_FONT_SIZE_SP)
            .coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)
    }

    fun setKeyFontSizeSp(context: Context, sp: Int) {
        prefs(context).edit()
            .putInt(KEY_FONT_SIZE_SP, sp.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP))
            .apply()
    }

    fun getKeyCornerRadiusDp(context: Context): Int {
        return prefs(context).getInt(KEY_CORNER_RADIUS_DP, DEFAULT_CORNER_RADIUS_DP)
            .coerceIn(MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP)
    }

    fun setKeyCornerRadiusDp(context: Context, dpVal: Int) {
        prefs(context).edit()
            .putInt(KEY_CORNER_RADIUS_DP, dpVal.coerceIn(MIN_CORNER_RADIUS_DP, MAX_CORNER_RADIUS_DP))
            .apply()
    }

    fun isAutoCapitalize(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_CAPITALIZE, true)
    fun setAutoCapitalize(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CAPITALIZE, enabled).apply()
    }

    fun isNextWordSuggestions(context: Context): Boolean = prefs(context).getBoolean(KEY_NEXT_WORD_SUGGESTIONS, true)
    fun setNextWordSuggestions(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_NEXT_WORD_SUGGESTIONS, enabled).apply()
    }

    fun isEmojiSuggestions(context: Context): Boolean = prefs(context).getBoolean(KEY_EMOJI_SUGGESTIONS, true)
    fun setEmojiSuggestions(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_EMOJI_SUGGESTIONS, enabled).apply()
    }

    fun isDedicatedEmojiKey(context: Context): Boolean = prefs(context).getBoolean(KEY_DEDICATED_EMOJI_KEY, false)
    fun setDedicatedEmojiKey(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DEDICATED_EMOJI_KEY, enabled).apply()
    }

    fun isSpaceCursorControl(context: Context): Boolean = prefs(context).getBoolean(KEY_SPACE_CURSOR_CONTROL, true)
    fun setSpaceCursorControl(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SPACE_CURSOR_CONTROL, enabled).apply()
    }

    fun isSwipeDeleteEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SWIPE_DELETE, true)
    fun setSwipeDeleteEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SWIPE_DELETE, enabled).apply()
    }

    fun isKeyPopupEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_KEY_POPUP_ENABLED, true)
    fun setKeyPopupEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEY_POPUP_ENABLED, enabled).apply()
    }

    fun isShowKeyHints(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_KEY_HINTS, true)
    fun setShowKeyHints(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_KEY_HINTS, enabled).apply()
    }

    fun getKeyboardMode(context: Context): String {
        val raw = prefs(context).getString(KEY_KEYBOARD_MODE, MODE_STANDARD) ?: MODE_STANDARD
        return when (raw) {
            MODE_FLOATING, MODE_SPLIT, MODE_ONE_HANDED -> raw
            else -> MODE_STANDARD
        }
    }

    fun setKeyboardMode(context: Context, mode: String) {
        val clean = when (mode) {
            MODE_FLOATING, MODE_SPLIT, MODE_ONE_HANDED -> mode
            else -> MODE_STANDARD
        }
        prefs(context).edit().putString(KEY_KEYBOARD_MODE, clean).apply()
    }

    fun getOneHandedSide(context: Context): String {
        return if (prefs(context).getString(KEY_ONE_HANDED_SIDE, "right") == "left") "left" else "right"
    }

    fun setOneHandedSide(context: Context, side: String) {
        prefs(context).edit().putString(KEY_ONE_HANDED_SIDE, if (side == "left") "left" else "right").apply()
    }

    fun isKeyboardPinned(context: Context): Boolean = prefs(context).getBoolean(KEY_KEYBOARD_PINNED, false)
    fun setKeyboardPinned(context: Context, pinned: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEYBOARD_PINNED, pinned).apply()
    }

    fun isTouchCopyFloatingButtonEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TOUCH_COPY_FLOATING_BUTTON, false)

    fun setTouchCopyFloatingButtonEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_TOUCH_COPY_FLOATING_BUTTON, enabled).apply()
    }

    fun isSoundEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SOUND_ENABLED, true)
    fun setSoundEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply()
    }

    fun getSoundVolumePct(context: Context): Int {
        return prefs(context).getInt(KEY_SOUND_VOLUME_PCT, DEFAULT_SOUND_VOLUME_PCT).coerceIn(0, 100)
    }

    fun setSoundVolumePct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_SOUND_VOLUME_PCT, pct.coerceIn(0, 100)).apply()
    }

    fun getSoundPreset(context: Context): String = prefs(context).getString(KEY_SOUND_PRESET, "soft") ?: "soft"
    fun setSoundPreset(context: Context, preset: String) {
        prefs(context).edit().putString(KEY_SOUND_PRESET, preset).apply()
    }

    fun getCustomSoundName(context: Context): String = prefs(context).getString(KEY_CUSTOM_SOUND_NAME, "") ?: ""
    fun setCustomSoundName(context: Context, name: String) {
        prefs(context).edit().putString(KEY_CUSTOM_SOUND_NAME, name).apply()
    }

    fun getSoundVersion(context: Context): Long = prefs(context).getLong(KEY_SOUND_VERSION, 0L)
    fun bumpSoundVersion(context: Context) {
        prefs(context).edit().putLong(KEY_SOUND_VERSION, System.currentTimeMillis()).apply()
    }

    fun isHapticEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_HAPTIC_ENABLED, true)
    fun setHapticEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HAPTIC_ENABLED, enabled).apply()
    }

    fun getHapticDurationMs(context: Context): Int {
        val sp = prefs(context)
        if (sp.contains(KEY_HAPTIC_DURATION_MS)) {
            return sp.getInt(KEY_HAPTIC_DURATION_MS, DEFAULT_HAPTIC_DURATION_MS)
                .coerceIn(MIN_HAPTIC_DURATION_MS, MAX_HAPTIC_DURATION_MS)
        }
        return DEFAULT_HAPTIC_DURATION_MS
    }

    fun setHapticDurationMs(context: Context, durationMs: Int) {
        val clamped = durationMs.coerceIn(MIN_HAPTIC_DURATION_MS, MAX_HAPTIC_DURATION_MS)
        val pct = (((clamped - MIN_HAPTIC_DURATION_MS).toFloat() /
            (MAX_HAPTIC_DURATION_MS - MIN_HAPTIC_DURATION_MS).toFloat()) * 90f + 10f).toInt().coerceIn(10, 100)
        prefs(context).edit()
            .putInt(KEY_HAPTIC_DURATION_MS, clamped)
            .putInt(KEY_HAPTIC_STRENGTH_PCT, pct)
            .apply()
    }

    fun getHapticStrengthPct(context: Context): Int = prefs(context).getInt(KEY_HAPTIC_STRENGTH_PCT, 55).coerceIn(10, 100)
    fun setHapticStrengthPct(context: Context, pct: Int) {
        val clampedPct = pct.coerceIn(10, 100)
        val ms = (MIN_HAPTIC_DURATION_MS +
            ((clampedPct - 10) / 90f) * (MAX_HAPTIC_DURATION_MS - MIN_HAPTIC_DURATION_MS)).toInt()
            .coerceIn(MIN_HAPTIC_DURATION_MS, MAX_HAPTIC_DURATION_MS)
        prefs(context).edit()
            .putInt(KEY_HAPTIC_STRENGTH_PCT, clampedPct)
            .putInt(KEY_HAPTIC_DURATION_MS, ms)
            .apply()
    }

    fun getActiveCustomThemeId(context: Context): String = prefs(context).getString(KEY_ACTIVE_CUSTOM_THEME_ID, "") ?: ""
    fun setActiveCustomThemeId(context: Context, id: String) {
        prefs(context).edit().putString(KEY_ACTIVE_CUSTOM_THEME_ID, id).apply()
    }

    fun isKeyBordersEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_KEY_BORDERS_ENABLED, true)
    fun setKeyBordersEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEY_BORDERS_ENABLED, enabled).apply()
    }

    fun getBgBrightnessPct(context: Context): Int = prefs(context).getInt(KEY_BG_BRIGHTNESS_PCT, 65).coerceIn(20, 100)
    fun setBgBrightnessPct(context: Context, pct: Int) {
        prefs(context).edit().putInt(KEY_BG_BRIGHTNESS_PCT, pct.coerceIn(20, 100)).apply()
    }

    fun getThemeSignature(context: Context): String {
        return listOf(
            getThemePresetId(context),
            getCustomBgColor(context),
            getCustomKeyColor(context),
            getCustomAccentColor(context),
            getKeyAlphaPct(context),
            getBgBrightnessPct(context),
            isKeyBordersEnabled(context),
            getBgImageVersion(context),
            getKeyFontFamily(context),
            getKeyFontSizeSp(context),
            getKeyCornerRadiusDp(context),
            isDedicatedEmojiKey(context),
            isShowKeyHints(context),
            getKeyboardMode(context),
            getOneHandedSide(context)
        ).joinToString("|")
    }

    fun getRecentEmojis(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_RECENT_EMOJIS, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split("\u001F").filter { it.isNotEmpty() }
    }

    fun recordRecentEmoji(context: Context, emoji: String) {
        val list = getRecentEmojis(context).toMutableList()
        list.remove(emoji)
        list.add(0, emoji)
        val trimmed = list.take(24)
        prefs(context).edit()
            .putString(KEY_RECENT_EMOJIS, trimmed.joinToString("\u001F"))
            .apply()
    }

    fun isNotebookMode(context: Context): Boolean = prefs(context).getBoolean(KEY_NOTEBOOK_MODE, true)
    fun setNotebookMode(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_NOTEBOOK_MODE, enabled).apply()
    }

    fun isVietnameseEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_VIETNAMESE_ENABLED, true)
    fun setVietnameseEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_VIETNAMESE_ENABLED, enabled).apply()
    }

    fun getToolbarItems(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_TOOLBAR_ITEMS, null) ?: return DEFAULT_TOOLBAR_ITEMS
        val parsed = raw.split(",").map { it.trim() }.filter { it in VALID_FEATURE_IDS }.distinct().take(MAX_TOOLBAR_ITEMS)
        return if (parsed.isEmpty()) emptyList() else parsed
    }

    fun setToolbarItems(context: Context, ids: List<String>) {
        val clean = ids.filter { it in VALID_FEATURE_IDS }.distinct().take(MAX_TOOLBAR_ITEMS)
        prefs(context).edit().putString(KEY_TOOLBAR_ITEMS, clean.joinToString(",")).apply()
    }

    fun getRightQuickPinItem(context: Context): String {
        val saved = prefs(context).getString(KEY_RIGHT_PIN_ITEM, "")?.trim() ?: ""
        return if (saved in VALID_FEATURE_IDS) saved else ""
    }

    fun setRightQuickPinItem(context: Context, id: String) {
        val clean = id.trim()
        val stored = if (clean in VALID_FEATURE_IDS) clean else ""
        prefs(context).edit().putString(KEY_RIGHT_PIN_ITEM, stored).apply()
    }

    fun getHubOrder(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_HUB_ORDER, null) ?: return DEFAULT_HUB_ORDER
        val parsed = raw.split(",")
            .map { it.trim() }
            .filter { it in VALID_HUB_IDS }
            .distinct()
            .toMutableList()
        for (defaultId in DEFAULT_HUB_ORDER) {
            if (defaultId !in parsed) {
                parsed.add(defaultId)
            }
        }
        return parsed
    }

    fun setHubOrder(context: Context, ids: List<String>) {
        val clean = ids.filter { it in VALID_HUB_IDS }.distinct().toMutableList()
        for (defaultId in DEFAULT_HUB_ORDER) {
            if (defaultId !in clean) {
                clean.add(defaultId)
            }
        }
        prefs(context).edit().putString(KEY_HUB_ORDER, clean.joinToString(",")).apply()
    }

    fun swapHubItems(context: Context, firstId: String, secondId: String): Boolean {
        if (firstId == secondId || firstId !in VALID_HUB_IDS || secondId !in VALID_HUB_IDS) return false
        val order = getHubOrder(context).toMutableList()
        val firstIdx = order.indexOf(firstId)
        val secondIdx = order.indexOf(secondId)
        if (firstIdx < 0 || secondIdx < 0) return false
        val tmp = order[firstIdx]
        order[firstIdx] = order[secondIdx]
        order[secondIdx] = tmp
        setHubOrder(context, order)
        return true
    }

    fun reorderVisibleHubItems(context: Context, newVisibleOrder: List<String>): Boolean {
        if (newVisibleOrder.isEmpty()) return false
        val visibleSet = newVisibleOrder.toSet()
        if (visibleSet.size != newVisibleOrder.size || !newVisibleOrder.all { it in VALID_HUB_IDS }) {
            return false
        }
        val currentFull = getHubOrder(context).toMutableList()
        val indicesToReplace = currentFull.indices.filter { currentFull[it] in visibleSet }
        if (indicesToReplace.size != newVisibleOrder.size) return false
        var changed = false
        for (i in indicesToReplace.indices) {
            val fullIdx = indicesToReplace[i]
            val nextId = newVisibleOrder[i]
            if (currentFull[fullIdx] != nextId) {
                currentFull[fullIdx] = nextId
                changed = true
            }
        }
        if (changed) {
            setHubOrder(context, currentFull)
        }
        return changed
    }
}
