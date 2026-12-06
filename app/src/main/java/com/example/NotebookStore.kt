package com.example

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.UUID

enum class SourceType(val badge: String) {
    PDF("PDF"),
    DOCX("DOCX"),
    TXT("TXT"),
    URL("WEB")
}

data class NotebookSource(
    val id: String,
    val title: String,
    val type: SourceType,
    val originLabel: String,
    val extractedText: String,
    val selected: Boolean = true,
    val addedAt: Long = System.currentTimeMillis()
)

data class NotebookSnapshot(
    val sources: List<NotebookSource>
)

data class GroundedContext(
    val selectedSourceCount: Int,
    val sourceTitles: List<String>,
    val formattedContext: String
)

object NotebookStore {

    private const val FILE_NAME = "notebook_store_v1.json"
    private val lock = Any()

    fun load(context: Context): NotebookSnapshot {
        synchronized(lock) {
            return readLocked(context)
        }
    }

    fun addSource(
        context: Context,
        title: String,
        type: SourceType,
        originLabel: String,
        extractedText: String
    ): NotebookSource {
        synchronized(lock) {
            val snap = readLocked(context)
            val cleanTitle = title.trim().ifEmpty { "Nguồn không tên" }
            val src = NotebookSource(
                id = UUID.randomUUID().toString(),
                title = cleanTitle,
                type = type,
                originLabel = originLabel.trim(),
                extractedText = extractedText.trim(),
                selected = true,
                addedAt = System.currentTimeMillis()
            )
            val filtered = snap.sources.filterNot {
                it.type == type && it.title.equals(cleanTitle, ignoreCase = true)
            }
            writeLocked(context, NotebookSnapshot(listOf(src) + filtered))
            return src
        }
    }

    fun deleteSource(context: Context, sourceId: String) {
        synchronized(lock) {
            val snap = readLocked(context)
            writeLocked(context, NotebookSnapshot(snap.sources.filterNot { it.id == sourceId }))
        }
    }

    fun setSourceSelected(context: Context, sourceId: String, selected: Boolean) {
        synchronized(lock) {
            val snap = readLocked(context)
            val updated = snap.sources.map {
                if (it.id == sourceId) it.copy(selected = selected) else it
            }
            writeLocked(context, NotebookSnapshot(updated))
        }
    }

    fun setAllSelected(context: Context, selected: Boolean) {
        synchronized(lock) {
            val snap = readLocked(context)
            val updated = snap.sources.map { it.copy(selected = selected) }
            writeLocked(context, NotebookSnapshot(updated))
        }
    }

    // ------------------------------------------------------------------------
    // Pure Grounded Context Builder (Testable on JVM without Android Context)
    // ------------------------------------------------------------------------

    fun buildGroundedContext(
        snapshot: NotebookSnapshot,
        query: String,
        maxTotalChars: Int = 160_000,
        conversationContext: String = ""
    ): GroundedContext {
        val selectedSources = snapshot.sources.filter { it.selected && it.extractedText.isNotBlank() }
        if (selectedSources.isEmpty()) {
            return GroundedContext(
                selectedSourceCount = 0,
                sourceTitles = emptyList(),
                formattedContext = ""
            )
        }

        // Fast path: if all selected sources fit comfortably inside Gemini's context window,
        // pass 100% of every selected source intact so cross-page synthesis & follow-ups never drop details.
        val totalRawChars = selectedSources.sumOf { it.extractedText.length + 96 }
        if (totalRawChars <= maxTotalChars) {
            val sb = StringBuilder()
            sb.append("<SOURCES>\n")
            for (src in selectedSources) {
                sb.append("=== NGUỒN: ${src.title} (${src.type.badge}) | Toàn bộ tài liệu ===\n")
                sb.append(src.extractedText.trim())
                sb.append("\n\n")
            }
            sb.append("</SOURCES>")
            return GroundedContext(
                selectedSourceCount = selectedSources.size,
                sourceTitles = selectedSources.map { it.title },
                formattedContext = sb.toString()
            )
        }

        // Large-corpus hybrid RAG fallback when selected sources exceed maxTotalChars
        val queryTokens = tokenizeForSearch(query)
        val queryBigrams = extractBigrams(query)
        val historyTokens = tokenizeForSearch(conversationContext)

        data class IndexedChunk(
            val source: NotebookSource,
            val chunkIndex: Int,
            val isEdgeChunk: Boolean,
            val text: String,
            val score: Int
        )

        val edgeChunks = mutableListOf<IndexedChunk>()
        val extraChunks = mutableListOf<IndexedChunk>()

        for (src in selectedSources) {
            val chunks = splitIntoChunks(src.extractedText, chunkSize = 2400, overlap = 300)
            val lastIdx = chunks.lastIndex
            for (i in chunks.indices) {
                val cText = chunks[i]
                val isEdge = (i == 0 || i == lastIdx)
                val s = scoreChunk(
                    chunkText = cText,
                    title = src.title,
                    queryTokens = queryTokens,
                    queryBigrams = queryBigrams,
                    historyTokens = historyTokens,
                    isEdge = isEdge
                )
                val item = IndexedChunk(src, i, isEdge, cText, s)
                if (isEdge) {
                    edgeChunks.add(item)
                } else {
                    extraChunks.add(item)
                }
            }
        }

        val chosen = mutableListOf<IndexedChunk>()
        val usedKeys = HashSet<String>()
        var remaining = maxTotalChars

        // Always keep opening and closing chunks of each source (overviews, summaries, review questions)
        for (edge in edgeChunks) {
            if (remaining <= 400) break
            val key = "${edge.source.id}#${edge.chunkIndex}"
            if (!usedKeys.add(key)) continue
            val header = "=== NGUỒN: ${edge.source.title} (${edge.source.type.badge}) ===\n"
            val takeText = edge.text.take((remaining - header.length - 40).coerceAtLeast(300))
            chosen.add(edge.copy(text = takeText))
            remaining -= (header.length + takeText.length + 12)
        }

        val rankedExtras = extraChunks.sortedWith(
            compareByDescending<IndexedChunk> { it.score }.thenBy { it.chunkIndex }
        )
        for (chunk in rankedExtras) {
            if (remaining <= 350) break
            val key = "${chunk.source.id}#${chunk.chunkIndex}"
            if (!usedKeys.add(key)) continue
            val header = "=== NGUỒN: ${chunk.source.title} (${chunk.source.type.badge}) [Đoạn ${chunk.chunkIndex + 1}] ===\n"
            if (header.length + 120 > remaining) continue
            val takeText = chunk.text.take((remaining - header.length - 20).coerceAtLeast(150))
            chosen.add(chunk.copy(text = takeText))
            remaining -= (header.length + takeText.length + 12)
        }

        val orderedSourceIds = selectedSources.map { it.id }
        val sortedChosen = chosen.sortedWith(
            compareBy<IndexedChunk> { orderedSourceIds.indexOf(it.source.id) }
                .thenBy { it.chunkIndex }
        )

        val sb = StringBuilder()
        sb.append("<SOURCES>\n")
        for (item in sortedChosen) {
            val partTag = if (item.chunkIndex == 0) "Mở đầu" else "Đoạn ${item.chunkIndex + 1}"
            sb.append("=== NGUỒN: ${item.source.title} (${item.source.type.badge}) | $partTag ===\n")
            sb.append(item.text.trim())
            sb.append("\n\n")
        }
        sb.append("</SOURCES>")

        return GroundedContext(
            selectedSourceCount = selectedSources.size,
            sourceTitles = selectedSources.map { it.title },
            formattedContext = sb.toString()
        )
    }

    private fun splitIntoChunks(text: String, chunkSize: Int, overlap: Int): List<String> {
        val clean = text.trim()
        if (clean.length <= chunkSize) return listOf(clean)

        val chunks = mutableListOf<String>()
        var start = 0
        while (start < clean.length) {
            var end = (start + chunkSize).coerceAtMost(clean.length)
            if (end < clean.length) {
                val nlBreak = clean.lastIndexOf('\n', end)
                val spaceBreak = clean.lastIndexOf(' ', end)
                val bestBreak = maxOf(nlBreak, spaceBreak)
                if (bestBreak > start + chunkSize / 2) {
                    end = bestBreak
                }
            }
            val slice = clean.substring(start, end).trim()
            if (slice.isNotEmpty()) chunks.add(slice)
            if (end >= clean.length) break
            start = (end - overlap).coerceAtLeast(start + 1)
        }
        return chunks
    }

    private fun tokenizeForSearch(input: String): List<String> {
        val normalized = stripAccents(input.lowercase())
        return normalized
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 || (it.isNotEmpty() && it.all { ch -> ch.isDigit() }) }
            .distinct()
    }

    private fun extractBigrams(input: String): List<String> {
        val normalized = stripAccents(input.lowercase())
        val words = normalized.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        if (words.size < 2) return emptyList()
        val bigrams = mutableListOf<String>()
        for (i in 0 until words.lastIndex) {
            bigrams.add("${words[i]} ${words[i + 1]}")
        }
        return bigrams.distinct()
    }

    private fun scoreChunk(
        chunkText: String,
        title: String,
        queryTokens: List<String>,
        queryBigrams: List<String>,
        historyTokens: List<String>,
        isEdge: Boolean
    ): Int {
        if (queryTokens.isEmpty() && historyTokens.isEmpty()) return if (isEdge) 10 else 0
        val haystack = stripAccents((chunkText + " " + title).lowercase())
        var score = 0
        for (bg in queryBigrams) {
            if (haystack.contains(bg)) score += 16
        }
        for (tok in queryTokens) {
            var idx = haystack.indexOf(tok)
            var count = 0
            while (idx >= 0 && count < 6) {
                count++
                idx = haystack.indexOf(tok, idx + tok.length)
            }
            score += count * 6
        }
        for (tok in historyTokens) {
            if (haystack.contains(tok)) score += 2
        }
        if (isEdge) score += 4
        return score
    }

    private fun stripAccents(s: String): String {
        val nfd = Normalizer.normalize(s, Normalizer.Form.NFD)
        return nfd.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')
            .replace('Đ', 'D')
    }

    // ------------------------------------------------------------------------
    // JSON File Persistence (reads legacy topic-tagged files seamlessly)
    // ------------------------------------------------------------------------

    private fun storeFile(context: Context): File = File(context.filesDir, FILE_NAME)

    internal fun parseSnapshotJson(raw: String): NotebookSnapshot {
        val root = JSONObject(raw)
        val sourcesArr = root.optJSONArray("sources") ?: JSONArray()
        val sources = mutableListOf<NotebookSource>()
        for (i in 0 until sourcesArr.length()) {
            val obj = sourcesArr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val title = obj.optString("title").trim()
            val typeStr = obj.optString("type", SourceType.TXT.name)
            val type = SourceType.values().firstOrNull { it.name == typeStr } ?: SourceType.TXT
            val origin = obj.optString("originLabel", "")
            val text = obj.optString("extractedText", "")
            val selected = obj.optBoolean("selected", true)
            val addedAt = obj.optLong("addedAt", System.currentTimeMillis())
            if (id.isNotEmpty() && text.isNotBlank()) {
                sources.add(NotebookSource(id, title, type, origin, text, selected, addedAt))
            }
        }
        return NotebookSnapshot(sources)
    }

    private fun readLocked(context: Context): NotebookSnapshot {
        val file = storeFile(context)
        if (!file.exists()) {
            return NotebookSnapshot(sources = emptyList())
        }
        return try {
            parseSnapshotJson(file.readText(Charsets.UTF_8))
        } catch (_: Throwable) {
            NotebookSnapshot(sources = emptyList())
        }
    }

    private fun writeLocked(context: Context, snapshot: NotebookSnapshot) {
        try {
            val root = JSONObject()
            val sourcesArr = JSONArray()
            for (s in snapshot.sources) {
                sourcesArr.put(
                    JSONObject()
                        .put("id", s.id)
                        .put("title", s.title)
                        .put("type", s.type.name)
                        .put("originLabel", s.originLabel)
                        .put("extractedText", s.extractedText)
                        .put("selected", s.selected)
                        .put("addedAt", s.addedAt)
                )
            }
            root.put("sources", sourcesArr)

            val file = storeFile(context)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        } catch (_: Throwable) {
        }
    }
}
