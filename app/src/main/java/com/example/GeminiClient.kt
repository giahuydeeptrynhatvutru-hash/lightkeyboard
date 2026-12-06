package com.example

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

object GeminiClient {

    class CancelHandle {
        @Volatile
        var isCancelled: Boolean = false
            private set

        @Volatile
        internal var activeConnection: HttpURLConnection? = null

        fun cancel() {
            isCancelled = true
            val conn = activeConnection
            if (conn != null) {
                Thread {
                    try {
                        conn.disconnect()
                    } catch (_: Throwable) {
                    }
                }.apply { isDaemon = true }.start()
            }
        }
    }

    data class ChatTurn(
        val role: String,
        val text: String,
        val attachments: List<AiAttachmentData> = emptyList()
    )

    private const val GEMINI_FAST_MODEL = KeyboardPrefs.DEFAULT_GEMINI_MODEL
    private val TRANSLATE_FAST_MODELS = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash"
    )
    private val NOTEBOOK_MODELS = listOf(
        "gemini-3.5-flash",
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash"
    )
    private val modelsWithoutThinkingBudget = java.util.Collections.synchronizedSet(HashSet<String>())

    init {
        try {
            System.setProperty("http.keepAlive", "true")
            System.setProperty("http.maxConnections", "6")
        } catch (_: Throwable) {
        }
    }

    fun prewarmConnection() {
        Thread {
            var conn: HttpURLConnection? = null
            try {
                val url = URL("https://generativelanguage.googleapis.com/")
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"
                    connectTimeout = 3500
                    readTimeout = 3500
                    setRequestProperty("Connection", "keep-alive")
                }
                conn.connect()
                runCatching { conn.responseCode }
            } catch (_: Throwable) {
            } finally {
                runCatching { conn?.inputStream?.close() }
                runCatching { conn?.errorStream?.close() }
            }
        }.apply { isDaemon = true }.start()
    }

    fun translateFast(
        apiKey: String,
        text: String,
        sourceLang: String,
        targetLang: String,
        cancelHandle: CancelHandle? = null
    ): Result<String> {
        if (cancelHandle?.isCancelled == true) {
            return Result.failure(Exception("Đã dừng tạo phản hồi."))
        }
        val prompt = buildCompactTranslatePrompt(text, sourceLang, targetLang)
        val contentsArr = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))
        )

        var lastError: Throwable? = null
        for ((idx, candidate) in TRANSLATE_FAST_MODELS.withIndex()) {
            if (cancelHandle?.isCancelled == true) {
                return Result.failure(Exception("Đã dừng tạo phản hồi."))
            }
            val useZeroThinking = candidate !in modelsWithoutThinkingBudget
            val payload = buildTranslatePayload(contentsArr, includeZeroThinking = useZeroThinking)
            val attempt = postGenerateContent(
                modelId = candidate,
                apiKey = apiKey,
                payload = payload,
                connectTimeoutMs = 4500,
                readTimeoutMs = 8000,
                cancelHandle = cancelHandle
            )
            if (attempt.isSuccess || cancelHandle?.isCancelled == true) return attempt
            val msg = attempt.exceptionOrNull()?.message ?: ""
            if (useZeroThinking && (msg.contains("thinking", ignoreCase = true) || msg.contains("HTTP 400"))) {
                modelsWithoutThinkingBudget.add(candidate)
                val retryNoThink = postGenerateContent(
                    modelId = candidate,
                    apiKey = apiKey,
                    payload = buildTranslatePayload(contentsArr, includeZeroThinking = false),
                    connectTimeoutMs = 4500,
                    readTimeoutMs = 8000,
                    cancelHandle = cancelHandle
                )
                if (retryNoThink.isSuccess || cancelHandle?.isCancelled == true) return retryNoThink
                lastError = retryNoThink.exceptionOrNull()
            } else {
                lastError = attempt.exceptionOrNull()
                if (!isRetryableModelError(msg)) {
                    return Result.failure(Exception(formatFriendlyError(msg)))
                }
            }
            if (idx < TRANSLATE_FAST_MODELS.lastIndex) {
                try {
                    Thread.sleep(60L)
                } catch (_: InterruptedException) {
                    return Result.failure(Exception("Đã dừng tạo phản hồi."))
                }
            }
        }
        val finalMsg = lastError?.message ?: "Lỗi dịch văn bản."
        return Result.failure(Exception(formatFriendlyError(finalMsg)))
    }

    private fun buildTranslatePayload(contentsArr: JSONArray, includeZeroThinking: Boolean): String {
        val genCfg = JSONObject()
            .put("temperature", 0.05)
            .put("topP", 0.85)
            .put("maxOutputTokens", 256)
        if (includeZeroThinking) {
            genCfg.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        }
        return JSONObject()
            .put("contents", contentsArr)
            .put("generationConfig", genCfg)
            .toString()
    }

    fun buildCompactTranslatePrompt(text: String, sourceLang: String, targetLang: String): String {
        val srcTag = if (sourceLang == "Tự phát hiện" || sourceLang == "Phát hiện ngôn ngữ") {
            "auto"
        } else {
            sourceLang
        }
        return "Translate ($srcTag -> $targetLang). If already in $targetLang and source is auto, translate to Vietnamese (or English if text is Vietnamese). Output translation only:\n$text"
    }

    fun generateChatContent(
        apiKey: String,
        modelId: String,
        turns: List<ChatTurn>,
        systemInstruction: String? = null,
        temperature: Double? = null,
        maxOutputTokens: Int = 8192,
        cancelHandle: CancelHandle? = null
    ): Result<String> {
        val contentsArr = JSONArray()
        for (turn in turns) {
            val partsArr = JSONArray()
            for (att in turn.attachments) {
                when {
                    att.base64Data.isNotBlank() &&
                        (att.mimeType.startsWith("image/") || att.mimeType == "application/pdf") -> {
                        partsArr.put(
                            JSONObject().put(
                                "inline_data",
                                JSONObject()
                                    .put("mime_type", att.mimeType)
                                    .put("data", att.base64Data)
                            )
                        )
                    }
                    att.textContent.isNotBlank() -> {
                        val header = when (att.kind) {
                            AiAttachmentKind.FILE -> "[Tệp đính kèm: ${att.label}]"
                            AiAttachmentKind.CLIPBOARD -> "[Nội dung Clipboard]"
                            AiAttachmentKind.IMAGE -> "[Ảnh: ${att.label}]"
                        }
                        partsArr.put(JSONObject().put("text", "$header\n${att.textContent}"))
                    }
                }
            }
            if (turn.text.isNotBlank() || partsArr.length() == 0) {
                partsArr.put(JSONObject().put("text", turn.text))
            }
            contentsArr.put(
                JSONObject()
                    .put("role", turn.role)
                    .put("parts", partsArr)
            )
        }

        val payloadObj = JSONObject().put("contents", contentsArr)
        if (!systemInstruction.isNullOrBlank()) {
            payloadObj.put(
                "system_instruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemInstruction))
                )
            )
        }
        val genCfg = JSONObject().put("maxOutputTokens", maxOutputTokens)
        if (temperature != null) {
            genCfg.put("temperature", temperature)
        }
        payloadObj.put("generationConfig", genCfg)

        val payload = payloadObj.toString()
        if (cancelHandle?.isCancelled == true) {
            return Result.failure(Exception("Đã dừng tạo phản hồi."))
        }

        val modelsToTry = (listOf(modelId.ifBlank { GEMINI_FAST_MODEL }) + NOTEBOOK_MODELS).distinct()
        var lastError: Throwable? = null
        for ((idx, candidate) in modelsToTry.withIndex()) {
            if (cancelHandle?.isCancelled == true) {
                return Result.failure(Exception("Đã dừng tạo phản hồi."))
            }
            val attemptTimeoutMs = if (idx < modelsToTry.lastIndex && candidate == "gemini-3.8-flash") {
                22000
            } else {
                35000
            }
            val attempt = postGenerateContent(candidate, apiKey, payload, readTimeoutMs = attemptTimeoutMs, cancelHandle = cancelHandle)
            if (attempt.isSuccess || cancelHandle?.isCancelled == true) return attempt
            val msg = attempt.exceptionOrNull()?.message ?: ""
            lastError = attempt.exceptionOrNull()
            if (!isRetryableModelError(msg)) {
                return Result.failure(Exception(formatFriendlyError(msg)))
            }
            if (idx < modelsToTry.lastIndex) {
                try {
                    Thread.sleep(250L)
                } catch (_: InterruptedException) {
                    return Result.failure(Exception("Đã dừng tạo phản hồi."))
                }
            }
        }
        val finalMsg = lastError?.message ?: "Không gọi được mô hình Gemini."
        return Result.failure(Exception(formatFriendlyError(finalMsg)))
    }

    private fun isRetryableModelError(msg: String): Boolean {
        return msg.contains("HTTP 404") ||
            msg.contains("HTTP 429") ||
            msg.contains("HTTP 500") ||
            msg.contains("HTTP 502") ||
            msg.contains("HTTP 503") ||
            msg.contains("HTTP 504") ||
            msg.contains("quá thời gian", ignoreCase = true) ||
            msg.contains("timeout", ignoreCase = true) ||
            msg.contains("timed out", ignoreCase = true) ||
            msg.contains("connection reset", ignoreCase = true) ||
            msg.contains("not found", ignoreCase = true) ||
            msg.contains("not supported", ignoreCase = true) ||
            msg.contains("high demand", ignoreCase = true) ||
            msg.contains("overloaded", ignoreCase = true) ||
            msg.contains("unavailable", ignoreCase = true) ||
            msg.contains("resource exhausted", ignoreCase = true)
    }

    internal fun formatFriendlyError(raw: String): String {
        val m = raw.trim()
        return when {
            m.contains("quá thời gian", ignoreCase = true) || m.contains("timeout", ignoreCase = true) || m.contains("timed out", ignoreCase = true) ->
                "Kết nối tới model bị quá thời gian. Bạn hãy thử chọn Gemini 3.5 Flash trong Cài đặt hoặc thử lại sau vài giây."
            m.contains("HTTP 503") || m.contains("high demand", ignoreCase = true) || m.contains("overloaded", ignoreCase = true) ->
                "Máy chủ Gemini đang quá tải tạm thời (503). Hãy thử lại sau vài giây hoặc đổi model khác."
            m.contains("HTTP 429") || m.contains("quota", ignoreCase = true) || m.contains("resource exhausted", ignoreCase = true) ->
                "Đã vượt giới hạn lượt gọi tạm thời (429). Vui lòng đợi một lát rồi thử lại."
            m.contains("HTTP 401") || m.contains("HTTP 403") || m.contains("API key", ignoreCase = true) ->
                "API key không hợp lệ hoặc chưa được cấp quyền. Hãy kiểm tra lại API key trong ứng dụng LightKeyboard."
            m.contains("HTTP 500") || m.contains("HTTP 502") || m.contains("HTTP 504") ->
                "Máy chủ Gemini gặp sự cố kết nối tạm thời. Vui lòng thử lại."
            else -> m
        }
    }

    fun generateContent(
        apiKey: String,
        messages: List<Pair<String, String>>,
        systemInstruction: String? = null,
        preferReasoningModel: Boolean = false,
        temperature: Double? = null,
        maxOutputTokens: Int = 8192,
        cancelHandle: CancelHandle? = null
    ): Result<String> {
        val turns = messages.map { (role, text) -> ChatTurn(role = role, text = text) }
        val chosenModel = GEMINI_FAST_MODEL
        return generateChatContent(
            apiKey = apiKey,
            modelId = chosenModel,
            turns = turns,
            systemInstruction = systemInstruction,
            temperature = temperature,
            maxOutputTokens = maxOutputTokens,
            cancelHandle = cancelHandle
        )
    }

    fun extractPdfPagesImages(
        apiKey: String,
        fileName: String,
        startPage: Int,
        endPage: Int,
        totalPages: Int,
        base64Jpegs: List<String>
    ): Result<String> {
        val partsArr = JSONArray()
        for ((offset, b64) in base64Jpegs.withIndex()) {
            val pageNum = startPage + offset
            partsArr.put(JSONObject().put("text", "Ảnh trang $pageNum/$totalPages:"))
            partsArr.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "image/jpeg")
                        .put("data", b64)
                )
            )
        }
        partsArr.put(
            JSONObject().put(
                "text",
                """
                Bạn đang đọc tài liệu PDF "$fileName" từ Trang $startPage đến Trang $endPage (trên tổng $totalPages trang).
                Hãy trích xuất ĐẦY ĐỦ 100% nội dung chữ xuất hiện trên từng trang ảnh phía trên theo đúng thứ tự:
                - Bắt buộc bắt đầu mỗi trang bằng dòng tiêu đề riêng: [Trang X]
                - Chép đầy đủ: tiêu đề slide/mục, mọi gạch đầu dòng, câu giải thích, ví dụ, bảng biểu, ghi chú, chữ trong sơ đồ/hộp thoại và toàn bộ câu hỏi ôn tập / bài tập (giữ nguyên số câu như Câu 1, Câu 2...).
                - Giữ nguyên tiếng Việt có dấu chính xác, tuyệt đối KHÔNG tóm tắt hay lược bỏ bớt chữ ở bất kỳ trang nào.
                """.trimIndent()
            )
        )

        val msgObj = JSONObject()
            .put("role", "user")
            .put("parts", partsArr)
        val genCfg = JSONObject()
            .put("temperature", 0.1)
            .put("maxOutputTokens", 65536)
        val payloadObj = JSONObject()
            .put("contents", JSONArray().put(msgObj))
            .put("generationConfig", genCfg)

        return postGenerateContentWithFallback(apiKey, payloadObj.toString(), readTimeoutMs = 75000)
    }

    fun extractPdfText(
        apiKey: String,
        base64Pdf: String,
        fileName: String
    ): Result<String> {
        val partsArr = JSONArray()
            .put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "application/pdf")
                        .put("data", base64Pdf)
                )
            )
            .put(
                JSONObject().put(
                    "text",
                    """
                    Hãy trích xuất TOÀN BỘ 100% nội dung văn bản từ trang đầu tiên đến trang cuối cùng của tệp PDF "$fileName".
                    - Bắt buộc đánh dấu từng trang bằng [Trang 1], [Trang 2], ... ở đầu mỗi trang.
                    - Ghi đầy đủ tiêu đề, nội dung chi tiết, danh sách, bảng, chữ trong sơ đồ và toàn bộ phần câu hỏi ôn tập / kết luận ở cuối tài liệu.
                    - Giữ nguyên ngôn ngữ và dấu tiếng Việt gốc. Tuyệt đối không tóm tắt, không dừng giữa chừng, không thêm bình luận ngoài tài liệu.
                    """.trimIndent()
                )
            )

        val msgObj = JSONObject()
            .put("role", "user")
            .put("parts", partsArr)
        val genCfg = JSONObject()
            .put("temperature", 0.1)
            .put("maxOutputTokens", 65536)
        val payloadObj = JSONObject()
            .put("contents", JSONArray().put(msgObj))
            .put("generationConfig", genCfg)

        return postGenerateContentWithFallback(apiKey, payloadObj.toString(), readTimeoutMs = 90000)
    }

    private fun postGenerateContentWithFallback(
        apiKey: String,
        payload: String,
        readTimeoutMs: Int
    ): Result<String> {
        var lastError: Throwable? = null
        for ((idx, candidate) in NOTEBOOK_MODELS.withIndex()) {
            val attempt = postGenerateContent(candidate, apiKey, payload, readTimeoutMs = readTimeoutMs)
            if (attempt.isSuccess) return attempt
            val msg = attempt.exceptionOrNull()?.message ?: ""
            lastError = attempt.exceptionOrNull()
            if (!isRetryableModelError(msg)) {
                return Result.failure(Exception(formatFriendlyError(msg)))
            }
            if (idx < NOTEBOOK_MODELS.lastIndex) {
                try {
                    Thread.sleep(250L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
        val finalMsg = lastError?.message ?: "Không gọi được mô hình Gemini."
        return Result.failure(Exception(formatFriendlyError(finalMsg)))
    }

    private fun postGenerateContent(
        modelId: String,
        apiKey: String,
        payload: String,
        readTimeoutMs: Int,
        connectTimeoutMs: Int = 12000,
        cancelHandle: CancelHandle? = null
    ): Result<String> {
        var conn: HttpURLConnection? = null
        return try {
            if (cancelHandle?.isCancelled == true) {
                return Result.failure(Exception("Đã dừng tạo phản hồi."))
            }
            val url = URL(
                "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent?key=$apiKey"
            )
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Connection", "keep-alive")
            }
            cancelHandle?.activeConnection = conn
            if (cancelHandle?.isCancelled == true) {
                return Result.failure(Exception("Đã dừng tạo phản hồi."))
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload)
                writer.flush()
            }

            if (cancelHandle?.isCancelled == true) {
                return Result.failure(Exception("Đã dừng tạo phản hồi."))
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = if (stream != null) {
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            } else {
                ""
            }

            if (cancelHandle?.isCancelled == true) {
                return Result.failure(Exception("Đã dừng tạo phản hồi."))
            }

            if (code !in 200..299) {
                val apiError = try {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                } catch (_: Exception) {
                    null
                }
                val fallback = if (body.isNotBlank()) "Lỗi HTTP $code: ${body.take(180)}" else "Lỗi HTTP $code"
                return Result.failure(
                    Exception(apiError?.takeIf { it.isNotBlank() }?.let { "HTTP $code: $it" } ?: fallback)
                )
            }

            val json = JSONObject(body)
            val candidates = json.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                return Result.failure(Exception("Gemini không trả về nội dung."))
            }
            val parts = candidates.getJSONObject(0)
                .optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return Result.failure(Exception("Phản hồi không hợp lệ từ Gemini."))

            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val partText = parts.getJSONObject(i).optString("text", "")
                if (partText.isNotEmpty()) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append(partText)
                }
            }
            val resultText = sb.toString().trim()
            if (resultText.isEmpty()) {
                Result.failure(Exception("Phản hồi AI trống."))
            } else {
                Result.success(resultText)
            }
        } catch (_: UnknownHostException) {
            Result.failure(Exception("Không có kết nối mạng."))
        } catch (_: SocketTimeoutException) {
            Result.failure(Exception("Kết nối tới Gemini bị quá thời gian."))
        } catch (e: Exception) {
            if (cancelHandle?.isCancelled == true) {
                Result.failure(Exception("Đã dừng tạo phản hồi."))
            } else {
                Result.failure(Exception(e.message ?: "Lỗi kết nối API."))
            }
        } finally {
            if (cancelHandle?.activeConnection === conn) {
                cancelHandle?.activeConnection = null
            }
            conn?.disconnect()
        }
    }

    fun buildNotebookLmSystemInstruction(selectedSourceTitles: List<String>): String {
        val listStr = selectedSourceTitles.joinToString(", ")
        return """
            Bạn là trợ lý nghiên cứu NotebookLM chuyên sâu tích hợp trong bàn phím LightKeyboard.
            Các nguồn người dùng đang tích chọn: [$listStr].

            NGUYÊN TẮC TRẢ LỜI GIỐNG NOTEBOOKLM:
            1. ĐỘ CHÍNH XÁC TUYỆT ĐỐI: CHỈ sử dụng thông tin có thật trong phần <SOURCES>. Tuyệt đối không bịa đặt hoặc đưa kiến thức ngoài nguồn vào.
            2. TỔNG HỢP ĐA TRANG & GIẢI THÍCH SÂU (QUAN TRỌNG):
               - Không được trả lời cộc lốc bằng vài từ khoá cụt ngủn!
               - Khi một câu hỏi (ví dụ câu hỏi ôn tập, danh sách khái niệm, quy trình) nhắc tới các đề mục ở một trang và phần giải thích/định nghĩa/ví dụ nằm ở các trang khác trong <SOURCES>, HÃY tổng hợp và ghép nối đầy đủ cả hai để giải thích rõ ràng từng ý (ví dụ: "• **Tên ý**: Giải thích đầy đủ bản chất, mục đích, điều kiện hoặc ví dụ theo tài liệu [Tên nguồn • Trang X]").
            3. TRÌNH BÀY SẠCH ĐẸP, DỄ ĐỌC:
               - Mở đầu bằng 1 câu dẫn ngắn gọn trả lời thẳng câu hỏi.
               - Trình bày các luận điểm bằng `• **Tiêu đề ý**: Nội dung giải thích chi tiết...`
               - Đặt trích dẫn chính xác ở cuối mỗi ý hoặc đoạn dưới dạng `[Tên nguồn • Trang X]` (hoặc `[Tên nguồn]` nếu nguồn không đánh số trang).
            4. XỬ LÝ KHI THIẾU THÔNG TIN:
               - Nếu phần được hỏi thực sự không có trong <SOURCES>, hãy nói rõ cụ thể phần nào chưa có trong nguồn đã chọn (tránh chung chung) và nếu có nội dung gần liên quan trong nguồn thì tóm tắt ngắn gọn phần hiện có để người dùng nắm được phạm vi tài liệu.
            5. Ngôn ngữ trả lời: Tiếng Việt tự nhiên, mạch lạc, học thuật nhưng dễ hiểu trên màn hình điện thoại.
        """.trimIndent()
    }

    fun buildTranslatePrompt(text: String, sourceLang: String, targetLang: String): String {
        val sourceRule = if (sourceLang == "Tự phát hiện") {
            "Tự phát hiện ngôn ngữ nguồn"
        } else {
            "Ngôn ngữ nguồn là $sourceLang"
        }
        return """
            $sourceRule. Hãy dịch đoạn văn bản sau sang $targetLang thật tự nhiên và chính xác.
            Nếu văn bản đã ở $targetLang và người dùng chọn Tự phát hiện, hãy dịch sang Tiếng Việt (hoặc Tiếng Anh nếu văn bản là Tiếng Việt).
            Chỉ trả về duy nhất bản dịch, không thêm lời giải thích hay dấu ngoặc kép.

            $text
        """.trimIndent()
    }
}
