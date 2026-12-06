package com.example

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class AiAttachmentKind {
    IMAGE,
    FILE,
    CLIPBOARD
}

data class AiAttachmentData(
    val id: String = UUID.randomUUID().toString(),
    val kind: AiAttachmentKind,
    val label: String,
    val mimeType: String,
    val base64Data: String = "",
    val textContent: String = ""
)

data class AiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String,
    val text: String,
    val attachments: List<AiAttachmentData> = emptyList(),
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

data class AiConversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Cuộc trò chuyện mới",
    val isCustomTitle: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<AiChatMessage> = emptyList()
)

object AiChatStore {

    private const val FILE_NAME = "ai_chats_v1.json"
    private const val PENDING_FILE_NAME = "ai_pending_attachments_v1.json"
    private const val KEY_ACTIVE_CONVO_ID = "ai_active_conversation_id"
    private const val MAX_CONVERSATIONS = 40
    private val lock = Any()

    fun loadAll(context: Context): List<AiConversation> {
        synchronized(lock) {
            return readConversationsLocked(context)
                .sortedByDescending { it.updatedAt }
        }
    }

    fun getConversation(context: Context, conversationId: String): AiConversation? {
        synchronized(lock) {
            return readConversationsLocked(context).firstOrNull { it.id == conversationId }
        }
    }

    fun getActiveConversationId(context: Context): String {
        return KeyboardPrefs.prefs(context).getString(KEY_ACTIVE_CONVO_ID, "") ?: ""
    }

    fun setActiveConversationId(context: Context, id: String) {
        KeyboardPrefs.prefs(context).edit().putString(KEY_ACTIVE_CONVO_ID, id).apply()
    }

    fun getOrCreateActiveConversation(context: Context): AiConversation {
        synchronized(lock) {
            val list = readConversationsLocked(context)
            val activeId = getActiveConversationId(context)
            val existing = list.firstOrNull { it.id == activeId }
                ?: list.maxByOrNull { it.updatedAt }
            if (existing != null) {
                setActiveConversationId(context, existing.id)
                return existing
            }
            val created = AiConversation()
            writeConversationsLocked(context, listOf(created))
            setActiveConversationId(context, created.id)
            return created
        }
    }

    fun createNewConversation(context: Context): AiConversation {
        synchronized(lock) {
            val list = readConversationsLocked(context).toMutableList()
            // Reuse existing trailing empty untitled conversation if it is already empty
            val existingEmpty = list.firstOrNull { it.messages.isEmpty() && !it.isCustomTitle }
            if (existingEmpty != null) {
                val bumped = existingEmpty.copy(updatedAt = System.currentTimeMillis())
                list.removeAll { it.id == existingEmpty.id }
                list.add(0, bumped)
                writeConversationsLocked(context, list)
                setActiveConversationId(context, bumped.id)
                return bumped
            }
            val created = AiConversation()
            list.add(0, created)
            writeConversationsLocked(context, list.take(MAX_CONVERSATIONS))
            setActiveConversationId(context, created.id)
            return created
        }
    }

    fun appendMessage(
        context: Context,
        conversationId: String,
        message: AiChatMessage
    ): AiConversation {
        synchronized(lock) {
            val list = readConversationsLocked(context).toMutableList()
            val idx = list.indexOfFirst { it.id == conversationId }
            val current = if (idx >= 0) list.removeAt(idx) else AiConversation(id = conversationId)
            val newMessages = current.messages + message
            val autoTitle = if (!current.isCustomTitle && current.messages.none { it.role == "user" } && message.role == "user") {
                deriveTopicTitle(message.text, message.attachments)
            } else {
                current.title
            }
            val updated = current.copy(
                title = autoTitle,
                updatedAt = System.currentTimeMillis(),
                messages = newMessages
            )
            list.add(0, updated)
            writeConversationsLocked(context, list.take(MAX_CONVERSATIONS))
            setActiveConversationId(context, updated.id)
            return updated
        }
    }

    fun replaceMessageText(
        context: Context,
        conversationId: String,
        messageId: String,
        newText: String,
        isError: Boolean = false
    ): AiConversation? {
        synchronized(lock) {
            val list = readConversationsLocked(context).toMutableList()
            val idx = list.indexOfFirst { it.id == conversationId }
            if (idx < 0) return null
            val convo = list[idx]
            val updatedMessages = convo.messages.map { msg ->
                if (msg.id == messageId) {
                    msg.copy(text = newText, isError = isError, timestamp = System.currentTimeMillis())
                } else {
                    msg
                }
            }
            val updated = convo.copy(
                updatedAt = System.currentTimeMillis(),
                messages = updatedMessages
            )
            list[idx] = updated
            writeConversationsLocked(context, list)
            return updated
        }
    }

    fun removeMessage(
        context: Context,
        conversationId: String,
        messageId: String
    ): AiConversation? {
        synchronized(lock) {
            val list = readConversationsLocked(context).toMutableList()
            val idx = list.indexOfFirst { it.id == conversationId }
            if (idx < 0) return null
            val convo = list[idx]
            val updated = convo.copy(
                updatedAt = System.currentTimeMillis(),
                messages = convo.messages.filterNot { it.id == messageId }
            )
            list[idx] = updated
            writeConversationsLocked(context, list)
            return updated
        }
    }

    fun prepareRegenerateReply(
        context: Context,
        conversationId: String,
        modelMessageId: String
    ): Pair<AiConversation, AiChatMessage>? {
        synchronized(lock) {
            val list = readConversationsLocked(context).toMutableList()
            val idx = list.indexOfFirst { it.id == conversationId }
            if (idx < 0) return null
            val convo = list[idx]
            val msgIdx = convo.messages.indexOfFirst { it.id == modelMessageId }
            if (msgIdx <= 0) return null
            // Find the user message right before this model message
            var userIdx = msgIdx - 1
            while (userIdx >= 0 && convo.messages[userIdx].role != "user") {
                userIdx--
            }
            if (userIdx < 0) return null
            val userMsg = convo.messages[userIdx]
            // Remove the target model reply (and anything after it if regenerating from an earlier turn, or just the target reply cleanly)
            val kept = convo.messages.filterIndexed { i, _ -> i != msgIdx }
            val updated = convo.copy(
                updatedAt = System.currentTimeMillis(),
                messages = kept
            )
            list[idx] = updated
            writeConversationsLocked(context, list)
            return updated to userMsg
        }
    }

    fun renameConversation(
        context: Context,
        conversationId: String,
        newTitle: String
    ): AiConversation? {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return getConversation(context, conversationId)
        synchronized(lock) {
            val list = readConversationsLocked(context).toMutableList()
            val idx = list.indexOfFirst { it.id == conversationId }
            if (idx < 0) return null
            val updated = list[idx].copy(
                title = clean.take(80),
                isCustomTitle = true,
                updatedAt = System.currentTimeMillis()
            )
            list[idx] = updated
            writeConversationsLocked(context, list)
            return updated
        }
    }

    fun deleteConversation(context: Context, conversationId: String) {
        synchronized(lock) {
            val list = readConversationsLocked(context).filterNot { it.id == conversationId }
            writeConversationsLocked(context, list)
            if (getActiveConversationId(context) == conversationId) {
                setActiveConversationId(context, list.maxByOrNull { it.updatedAt }?.id ?: "")
            }
        }
    }

    fun deriveTopicTitle(promptText: String, attachments: List<AiAttachmentData> = emptyList()): String {
        val singleLine = promptText.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        if (singleLine.isNotEmpty()) {
            return if (singleLine.length <= 48) singleLine else singleLine.take(45).trimEnd() + "..."
        }
        val firstAtt = attachments.firstOrNull()
        if (firstAtt != null) {
            return when (firstAtt.kind) {
                AiAttachmentKind.IMAGE -> "Ảnh: ${firstAtt.label}".take(48)
                AiAttachmentKind.FILE -> "Tệp: ${firstAtt.label}".take(48)
                AiAttachmentKind.CLIPBOARD -> firstAtt.label.take(48)
            }
        }
        return "Cuộc trò chuyện mới"
    }

    fun formatRelativeTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diff = (nowMs - timestampMs).coerceAtLeast(0L)
        val mins = diff / 60_000L
        return when {
            mins < 60L -> "$mins phút trước"
            mins < 24L * 60L -> "${mins / 60L} giờ trước"
            else -> "${mins / (24L * 60L)} ngày trước"
        }
    }

    // ------------------------------------------------------------------------
    // Pending Attachment Handoff (Keyboard '+' -> Picker Activity -> Keyboard)
    // ------------------------------------------------------------------------

    fun getPendingAttachments(context: Context): List<AiAttachmentData> {
        synchronized(lock) {
            val file = File(context.cacheDir, PENDING_FILE_NAME)
            if (!file.exists()) return emptyList()
            return try {
                val arr = JSONArray(file.readText(Charsets.UTF_8))
                parseAttachments(arr)
            } catch (_: Throwable) {
                emptyList()
            }
        }
    }

    fun addPendingAttachment(context: Context, item: AiAttachmentData) {
        synchronized(lock) {
            val current = getPendingAttachments(context).toMutableList()
            current.add(item)
            val trimmed = current.takeLast(4)
            writePendingLocked(context, trimmed)
        }
    }

    fun removePendingAttachment(context: Context, id: String) {
        synchronized(lock) {
            val filtered = getPendingAttachments(context).filterNot { it.id == id }
            writePendingLocked(context, filtered)
        }
    }

    fun clearPendingAttachments(context: Context) {
        synchronized(lock) {
            runCatching { File(context.cacheDir, PENDING_FILE_NAME).delete() }
        }
    }

    private fun writePendingLocked(context: Context, list: List<AiAttachmentData>) {
        try {
            val arr = serializeAttachments(list, includeBase64 = true)
            val file = File(context.cacheDir, PENDING_FILE_NAME)
            file.writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------------------
    // JSON Serialization Helpers
    // ------------------------------------------------------------------------

    private fun storeFile(context: Context): File = File(context.filesDir, FILE_NAME)

    internal fun parseConversationsJson(raw: String): List<AiConversation> {
        val arr = JSONArray(raw)
        val result = mutableListOf<AiConversation>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            if (id.isEmpty()) continue
            val title = obj.optString("title", "Cuộc trò chuyện mới").ifBlank { "Cuộc trò chuyện mới" }
            val isCustomTitle = obj.optBoolean("isCustomTitle", false)
            val updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            val msgArr = obj.optJSONArray("messages") ?: JSONArray()
            val msgs = mutableListOf<AiChatMessage>()
            for (j in 0 until msgArr.length()) {
                val mObj = msgArr.optJSONObject(j) ?: continue
                val mId = mObj.optString("id").trim().ifEmpty { UUID.randomUUID().toString() }
                val role = mObj.optString("role", "user")
                val text = mObj.optString("text", "")
                val isError = mObj.optBoolean("isError", false)
                val ts = mObj.optLong("timestamp", updatedAt)
                val atts = mObj.optJSONArray("attachments")?.let { parseAttachments(it) } ?: emptyList()
                msgs.add(AiChatMessage(mId, role, text, atts, isError, ts))
            }
            result.add(AiConversation(id, title, isCustomTitle, updatedAt, msgs))
        }
        return result
    }

    internal fun serializeConversationsJson(list: List<AiConversation>): String {
        val arr = JSONArray()
        for (c in list) {
            val msgArr = JSONArray()
            for (m in c.messages) {
                msgArr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("role", m.role)
                        .put("text", m.text)
                        .put("isError", m.isError)
                        .put("timestamp", m.timestamp)
                        .put("attachments", serializeAttachments(m.attachments, includeBase64 = false))
                )
            }
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("title", c.title)
                    .put("isCustomTitle", c.isCustomTitle)
                    .put("updatedAt", c.updatedAt)
                    .put("messages", msgArr)
            )
        }
        return arr.toString()
    }

    private fun parseAttachments(arr: JSONArray): List<AiAttachmentData> {
        val list = mutableListOf<AiAttachmentData>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim().ifEmpty { UUID.randomUUID().toString() }
            val kindStr = obj.optString("kind", AiAttachmentKind.FILE.name)
            val kind = AiAttachmentKind.values().firstOrNull { it.name == kindStr } ?: AiAttachmentKind.FILE
            val label = obj.optString("label", "")
            val mime = obj.optString("mimeType", "text/plain")
            val b64 = obj.optString("base64Data", "")
            val text = obj.optString("textContent", "")
            list.add(AiAttachmentData(id, kind, label, mime, b64, text))
        }
        return list
    }

    private fun serializeAttachments(list: List<AiAttachmentData>, includeBase64: Boolean): JSONArray {
        val arr = JSONArray()
        for (a in list) {
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("kind", a.kind.name)
                    .put("label", a.label)
                    .put("mimeType", a.mimeType)
                    .put("base64Data", if (includeBase64) a.base64Data else "")
                    .put("textContent", a.textContent.take(24_000))
            )
        }
        return arr
    }

    private fun readConversationsLocked(context: Context): List<AiConversation> {
        val file = storeFile(context)
        if (!file.exists()) return emptyList()
        return try {
            parseConversationsJson(file.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun writeConversationsLocked(context: Context, list: List<AiConversation>) {
        try {
            val file = storeFile(context)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(serializeConversationsJson(list), Charsets.UTF_8)
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        } catch (_: Throwable) {
        }
    }
}
