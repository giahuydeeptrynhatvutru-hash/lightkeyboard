package com.example

import android.graphics.Color
import android.text.style.ReplacementSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InlineTextBufferTest {

    @Test
    fun inlineTelexTypingAndBackspace_workCorrectly() {
        val buf = InlineTextBuffer()
        for (ch in "Vieetj") {
            buf.appendLetter(ch, useVietnamese = true)
        }
        assertEquals("Việt", buf.fullText())

        buf.appendLiteral(" ")
        for (ch in "nam") {
            buf.appendLetter(ch, useVietnamese = true)
        }
        assertEquals("Việt nam", buf.fullText())

        // Backspace within active composing word "nam"
        buf.backspace(useVietnamese = true)
        assertEquals("Việt na", buf.fullText())

        // Backspace across space into committed "Việt"
        buf.backspace(useVietnamese = true)
        buf.backspace(useVietnamese = true)
        buf.backspace(useVietnamese = true)
        assertEquals("Việt", buf.fullText())

        // Re-editing "laj" -> backspace 'j' -> 'j' => "lạ"
        buf.setText("hôm laj")
        buf.backspace(useVietnamese = true)
        assertEquals("hôm la", buf.fullText())
        buf.appendLetter('j', useVietnamese = true)
        assertEquals("hôm lạ", buf.fullText())
    }

    @Test
    fun inlineCaretSpannable_usesTightReplacementSpanWithoutWideGap() {
        val buf = InlineTextBuffer()
        buf.setText("tôi")

        val visibleCaret = buf.toDisplaySpannable(
            hint = "Nhập câu hỏi cho AI...",
            isFocused = true,
            textColor = Color.WHITE,
            hintColor = Color.GRAY,
            caretColor = Color.CYAN,
            caretVisible = true,
            density = 3f
        ) as android.text.Spanned

        assertFalse(visibleCaret.toString().contains('│'))
        val spans = visibleCaret.getSpans(0, visibleCaret.length, ReplacementSpan::class.java)
        assertEquals(1, spans.size)
        val caretWidth = spans[0].getSize(android.graphics.Paint(), visibleCaret, 0, 1, null)
        assertTrue(caretWidth in 4..10)
    }
}
