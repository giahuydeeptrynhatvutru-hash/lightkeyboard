package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class NotebookEngineTest {

    @Test
    fun buildGroundedContext_respectsMultiSourceSelection() {
        val sources = listOf(
            NotebookSource(
                id = "s1",
                title = "NghiPhep.pdf",
                type = SourceType.PDF,
                originLabel = "NghiPhep.pdf",
                extractedText = "Điều 113: Người lao động làm việc đủ 12 tháng được nghỉ hằng năm 12 ngày hưởng nguyên lương.",
                selected = true
            ),
            NotebookSource(
                id = "s2",
                title = "DaoHam.docx",
                type = SourceType.DOCX,
                originLabel = "DaoHam.docx",
                extractedText = "Đạo hàm của x^n bằng n * x^(n-1). Đạo hàm của sin(x) bằng cos(x).",
                selected = true
            ),
            NotebookSource(
                id = "s3",
                title = "BiMat.txt",
                type = SourceType.TXT,
                originLabel = "BiMat.txt",
                extractedText = "Mật khẩu wifi nội bộ là Ryan2026.",
                selected = false
            )
        )

        val ctx = NotebookStore.buildGroundedContext(
            snapshot = NotebookSnapshot(sources),
            query = "nghỉ phép và đạo hàm"
        )

        assertEquals(2, ctx.selectedSourceCount)
        assertTrue(ctx.formattedContext.contains("NghiPhep.pdf"))
        assertTrue(ctx.formattedContext.contains("DaoHam.docx"))
        assertTrue(ctx.formattedContext.contains("12 ngày"))
        assertFalse(ctx.formattedContext.contains("Chủ đề:"))
        assertFalse(ctx.formattedContext.contains("BiMat.txt"))
        assertFalse(ctx.formattedContext.contains("Ryan2026"))
    }

    @Test
    fun sourceExtractor_extractsTxtHtmlAndDocxCleanly() {
        val txt = SourceExtractor.extractTxtFromStream(
            ByteArrayInputStream("\uFEFFDòng một\r\nDòng   hai\n\n\nDòng ba".toByteArray(Charsets.UTF_8))
        )
        assertEquals("Dòng một\nDòng hai\n\nDòng ba", txt)

        val (title, htmlText) = SourceExtractor.parseHtmlToReadableText(
            """
            <html>
              <head><title>Bài viết NotebookLM</title><script>var x=1;</script></head>
              <body>
                <nav>Menu trang</nav>
                <h1>Giới thiệu</h1>
                <p>Đây là nội dung chính &amp; hữu ích.</p>
                <footer>Bản quyền</footer>
              </body>
            </html>
            """.trimIndent(),
            fallbackTitle = "example.com"
        )
        assertEquals("Bài viết NotebookLM", title)
        assertTrue(htmlText.contains("Giới thiệu"))
        assertTrue(htmlText.contains("Đây là nội dung chính & hữu ích."))
        assertFalse(htmlText.contains("var x=1"))
        assertFalse(htmlText.contains("Menu trang"))

        // Build minimal DOCX zip stream
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            val docXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                  <w:body>
                    <w:p><w:r><w:t>Xin chào DOCX</w:t></w:r></w:p>
                    <w:p><w:r><w:t>Tiếng Việt có dấu</w:t></w:r></w:p>
                  </w:body>
                </w:document>
            """.trimIndent()
            zos.write(docXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        val docxText = SourceExtractor.extractDocxFromStream(ByteArrayInputStream(baos.toByteArray()))
        assertTrue(docxText.contains("Xin chào DOCX"))
        assertTrue(docxText.contains("Tiếng Việt có dấu"))
    }

    @Test
    fun buildGroundedContext_hybridRagPreservesTailAndFollowUpDigits() {
        val fillerBlock = "Đây là đoạn nội dung lý thuyết bổ sung về cách trình bày báo cáo khoa học. ".repeat(65)
        val longDoc = buildString {
            append("[Trang 1] Giới thiệu bài trình chiếu.\n")
            append(fillerBlock).append('\n')
            append("[Trang 12] Phần giải thích chi tiết: Người nghe giúp điều chỉnh mức độ kỹ thuật.\n")
            append(fillerBlock).append('\n')
            append("[Trang 20] Câu hỏi ôn tập\n")
            append("Câu 1: Năm yếu tố cốt lõi trước khi thiết kế slide.\n")
            append("Câu 2: Trình bày quy tắc 6x6 khi trình chiếu.")
        }

        val snap = NotebookSnapshot(
            sources = listOf(
                NotebookSource(
                    id = "s1",
                    title = "08-bai-trinh-chieu.pdf",
                    type = SourceType.PDF,
                    originLabel = "20 trang",
                    extractedText = longDoc,
                    selected = true
                )
            )
        )

        val ctx = NotebookStore.buildGroundedContext(
            snapshot = snap,
            query = "câu 2",
            maxTotalChars = 5500,
            conversationContext = "câu hỏi ôn tập"
        )

        assertTrue(ctx.formattedContext.contains("Câu 2: Trình bày quy tắc 6x6"))
        assertTrue(ctx.formattedContext.contains("[Trang 1]"))
        assertFalse(ctx.formattedContext.contains("Chủ đề:"))
    }

    @Test
    fun notebookTextFormatter_stripsAndNormalizesMarkdownCleanly() {
        val raw = """
            ### Thông tin cốt lõi
            * **Người nghe**: Xác định đối tượng lắng nghe [08.pdf • Trang 2]
              - Chi tiết phụ
            * **Thời lượng**: Quản lý thời gian [08.pdf • Trang 2]
        """.trimIndent()

        val normalized = NotebookTextFormatter.normalizeLines(raw)
        assertTrue(normalized.contains("\u0001H:Thông tin cốt lõi"))
        assertTrue(normalized.contains("• **Người nghe**: Xác định đối tượng lắng nghe"))
        assertTrue(normalized.contains("   ◦ Chi tiết phụ"))

        val inserted = NotebookTextFormatter.stripMarkdownForInsert(raw)
        assertFalse(inserted.contains("**"))
        assertFalse(inserted.contains("###"))
        assertTrue(inserted.contains("• Người nghe: Xác định đối tượng lắng nghe"))
    }
}
