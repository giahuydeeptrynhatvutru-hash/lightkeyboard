package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

object KeyboardTheme {

    private const val BG_IMAGE_FILENAME = "keyboard_bg.jpg"

    data class Preset(
        val id: String,
        val name: String,
        val isLight: Boolean,
        val bgCanvas: Int,
        val bgSurface: Int,
        val bgTile: Int,
        val bgKey: Int,
        val bgFuncKey: Int,
        val bgPill: Int,
        val fgPill: Int,
        val accent: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val borderSubtle: Int
    )

    data class Palette(
        val isLight: Boolean,
        val hasBackgroundImage: Boolean,
        val keyBordersEnabled: Boolean,
        val bgBrightnessPct: Int,
        val bgScrimAlpha: Int,
        val keyAlphaPct: Int,
        val bgCanvas: Int,
        val bgSurface: Int,
        val bgTile: Int,
        val bgTilePressed: Int,
        val bgKey: Int,
        val bgKeyPressed: Int,
        val bgFuncKey: Int,
        val bgFuncPressed: Int,
        val bgPill: Int,
        val bgPillPressed: Int,
        val bgEnterPill: Int,
        val bgEnterPressed: Int,
        val fgPill: Int,
        val accent: Int,
        val accentSoft: Int,
        val accentPressed: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val borderSubtle: Int
    )

    val presets: List<Preset> = listOf(
        Preset(
            id = "gboard_dark",
            name = "Gboard Tối",
            isLight = false,
            bgCanvas = Color.parseColor("#131314"),
            bgSurface = Color.parseColor("#1B1C1F"),
            bgTile = Color.parseColor("#242529"),
            bgKey = Color.parseColor("#2D2E31"),
            bgFuncKey = Color.parseColor("#202124"),
            bgPill = Color.parseColor("#C2D4FF"),
            fgPill = Color.parseColor("#0B1D3A"),
            accent = Color.parseColor("#4A80F5"),
            textPrimary = Color.parseColor("#E8EAED"),
            textSecondary = Color.parseColor("#9AA0A6"),
            borderSubtle = Color.parseColor("#3C4043")
        ),
        Preset(
            id = "midnight_blue",
            name = "Xanh Đêm",
            isLight = false,
            bgCanvas = Color.parseColor("#0B1220"),
            bgSurface = Color.parseColor("#111B2E"),
            bgTile = Color.parseColor("#18253E"),
            bgKey = Color.parseColor("#1E2D4A"),
            bgFuncKey = Color.parseColor("#152036"),
            bgPill = Color.parseColor("#BAE6FD"),
            fgPill = Color.parseColor("#082F49"),
            accent = Color.parseColor("#0284C7"),
            textPrimary = Color.parseColor("#F1F5F9"),
            textSecondary = Color.parseColor("#94A3B8"),
            borderSubtle = Color.parseColor("#2B3D5E")
        ),
        Preset(
            id = "violet_neon",
            name = "Tím Neon",
            isLight = false,
            bgCanvas = Color.parseColor("#140F1F"),
            bgSurface = Color.parseColor("#1C152B"),
            bgTile = Color.parseColor("#271E3B"),
            bgKey = Color.parseColor("#31264A"),
            bgFuncKey = Color.parseColor("#221A34"),
            bgPill = Color.parseColor("#E9D5FF"),
            fgPill = Color.parseColor("#3B0764"),
            accent = Color.parseColor("#9333EA"),
            textPrimary = Color.parseColor("#F5F3FF"),
            textSecondary = Color.parseColor("#A78BFA"),
            borderSubtle = Color.parseColor("#433563")
        ),
        Preset(
            id = "emerald_forest",
            name = "Xanh Ngọc",
            isLight = false,
            bgCanvas = Color.parseColor("#0C1A16"),
            bgSurface = Color.parseColor("#11241E"),
            bgTile = Color.parseColor("#173028"),
            bgKey = Color.parseColor("#1D3B32"),
            bgFuncKey = Color.parseColor("#142822"),
            bgPill = Color.parseColor("#A7F3D0"),
            fgPill = Color.parseColor("#064E3B"),
            accent = Color.parseColor("#10B981"),
            textPrimary = Color.parseColor("#ECFDF5"),
            textSecondary = Color.parseColor("#6EE7B7"),
            borderSubtle = Color.parseColor("#274C40")
        ),
        Preset(
            id = "crimson_warm",
            name = "Đỏ Rượu",
            isLight = false,
            bgCanvas = Color.parseColor("#1A1012"),
            bgSurface = Color.parseColor("#241619"),
            bgTile = Color.parseColor("#301D21"),
            bgKey = Color.parseColor("#3B2328"),
            bgFuncKey = Color.parseColor("#29181C"),
            bgPill = Color.parseColor("#FECDD3"),
            fgPill = Color.parseColor("#4C0519"),
            accent = Color.parseColor("#E11D48"),
            textPrimary = Color.parseColor("#FFF1F2"),
            textSecondary = Color.parseColor("#FDA4AF"),
            borderSubtle = Color.parseColor("#543138")
        ),
        Preset(
            id = "gboard_light",
            name = "Sáng Gboard",
            isLight = true,
            bgCanvas = Color.parseColor("#ECEFF4"),
            bgSurface = Color.parseColor("#E2E7EE"),
            bgTile = Color.parseColor("#FFFFFF"),
            bgKey = Color.parseColor("#FFFFFF"),
            bgFuncKey = Color.parseColor("#D8E0EA"),
            bgPill = Color.parseColor("#D3E3FD"),
            fgPill = Color.parseColor("#041E49"),
            accent = Color.parseColor("#1A73E8"),
            textPrimary = Color.parseColor("#1F1F1F"),
            textSecondary = Color.parseColor("#5F6368"),
            borderSubtle = Color.parseColor("#C7D0DC")
        )
    )

    val bgColorSwatches = listOf(
        0 to "Mặc định",
        Color.parseColor("#131314") to "Đen",
        Color.parseColor("#0B1220") to "Xanh đậm",
        Color.parseColor("#140F1F") to "Tím than",
        Color.parseColor("#0C1A16") to "Rêu",
        Color.parseColor("#1F1215") to "Đỏ nâu",
        Color.parseColor("#ECEFF4") to "Sáng"
    )

    val keyColorSwatches = listOf(
        0 to "Mặc định",
        Color.parseColor("#2D2E31") to "Xám tối",
        Color.parseColor("#1E2D4A") to "Xanh biển",
        Color.parseColor("#362654") to "Tím",
        Color.parseColor("#1E4035") to "Lục",
        Color.parseColor("#4B232D") to "Hồng đậm",
        Color.parseColor("#FFFFFF") to "Trắng"
    )

    val accentColorSwatches = listOf(
        0 to "Mặc định",
        Color.parseColor("#4A80F5") to "Xanh dương",
        Color.parseColor("#06B6D4") to "Cyan",
        Color.parseColor("#9333EA") to "Tím",
        Color.parseColor("#10B981") to "Lục",
        Color.parseColor("#F59E0B") to "Cam vàng",
        Color.parseColor("#F43F5E") to "Hồng đỏ"
    )

    fun resolvePreset(preset: Preset, keyBordersEnabled: Boolean = true): Palette {
        return buildPalette(
            preset = preset,
            hasImage = false,
            alphaPct = 100,
            keyBordersEnabled = keyBordersEnabled,
            bgBrightnessPct = 65,
            customBg = 0,
            customKey = 0,
            customAccent = 0
        )
    }

    fun resolve(context: Context): Palette {
        val presetId = KeyboardPrefs.getThemePresetId(context)
        val preset = presets.firstOrNull { it.id == presetId } ?: presets.first()
        val hasImage = bgImageFile(context).exists()
        val alphaPct = if (hasImage) KeyboardPrefs.getKeyAlphaPct(context) else 100
        val keyBordersEnabled = KeyboardPrefs.isKeyBordersEnabled(context)
        val bgBrightnessPct = KeyboardPrefs.getBgBrightnessPct(context)

        return buildPalette(
            preset = preset,
            hasImage = hasImage,
            alphaPct = alphaPct,
            keyBordersEnabled = keyBordersEnabled,
            bgBrightnessPct = bgBrightnessPct,
            customBg = KeyboardPrefs.getCustomBgColor(context),
            customKey = KeyboardPrefs.getCustomKeyColor(context),
            customAccent = KeyboardPrefs.getCustomAccentColor(context)
        )
    }

    private fun buildPalette(
        preset: Preset,
        hasImage: Boolean,
        alphaPct: Int,
        keyBordersEnabled: Boolean,
        bgBrightnessPct: Int,
        customBg: Int,
        customKey: Int,
        customAccent: Int
    ): Palette {
        val bgCanvas = if (customBg != 0) customBg else preset.bgCanvas
        val isLightTheme = isColorLight(bgCanvas)
        val bgSurface = if (customBg != 0) shiftBrightness(bgCanvas, if (isLightTheme) -0.05f else 0.05f) else preset.bgSurface
        val bgTile = if (customBg != 0) shiftBrightness(bgCanvas, if (isLightTheme) 0.12f else 0.10f) else preset.bgTile

        val rawKey = if (customKey != 0) customKey else preset.bgKey
        val keyIsLight = isColorLight(rawKey)
        val rawFunc = if (customKey != 0) shiftBrightness(rawKey, if (keyIsLight) -0.10f else -0.08f) else preset.bgFuncKey

        val alphaInt = ((alphaPct / 100f) * 255f).toInt().coerceIn(85, 255)
        val borderedBgKey = if (hasImage) withAlpha(rawKey, alphaInt) else rawKey
        val borderedBgFunc = if (hasImage) withAlpha(rawFunc, (alphaInt - 20).coerceAtLeast(70)) else rawFunc

        val bgKey = if (keyBordersEnabled) borderedBgKey else Color.TRANSPARENT
        val bgFuncKey = if (keyBordersEnabled) borderedBgFunc else {
            if (hasImage) Color.argb(46, 0, 0, 0) else Color.TRANSPARENT
        }

        val bgKeyPressed = if (keyBordersEnabled) {
            shiftBrightness(rawKey, if (keyIsLight) -0.14f else 0.16f)
        } else {
            if (keyIsLight && !hasImage) Color.argb(42, 0, 0, 0) else Color.argb(72, 255, 255, 255)
        }
        val bgFuncPressed = if (keyBordersEnabled) {
            shiftBrightness(rawFunc, if (keyIsLight) -0.14f else 0.16f)
        } else {
            bgKeyPressed
        }
        val bgTilePressed = shiftBrightness(bgTile, if (isLightTheme) -0.10f else 0.12f)

        val accent = if (customAccent != 0) customAccent else preset.accent
        val accentSoft = blendColors(accent, Color.WHITE, 0.35f)
        val accentPressed = shiftBrightness(accent, -0.14f)

        val bgPill = if (customAccent != 0) blendColors(accent, Color.WHITE, 0.68f) else preset.bgPill
        val bgPillPressed = shiftBrightness(bgPill, -0.10f)
        val bgEnterPill = if (customAccent != 0) blendColors(accent, Color.WHITE, 0.72f) else bgPill
        val bgEnterPressed = shiftBrightness(bgEnterPill, -0.10f)
        val fgPill = if (customAccent != 0) Color.parseColor("#0B1D3A") else preset.fgPill

        val bgScrimAlpha = if (hasImage) {
            ((100 - bgBrightnessPct) * 2.4f).toInt().coerceIn(10, 215)
        } else {
            0
        }

        val textPrimary = if (hasImage) {
            if (keyBordersEnabled && keyIsLight) Color.parseColor("#18181B") else Color.parseColor("#F8FAFC")
        } else {
            if (keyBordersEnabled) {
                if (keyIsLight) Color.parseColor("#1F1F1F") else Color.parseColor("#E8EAED")
            } else {
                if (isLightTheme) Color.parseColor("#1F1F1F") else Color.parseColor("#F8FAFC")
            }
        }
        val textSecondary = if (keyIsLight && !hasImage) Color.parseColor("#5F6368") else Color.parseColor("#A1A8B3")
        val borderSubtle = if (isLightTheme) Color.parseColor("#CBD5E1") else Color.parseColor("#3C4043")

        return Palette(
            isLight = isLightTheme,
            hasBackgroundImage = hasImage,
            keyBordersEnabled = keyBordersEnabled,
            bgBrightnessPct = bgBrightnessPct,
            bgScrimAlpha = bgScrimAlpha,
            keyAlphaPct = alphaPct,
            bgCanvas = bgCanvas,
            bgSurface = bgSurface,
            bgTile = bgTile,
            bgTilePressed = bgTilePressed,
            bgKey = bgKey,
            bgKeyPressed = bgKeyPressed,
            bgFuncKey = bgFuncKey,
            bgFuncPressed = bgFuncPressed,
            bgPill = bgPill,
            bgPillPressed = bgPillPressed,
            bgEnterPill = bgEnterPill,
            bgEnterPressed = bgEnterPressed,
            fgPill = fgPill,
            accent = accent,
            accentSoft = accentSoft,
            accentPressed = accentPressed,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            borderSubtle = borderSubtle
        )
    }

    fun bgImageFile(context: Context): File {
        return File(context.filesDir, BG_IMAGE_FILENAME)
    }

    fun saveBackgroundFromUri(context: Context, uri: Uri): Boolean {
        return try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

            var sample = 1
            val maxDim = 1080
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return false

            val outFile = bgImageFile(context)
            FileOutputStream(outFile).use { fos ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 88, fos)
            }
            bmp.recycle()
            KeyboardPrefs.bumpBgImageVersion(context)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun clearBackgroundImage(context: Context) {
        try {
            val f = bgImageFile(context)
            if (f.exists()) f.delete()
        } catch (_: Throwable) {
        }
        KeyboardPrefs.bumpBgImageVersion(context)
    }

    fun loadBackgroundDrawable(context: Context): Drawable? {
        val file = bgImageFile(context)
        if (!file.exists()) return null
        return try {
            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            BitmapDrawable(context.resources, bmp)
        } catch (_: Throwable) {
            null
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun isColorLight(color: Int): Boolean {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        val luminance = 0.299 * r + 0.587 * g + 0.114 * b
        return luminance > 0.62
    }

    private fun shiftBrightness(color: Int, delta: Float): Int {
        val a = Color.alpha(color)
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return if (delta >= 0) {
            Color.argb(
                a,
                (r + (255 - r) * delta).toInt().coerceIn(0, 255),
                (g + (255 - g) * delta).toInt().coerceIn(0, 255),
                (b + (255 - b) * delta).toInt().coerceIn(0, 255)
            )
        } else {
            val factor = (1f + delta).coerceIn(0f, 1f)
            Color.argb(
                a,
                (r * factor).toInt().coerceIn(0, 255),
                (g * factor).toInt().coerceIn(0, 255),
                (b * factor).toInt().coerceIn(0, 255)
            )
        }
    }

    private fun blendColors(c1: Int, c2: Int, ratio: Float): Int {
        val inv = 1f - ratio
        return Color.rgb(
            (Color.red(c1) * inv + Color.red(c2) * ratio).toInt().coerceIn(0, 255),
            (Color.green(c1) * inv + Color.green(c2) * ratio).toInt().coerceIn(0, 255),
            (Color.blue(c1) * inv + Color.blue(c2) * ratio).toInt().coerceIn(0, 255)
        )
    }
}
