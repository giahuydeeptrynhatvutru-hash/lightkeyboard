package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Base64
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

object SourceExtractor {

    private const val MAX_EXTRACTED_CHARS = 350_000
    private const val MAX_PDF_BYTES = 20 * 1024 * 1024 // 20 MB limit
    private const val MAX_URL_BYTES = 1_500_000
    private const val PDF_BATCH_PAGES = 5

    data class ExtractedResult(
        val title: String,
        val type: SourceType,
        val originLabel: String,
        val text: String
    )

    fun extractFromFileUri(
        context: Context,
        uri: Uri,
        geminiApiKey: String,
        onProgress: ((String) -> Unit)? = null
    ): Result<ExtractedResult> {
        return try {
            val resolver = context.contentResolver
            val displayName = inferDisplayName(context, uri)
            val mimeType = resolver.getType(uri)?.lowercase() ?: ""
            val lowerName = displayName.lowercase()

            val detectedType = when {
                mimeType.contains("pdf") || lowerName.endsWith(".pdf") -> SourceType.PDF
                mimeType.contains("wordprocessingml") || lowerName.endsWith(".docx") -> SourceType.DOCX
                mimeType.startsWith("text/") || lowerName.endsWith(".txt") ||
                    lowerName.endsWith(".md") || lowerName.endsWith(".csv") -> SourceType.TXT
                else -> return Result.failure(
                    Exception("Định dạng chưa hỗ trợ ($displayName). Hãy chọn PDF, DOCX hoặc TXT.")
                )
            }

            when (detectedType) {
                SourceType.TXT -> {
                    val text = resolver.openInputStream(uri)?.use { extractTxtFromStream(it) }
                        ?: return Result.failure(Exception("Không thể mở tệp $displayName."))
                    if (text.isBlank()) {
                        return Result.failure(Exception("Tệp $displayName không có nội dung văn bản."))
                    }
                    Result.success(ExtractedResult(displayName, SourceType.TXT, displayName, text))
                }
                SourceType.DOCX -> {
                    val text = resolver.openInputStream(uri)?.use { extractDocxFromStream(it) }
                        ?: return Result.failure(Exception("Không thể mở tệp $displayName."))
                    if (text.isBlank()) {
                        return Result.failure(Exception("Không tìm thấy văn bản trong tệp DOCX này."))
                    }
                    Result.success(ExtractedResult(displayName, SourceType.DOCX, displayName, text))
                }
                SourceType.PDF -> {
                    if (geminiApiKey.isBlank()) {
                        return Result.failure(
                            Exception("Cần nhập Gemini API Key trước khi nạp tệp PDF.")
                        )
                    }
                    extractPdfComplete(context, uri, displayName, geminiApiKey, onProgress)
                }
                SourceType.URL -> Result.failure(Exception("Loại nguồn không hợp lệ."))
            }
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Lỗi khi đọc tệp tài liệu."))
        }
    }

    private fun extractPdfComplete(
        context: Context,
        uri: Uri,
        displayName: String,
        geminiApiKey: String,
        onProgress: ((String) -> Unit)?
    ): Result<ExtractedResult> {
        val tempPdf = File.createTempFile("nb_pdf_", ".pdf", context.cacheDir)
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            var totalBytes = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempPdf).use { output ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        totalBytes += read
                        if (totalBytes > MAX_PDF_BYTES) {
                            return Result.failure(Exception("Tệp PDF vượt quá giới hạn 20MB."))
                        }
                        output.write(buf, 0, read)
                    }
                }
            } ?: return Result.failure(Exception("Không thể mở tệp $displayName."))

            if (totalBytes == 0L) {
                return Result.failure(Exception("Tệp PDF \"$displayName\" bị trống."))
            }

            // Try page-by-page batch extraction using Android's PdfRenderer first
            // so even 30+ slide decks are extracted 100% from Trang 1 to Trang N without truncating.
            try {
                pfd = ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                val pageCount = renderer.pageCount
                if (pageCount > 0) {
                    val combined = StringBuilder()
                    var startIdx = 0
                    while (startIdx < pageCount) {
                        val endIdx = (startIdx + PDF_BATCH_PAGES - 1).coerceAtMost(pageCount - 1)
                        val startPage = startIdx + 1
                        val endPage = endIdx + 1
                        onProgress?.invoke("Đang trích xuất PDF \"$displayName\": trang $startPage–$endPage / $pageCount...")

                        val batchImages = mutableListOf<String>()
                        for (pageIdx in startIdx..endIdx) {
                            renderer.openPage(pageIdx).use { page ->
                                val targetWidth = 1280
                                val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                                val targetHeight = (page.height * scale).toInt().coerceIn(240, 2000)
                                val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                                try {
                                    Canvas(bmp).drawColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    val baos = ByteArrayOutputStream()
                                    bmp.compress(Bitmap.CompressFormat.JPEG, 84, baos)
                                    batchImages.add(Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP))
                                } finally {
                                    bmp.recycle()
                                }
                            }
                        }

                        var batchRes = GeminiClient.extractPdfPagesImages(
                            apiKey = geminiApiKey,
                            fileName = displayName,
                            startPage = startPage,
                            endPage = endPage,
                            totalPages = pageCount,
                            base64Jpegs = batchImages
                        )
                        if (batchRes.isFailure) {
                            Thread.sleep(1000)
                            batchRes = GeminiClient.extractPdfPagesImages(
                                apiKey = geminiApiKey,
                                fileName = displayName,
                                startPage = startPage,
                                endPage = endPage,
                                totalPages = pageCount,
                                base64Jpegs = batchImages
                            )
                        }
                        val batchText = batchRes.getOrElse { err ->
                            return Result.failure(Exception("Lỗi đọc trang $startPage–$endPage: ${err.message}"))
                        }
                        if (combined.isNotEmpty()) combined.append("\n\n")
                        combined.append(batchText.trim())
                        startIdx = endIdx + 1
                    }

                    val clean = normalizeWhitespace(combined.toString()).take(MAX_EXTRACTED_CHARS)
                    if (clean.isNotBlank()) {
                        return Result.success(
                            ExtractedResult(
                                title = displayName,
                                type = SourceType.PDF,
                                originLabel = "$pageCount trang",
                                text = clean
                            )
                        )
                    }
                }
            } catch (_: Throwable) {
                // Fall back to direct whole-PDF API extraction below
            } finally {
                runCatching { renderer?.close() }
                runCatching { pfd?.close() }
            }

            onProgress?.invoke("Đang đọc toàn bộ PDF \"$displayName\"...")
            val bytes = tempPdf.readBytes()
            val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val pdfResult = GeminiClient.extractPdfText(geminiApiKey, b64, displayName)
            pdfResult.fold(
                onSuccess = { extracted ->
                    val clean = normalizeWhitespace(extracted).take(MAX_EXTRACTED_CHARS)
                    if (clean.isBlank()) {
                        Result.failure(Exception("Không trích xuất được chữ từ tệp PDF này."))
                    } else {
                        Result.success(ExtractedResult(displayName, SourceType.PDF, displayName, clean))
                    }
                },
                onFailure = { err -> Result.failure(err) }
            )
        } finally {
            runCatching { tempPdf.delete() }
        }
    }

    fun extractFromUrl(rawUrl: String): Result<ExtractedResult> {
        val normalizedUrl = normalizeUrl(rawUrl)
            ?: return Result.failure(Exception("Đường link URL không hợp lệ."))

        var conn: HttpURLConnection? = null
        return try {
            var currentUrl = normalizedUrl
            var redirects = 0
            while (true) {
                val urlObj = URL(currentUrl)
                conn = (urlObj.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 15000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
                    )
                    setRequestProperty("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.8")
                    setRequestProperty("Accept-Language", "vi-VN,vi;q=0.9,en-US;q=0.8")
                }

                val status = conn.responseCode
                if (status in 300..399 && redirects < 5) {
                    val loc = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (loc.isNullOrBlank()) break
                    currentUrl = URL(urlObj, loc).toString()
                    redirects++
                    continue
                }
                if (status !in 200..299) {
                    return Result.failure(Exception("Trang web trả về mã lỗi HTTP $status."))
                }
                break
            }

            val activeConn = conn ?: return Result.failure(Exception("Không kết nối được tới trang web."))
            val contentType = activeConn.contentType ?: ""
            val charsetName = extractCharset(contentType) ?: "UTF-8"
            val bytes = activeConn.inputStream.use { readBytesLimited(it, MAX_URL_BYTES, allowTruncate = true) }
            val rawBody = String(bytes, runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8))

            val host = runCatching { URL(currentUrl).host }.getOrDefault(currentUrl)
            if (contentType.contains("text/plain", ignoreCase = true) && !rawBody.contains("<html", ignoreCase = true)) {
                val plain = normalizeWhitespace(rawBody).take(MAX_EXTRACTED_CHARS)
                if (plain.isBlank()) {
                    return Result.failure(Exception("Trang web không có nội dung văn bản."))
                }
                return Result.success(ExtractedResult(host, SourceType.URL, currentUrl, plain))
            }

            val parsed = parseHtmlToReadableText(rawBody, fallbackTitle = host)
            if (parsed.second.isBlank()) {
                return Result.failure(Exception("Không trích xuất được nội dung chữ từ đường link này."))
            }
            Result.success(
                ExtractedResult(
                    title = parsed.first,
                    type = SourceType.URL,
                    originLabel = currentUrl,
                    text = parsed.second.take(MAX_EXTRACTED_CHARS)
                )
            )
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Không thể tải nội dung từ URL."))
        } finally {
            conn?.disconnect()
        }
    }

    fun extractTxtFromStream(input: InputStream): String {
        val sb = StringBuilder()
        BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val clean = line?.removePrefix("\uFEFF") ?: ""
                sb.append(clean).append('\n')
                if (sb.length >= MAX_EXTRACTED_CHARS) break
            }
        }
        return normalizeWhitespace(sb.toString()).take(MAX_EXTRACTED_CHARS)
    }

    fun extractDocxFromStream(input: InputStream): String {
        val sb = StringBuilder()
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            val partTexts = mutableListOf<String>()
            while (entry != null) {
                val name = entry.name.lowercase()
                if (!entry.isDirectory &&
                    (name == "word/document.xml" ||
                        (name.startsWith("word/header") && name.endsWith(".xml")) ||
                        (name.startsWith("word/footer") && name.endsWith(".xml")) ||
                        name == "word/footnotes.xml")
                ) {
                    val xmlBytes = zis.readBytes()
                    val xmlStr = String(xmlBytes, Charsets.UTF_8)
                    val parsed = parseWordXml(xmlStr)
                    if (parsed.isNotBlank()) {
                        if (name == "word/document.xml") {
                            partTexts.add(0, parsed)
                        } else {
                            partTexts.add(parsed)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
            for (p in partTexts) {
                if (sb.isNotEmpty()) sb.append("\n\n")
                sb.append(p)
            }
        }
        return normalizeWhitespace(sb.toString()).take(MAX_EXTRACTED_CHARS)
    }

    internal fun parseWordXml(xml: String): String {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val out = StringBuilder()

        fun walk(node: Node) {
            if (node.nodeType == Node.ELEMENT_NODE) {
                val local = node.localName ?: node.nodeName.substringAfter(':')
                when (local) {
                    "t", "delText" -> {
                        out.append(node.textContent ?: "")
                        return
                    }
                    "tab" -> {
                        out.append('\t')
                        return
                    }
                    "br", "cr" -> {
                        out.append('\n')
                        return
                    }
                }
            }

            var child = node.firstChild
            while (child != null) {
                walk(child)
                child = child.nextSibling
            }

            if (node.nodeType == Node.ELEMENT_NODE) {
                val local = node.localName ?: node.nodeName.substringAfter(':')
                if (local == "p" || local == "tr") {
                    if (out.isNotEmpty() && out.last() != '\n') {
                        out.append('\n')
                    }
                }
            }
        }

        doc.documentElement?.let { walk(it) }
        return normalizeWhitespace(out.toString())
    }

    internal fun parseHtmlToReadableText(html: String, fallbackTitle: String): Pair<String, String> {
        val titleMatch = Regex("(?is)<title[^>]*>(.*?)</title>").find(html)
        val rawTitle = titleMatch?.groupValues?.getOrNull(1)?.let { unescapeHtml(it) }?.trim()
        val cleanTitle = if (!rawTitle.isNullOrBlank()) rawTitle.take(120) else fallbackTitle

        var body = html
        body = body.replace(Regex("(?is)<(script|style|noscript|svg|nav|footer|aside|iframe)[^>]*>.*?</\\1>"), " ")
        body = body.replace(Regex("(?is)<!--.*?-->"), " ")
        body = body.replace(Regex("(?i)<br\\s*/?>"), "\n")
        body = body.replace(Regex("(?i)</(p|div|h1|h2|h3|h4|h5|h6|li|tr|article|section|blockquote)>"), "\n")
        body = body.replace(Regex("(?s)<[^>]+>"), " ")
        body = unescapeHtml(body)
        return cleanTitle to normalizeWhitespace(body)
    }

    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.contains(' ')) return null
        val candidate = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return try {
            val u = URL(candidate)
            if (u.host.isNullOrBlank() || !u.host.contains('.')) null else u.toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun extractCharset(contentType: String): String? {
        val m = Regex("(?i)charset=([A-Za-z0-9_\\-]+)").find(contentType)
        return m?.groupValues?.getOrNull(1)
    }

    private fun readBytesLimited(input: InputStream, maxBytes: Int, allowTruncate: Boolean = false): ByteArray {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(chunk)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                if (allowTruncate) {
                    val allowed = read - (total - maxBytes)
                    if (allowed > 0) buffer.write(chunk, 0, allowed)
                    break
                } else {
                    return ByteArray(0)
                }
            }
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    private fun inferDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "tai_lieu" } ?: "tai_lieu"
    }

    private fun unescapeHtml(input: String): String {
        var text = input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
            .replace("&hellip;", "...")
        text = Regex("&#(\\d+);").replace(text) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 32..65535) code.toChar().toString() else ""
        }
        text = Regex("&#x([0-9a-fA-F]+);").replace(text) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 32..65535) code.toChar().toString() else ""
        }
        return text
    }

    private fun normalizeWhitespace(input: String): String {
        return input
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .map { it.replace(Regex("[ \\t\\x0B\\f]+"), " ").trim() }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }
}
