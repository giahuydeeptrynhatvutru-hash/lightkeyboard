package com.example

import android.content.Context
import android.graphics.Typeface
import android.os.Build

object KeyboardFonts {

    data class FontOption(
        val id: String,
        val label: String,
        val fontResId: Int = 0
    )

    // Only keep fonts with complete Vietnamese Extended glyphs (ă, â, ê, ô, ơ, ư, đ + all 6 tones)
    // so key labels and word suggestions never mix glyphs across mismatched fallback fonts.
    val options: List<FontOption> = listOf(
        FontOption("system", "Mặc định"),
        FontOption("sans_medium", "Nét vừa"),
        FontOption("sans_light", "Thanh mảnh"),
        FontOption("sans_condensed", "Gọn chữ"),
        FontOption("sans_bold", "Đậm rõ"),
        FontOption("serif", "Có chân")
    )

    private val cache = mutableMapOf<String, Typeface>()

    fun resolveTypeface(context: Context, fontId: String): Typeface {
        val normalizedId = options.firstOrNull { it.id == fontId }?.id ?: "system"
        cache[normalizedId]?.let { return it }
        val tf = when (normalizedId) {
            "sans_medium" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            "sans_light" -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            "sans_condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            "sans_bold" -> Typeface.DEFAULT_BOLD
            "serif" -> Typeface.SERIF
            else -> Typeface.DEFAULT
        }
        cache[normalizedId] = tf
        return tf
    }
}
