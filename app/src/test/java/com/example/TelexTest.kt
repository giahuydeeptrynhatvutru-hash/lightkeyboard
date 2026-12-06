package com.example

import org.junit.Assert.assertEquals
import org.junit.Test

class TelexTest {

    @Test
    fun requiredSampleWords_convertCorrectly() {
        assertEquals("Việt", Telex.convert("Vieetj"))
        assertEquals("người", Telex.convert("nguowif"))
        assertEquals("được", Telex.convert("dduowcj"))
        assertEquals("tiếng", Telex.convert("tieengs"))
        assertEquals("không", Telex.convert("khoong"))
        assertEquals("chào", Telex.convert("chaof"))
        assertEquals("hòa", Telex.convert("hoaf"))
        assertEquals("hoàn", Telex.convert("hoanf"))
        assertEquals("quả", Telex.convert("quar"))
        assertEquals("thủy", Telex.convert("thuyr"))
        assertEquals("Nguyễn", Telex.convert("Nguyeenx"))
        assertEquals("đường", Telex.convert("dduowngf"))
        assertEquals("trường", Telex.convert("truowngf"))
        assertEquals("vậy", Telex.convert("vaayj"))
        assertEquals("hoặc", Telex.convert("hoawcj"))
    }

    @Test
    fun flexiblePostCodaTelex_worksCorrectly() {
        assertEquals("điện", Telex.convert("ddiejne"))
        assertEquals("điẹne", Telex.convert("ddiejnee"))
        assertEquals("tiếng", Telex.convert("tiesnge"))
        assertEquals("độc", Telex.convert("ddojco"))
    }

    @Test
    fun toneCancellationAndRemoval_workCorrectly() {
        assertEquals("as", Telex.convert("ass"))
        assertEquals("a", Telex.convert("asz"))
        assertEquals("zalo", Telex.convert("zalo"))
        assertEquals("aa", Telex.convert("aaa"))
        assertEquals("dd", Telex.convert("ddd"))
        assertEquals("ĐƯỢC", Telex.convert("DDUOWCJ"))
        assertEquals("già", Telex.convert("giaf"))
        assertEquals("gì", Telex.convert("gif"))
        assertEquals("quơ", Telex.convert("quow"))
        assertEquals("hoài", Telex.convert("hoaif"))
        assertEquals("chiều", Telex.convert("chieeuf"))
        assertEquals("chiều", Telex.convert("chieuef"))
        assertEquals("chiều", Telex.convert("chiefue"))
        assertEquals("code", Telex.convert("code"))
        assertEquals("idea", Telex.convert("idea"))
    }

    @Test
    fun windowsTelexBackspaceAndToneReapply_workCorrectly() {
        val session = Telex.Session()
        for (ch in "lajj") session.step(ch)
        assertEquals("laj", session.currentText)

        // Delete literal 'j' -> returns to "la", then typing 'j' produces "lạ" immediately
        assertEquals("la", session.backspace())
        assertEquals("lạ", session.step('j'))

        // Attaching an existing committed "laj" after deleting 'j' -> "la", then 'j' -> "lạ"
        session.attachWord("la")
        assertEquals("lạ", session.step('j'))

        // Backspace on "Việt" deletes trailing 't' leaving "Việ", then 't' -> "Việt"
        session.clear()
        for (ch in "Vieetj") session.step(ch)
        assertEquals("Việt", session.currentText)
        assertEquals("Việ", session.backspace())
        assertEquals("Việt", session.step('t'))

        // Deleting toned vowel itself removes tone instead of migrating it to 'i'
        assertEquals("Việ", session.backspace())
        assertEquals("Vi", session.backspace())

        // Deleting trailing consonant in "hoàn" moves tone back cleanly to "hòa"
        session.clear()
        for (ch in "hoanf") session.step(ch)
        assertEquals("hoàn", session.currentText)
        assertEquals("hòa", session.backspace())
    }

    @Test
    fun uaWModifierAndCancel_workCorrectly() {
        assertEquals("sửa", Telex.convert("suawr"))
        assertEquals("mưa", Telex.convert("muaw"))
        assertEquals("mừa", Telex.convert("muawf"))
        assertEquals("cửa", Telex.convert("cuawr"))
        assertEquals("thừa", Telex.convert("thuawf"))
        assertEquals("ngửa", Telex.convert("nguawr"))
        assertEquals("quăm", Telex.convert("quawm"))
        assertEquals("hoặc", Telex.convert("hoawcj"))
        assertEquals("suaw", Telex.convert("suaww"))
    }
}
