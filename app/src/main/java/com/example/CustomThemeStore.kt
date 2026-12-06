package com.example

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class CustomThemeProfile(
    val id: String,
    val name: String,
    val presetId: String,
    val customBgColor: Int,
    val customKeyColor: Int,
    val customAccentColor: Int,
    val keyAlphaPct: Int,
    val keyBordersEnabled: Boolean = true,
    val bgBrightnessPct: Int = 65,
    val keyHeightDp: Int,
    val cornerRadiusDp: Int,
    val fontFamily: String,
    val fontSizeSp: Int,
    val soundEnabled: Boolean,
    val soundPreset: String,
    val customSoundName: String,
    val bgImageFileName: String,
    val customSoundFileName: String,
    val createdAt: Long = System.currentTimeMillis()
)

object CustomThemeStore {

    private const val INDEX_FILE = "custom_themes_v1.json"
    private const val DIR_NAME = "custom_themes"
    private val lock = Any()

    fun list(context: Context): List<CustomThemeProfile> {
        synchronized(lock) {
            return readLocked(context)
        }
    }

    fun saveCurrentAsProfile(context: Context, rawName: String): CustomThemeProfile {
        val cleanName = rawName.trim().ifEmpty { "Chủ đề của tôi" }
        synchronized(lock) {
            val id = UUID.randomUUID().toString().take(12)
            val themeDir = ensureThemeDir(context)

            val activeBg = KeyboardTheme.bgImageFile(context)
            var bgName = ""
            if (activeBg.exists()) {
                bgName = "bg_$id.jpg"
                runCatching { activeBg.copyTo(File(themeDir, bgName), overwrite = true) }
            }

            val soundPreset = KeyboardPrefs.getSoundPreset(context)
            val activeSnd = KeyboardFeedbackManager.customSoundFile(context)
            var sndName = ""
            if (soundPreset == "custom" && activeSnd.exists()) {
                sndName = "snd_$id.audio"
                runCatching { activeSnd.copyTo(File(themeDir, sndName), overwrite = true) }
            }

            val profile = CustomThemeProfile(
                id = id,
                name = cleanName,
                presetId = KeyboardPrefs.getThemePresetId(context),
                customBgColor = KeyboardPrefs.getCustomBgColor(context),
                customKeyColor = KeyboardPrefs.getCustomKeyColor(context),
                customAccentColor = KeyboardPrefs.getCustomAccentColor(context),
                keyAlphaPct = KeyboardPrefs.getKeyAlphaPct(context),
                keyBordersEnabled = KeyboardPrefs.isKeyBordersEnabled(context),
                bgBrightnessPct = KeyboardPrefs.getBgBrightnessPct(context),
                keyHeightDp = KeyboardPrefs.getKeyHeightDp(context),
                cornerRadiusDp = KeyboardPrefs.getKeyCornerRadiusDp(context),
                fontFamily = KeyboardPrefs.getKeyFontFamily(context),
                fontSizeSp = KeyboardPrefs.getKeyFontSizeSp(context),
                soundEnabled = KeyboardPrefs.isSoundEnabled(context),
                soundPreset = soundPreset,
                customSoundName = KeyboardPrefs.getCustomSoundName(context),
                bgImageFileName = bgName,
                customSoundFileName = sndName,
                createdAt = System.currentTimeMillis()
            )

            val current = readLocked(context)
            val updated = listOf(profile) + current
            writeLocked(context, updated)
            KeyboardPrefs.setActiveCustomThemeId(context, profile.id)
            return profile
        }
    }

    fun applyProfile(context: Context, profileId: String): Boolean {
        synchronized(lock) {
            val profile = readLocked(context).firstOrNull { it.id == profileId } ?: return false
            val themeDir = ensureThemeDir(context)

            val activeBg = KeyboardTheme.bgImageFile(context)
            if (profile.bgImageFileName.isNotEmpty()) {
                val srcBg = File(themeDir, profile.bgImageFileName)
                if (srcBg.exists()) {
                    runCatching { srcBg.copyTo(activeBg, overwrite = true) }
                }
            } else if (activeBg.exists()) {
                runCatching { activeBg.delete() }
            }

            val activeSnd = KeyboardFeedbackManager.customSoundFile(context)
            if (profile.customSoundFileName.isNotEmpty()) {
                val srcSnd = File(themeDir, profile.customSoundFileName)
                if (srcSnd.exists()) {
                    runCatching { srcSnd.copyTo(activeSnd, overwrite = true) }
                }
            }

            KeyboardPrefs.prefs(context).edit()
                .putString(KeyboardPrefs.KEY_THEME_PRESET, profile.presetId)
                .putInt(KeyboardPrefs.KEY_CUSTOM_BG_COLOR, profile.customBgColor)
                .putInt(KeyboardPrefs.KEY_CUSTOM_KEY_COLOR, profile.customKeyColor)
                .putInt(KeyboardPrefs.KEY_CUSTOM_ACCENT_COLOR, profile.customAccentColor)
                .putInt(KeyboardPrefs.KEY_KEY_ALPHA_PCT, profile.keyAlphaPct)
                .putBoolean(KeyboardPrefs.KEY_KEY_BORDERS_ENABLED, profile.keyBordersEnabled)
                .putInt(KeyboardPrefs.KEY_BG_BRIGHTNESS_PCT, profile.bgBrightnessPct)
                .putInt(KeyboardPrefs.KEY_HEIGHT_DP, profile.keyHeightDp)
                .putInt(KeyboardPrefs.KEY_CORNER_RADIUS_DP, profile.cornerRadiusDp)
                .putString(KeyboardPrefs.KEY_FONT_FAMILY, profile.fontFamily)
                .putInt(KeyboardPrefs.KEY_FONT_SIZE_SP, profile.fontSizeSp)
                .putBoolean(KeyboardPrefs.KEY_SOUND_ENABLED, profile.soundEnabled)
                .putString(KeyboardPrefs.KEY_SOUND_PRESET, profile.soundPreset)
                .putString(KeyboardPrefs.KEY_CUSTOM_SOUND_NAME, profile.customSoundName)
                .putString(KeyboardPrefs.KEY_ACTIVE_CUSTOM_THEME_ID, profile.id)
                .apply()

            KeyboardPrefs.bumpBgImageVersion(context)
            KeyboardPrefs.bumpSoundVersion(context)
            return true
        }
    }

    fun deleteProfile(context: Context, profileId: String) {
        synchronized(lock) {
            val all = readLocked(context)
            val target = all.firstOrNull { it.id == profileId }
            if (target != null) {
                val themeDir = ensureThemeDir(context)
                if (target.bgImageFileName.isNotEmpty()) {
                    runCatching { File(themeDir, target.bgImageFileName).delete() }
                }
                if (target.customSoundFileName.isNotEmpty()) {
                    runCatching { File(themeDir, target.customSoundFileName).delete() }
                }
            }
            writeLocked(context, all.filterNot { it.id == profileId })
            if (KeyboardPrefs.getActiveCustomThemeId(context) == profileId) {
                KeyboardPrefs.setActiveCustomThemeId(context, "")
            }
        }
    }

    fun bgImageFileForProfile(context: Context, profile: CustomThemeProfile): File? {
        if (profile.bgImageFileName.isEmpty()) return null
        val f = File(ensureThemeDir(context), profile.bgImageFileName)
        return if (f.exists()) f else null
    }

    private fun ensureThemeDir(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun indexFile(context: Context): File = File(context.filesDir, INDEX_FILE)

    internal fun parseProfilesJson(raw: String): List<CustomThemeProfile> {
        val arr = JSONArray(raw)
        val out = mutableListOf<CustomThemeProfile>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            val name = o.optString("name").trim()
            if (id.isEmpty() || name.isEmpty()) continue
            out.add(
                CustomThemeProfile(
                    id = id,
                    name = name,
                    presetId = o.optString("presetId", "gboard_dark"),
                    customBgColor = o.optInt("customBgColor", 0),
                    customKeyColor = o.optInt("customKeyColor", 0),
                    customAccentColor = o.optInt("customAccentColor", 0),
                    keyAlphaPct = o.optInt("keyAlphaPct", 85).coerceIn(35, 100),
                    keyBordersEnabled = o.optBoolean("keyBordersEnabled", true),
                    bgBrightnessPct = o.optInt("bgBrightnessPct", 65).coerceIn(20, 100),
                    keyHeightDp = o.optInt("keyHeightDp", KeyboardPrefs.DEFAULT_KEY_HEIGHT_DP)
                        .coerceIn(KeyboardPrefs.MIN_KEY_HEIGHT_DP, KeyboardPrefs.MAX_KEY_HEIGHT_DP),
                    cornerRadiusDp = o.optInt("cornerRadiusDp", KeyboardPrefs.DEFAULT_CORNER_RADIUS_DP)
                        .coerceIn(KeyboardPrefs.MIN_CORNER_RADIUS_DP, KeyboardPrefs.MAX_CORNER_RADIUS_DP),
                    fontFamily = o.optString("fontFamily", "system"),
                    fontSizeSp = o.optInt("fontSizeSp", KeyboardPrefs.DEFAULT_FONT_SIZE_SP)
                        .coerceIn(KeyboardPrefs.MIN_FONT_SIZE_SP, KeyboardPrefs.MAX_FONT_SIZE_SP),
                    soundEnabled = o.optBoolean("soundEnabled", true),
                    soundPreset = o.optString("soundPreset", "soft"),
                    customSoundName = o.optString("customSoundName", ""),
                    bgImageFileName = o.optString("bgImageFileName", ""),
                    customSoundFileName = o.optString("customSoundFileName", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }
        return out
    }

    internal fun serializeProfilesJson(list: List<CustomThemeProfile>): String {
        val arr = JSONArray()
        for (p in list) {
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("presetId", p.presetId)
                    .put("customBgColor", p.customBgColor)
                    .put("customKeyColor", p.customKeyColor)
                    .put("customAccentColor", p.customAccentColor)
                    .put("keyAlphaPct", p.keyAlphaPct)
                    .put("keyBordersEnabled", p.keyBordersEnabled)
                    .put("bgBrightnessPct", p.bgBrightnessPct)
                    .put("keyHeightDp", p.keyHeightDp)
                    .put("cornerRadiusDp", p.cornerRadiusDp)
                    .put("fontFamily", p.fontFamily)
                    .put("fontSizeSp", p.fontSizeSp)
                    .put("soundEnabled", p.soundEnabled)
                    .put("soundPreset", p.soundPreset)
                    .put("customSoundName", p.customSoundName)
                    .put("bgImageFileName", p.bgImageFileName)
                    .put("customSoundFileName", p.customSoundFileName)
                    .put("createdAt", p.createdAt)
            )
        }
        return arr.toString()
    }

    private fun readLocked(context: Context): List<CustomThemeProfile> {
        val f = indexFile(context)
        if (!f.exists()) return emptyList()
        return try {
            parseProfilesJson(f.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun writeLocked(context: Context, list: List<CustomThemeProfile>) {
        try {
            val f = indexFile(context)
            val tmp = File(context.filesDir, "$INDEX_FILE.tmp")
            tmp.writeText(serializeProfilesJson(list), Charsets.UTF_8)
            if (f.exists()) f.delete()
            tmp.renameTo(f)
        } catch (_: Throwable) {
        }
    }
}
