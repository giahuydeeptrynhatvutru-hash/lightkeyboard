package com.example

import android.text.InputType
import android.view.inputmethod.EditorInfo
import java.text.Normalizer

object TypingIntelligenceEngine {

    data class SuggestionChip(
        val text: String,
        val isEmoji: Boolean = false
    )

    private val viLexicon = listOf(
        "sao", "sau", "sẽ", "không", "có", "của", "và", "là", "được", "trong", "cho", "với", "một",
        "những", "người", "này", "đã", "đang", "khi", "để", "nhiều", "cũng",
        "rất", "tôi", "bạn", "mình", "chúng ta", "anh", "em", "chị", "cảm ơn", "xin chào",
        "xin lỗi", "làm việc", "học tập", "thời gian", "hôm nay", "ngày mai", "hôm qua",
        "buổi sáng", "buổi tối", "chúc mừng", "tuyệt vời", "điện thoại", "bàn phím",
        "ứng dụng", "thông minh", "công việc", "gia đình", "bạn bè", "vui vẻ", "hạnh phúc",
        "thành công", "phát triển", "hệ thống", "tài liệu", "chương trình", "kế hoạch",
        "kiểm tra", "cập nhật", "hoàn thành", "nhắn tin", "gọi điện", "gặp mặt", "ăn cơm",
        "uống nước", "cà phê", "đi làm", "về nhà", "ngủ ngon", "tạm biệt", "hẹn gặp lại",
        "nhưng", "tuy nhiên", "vì vậy", "bởi vì", "nếu", "thì", "mà", "nên", "hoặc",
        "đúng", "sai", "nhanh", "chậm", "mới", "cũ", "đẹp", "tốt", "hay", "biết", "hiểu",
        "muốn", "cần", "nói", "viết", "đọc", "xem", "nghe", "gửi", "nhận", "lưu", "xoá"
    )

    private val enLexicon = listOf(
        "the", "and", "that", "have", "for", "not", "with", "you", "this", "but",
        "from", "they", "will", "would", "there", "their", "what", "about", "which", "when",
        "make", "like", "time", "just", "know", "take", "people", "year", "your", "good",
        "some", "could", "them", "other", "than", "then", "look", "only", "come", "over",
        "think", "also", "work", "first", "well", "even", "want", "because", "these", "give",
        "hello", "thanks", "please", "sorry", "today", "tomorrow", "morning", "night",
        "keyboard", "awesome", "great", "perfect", "meeting", "project", "update", "message",
        "check", "ready", "happy", "amazing", "friend", "family", "coffee", "weekend"
    )

    private val viNextWordMap = mapOf(
        "xin" to listOf("chào", "lỗi", "phép", "cảm ơn"),
        "cảm" to listOf("ơn", "thấy", "nhận", "xúc"),
        "chào" to listOf("bạn", "mọi người", "buổi sáng", "nhé"),
        "không" to listOf("sao", "có", "biết", "thể"),
        "chưa" to listOf("có", "biết", "xong", "được"),
        "đang" to listOf("làm", "đi", "ở", "học"),
        "hôm" to listOf("nay", "qua", "kia"),
        "ngày" to listOf("mai", "hôm nay", "mới", "lễ"),
        "buổi" to listOf("sáng", "trưa", "chiều", "tối"),
        "chúc" to listOf("mừng", "bạn", "ngủ ngon", "may mắn"),
        "tôi" to listOf("đang", "muốn", "cần", "nghĩ"),
        "bạn" to listOf("ơi", "có", "đang", "nhé"),
        "mình" to listOf("đang", "sẽ", "muốn", "cần"),
        "rất" to listOf("vui", "tốt", "hay", "đẹp"),
        "cần" to listOf("gì", "làm", "hỗ trợ", "thêm"),
        "muốn" to listOf("hỏi", "biết", "nói", "xem"),
        "làm" to listOf("việc", "gì", "sao", "xong"),
        "đi" to listOf("làm", "học", "chơi", "ăn"),
        "ăn" to listOf("cơm", "trưa", "tối", "gì"),
        "ngủ" to listOf("ngon", "sớm", "chưa"),
        "hẹn" to listOf("gặp lại", "bạn", "ngày mai"),
        "cả" to listOf("nhà", "tuần", "ngày"),
        "tất" to listOf("cả", "nhiên", "yếu"),
        "vì" to listOf("vậy", "sao", "thế"),
        "tuy" to listOf("nhiên", "vậy", "rằng"),
        "bởi" to listOf("vì", "thế", "vậy")
    )

    private val enNextWordMap = mapOf(
        "thank" to listOf("you", "you so much", "god"),
        "how" to listOf("are", "about", "much", "long"),
        "are" to listOf("you", "we", "they"),
        "good" to listOf("morning", "night", "luck", "job"),
        "see" to listOf("you", "ya", "later"),
        "let" to listOf("me", "us", "know"),
        "i" to listOf("am", "have", "will", "think"),
        "do" to listOf("you", "not", "it"),
        "please" to listOf("let", "send", "check", "help"),
        "happy" to listOf("birthday", "weekend", "day"),
        "looking" to listOf("forward", "for", "good")
    )

    private data class LexiconEntry(
        val text: String,
        val lower: String,
        val asciiLower: String
    )

    private val combiningMarksRegex = Regex("\\p{InCombiningDiacriticalMarks}+")

    private val viLexiconEntries: List<LexiconEntry> = viLexicon.map { word ->
        val lower = word.lowercase()
        LexiconEntry(text = word, lower = lower, asciiLower = stripAccents(lower))
    }

    private val enLexiconEntries: List<LexiconEntry> = enLexicon.map { word ->
        val lower = word.lowercase()
        LexiconEntry(text = word, lower = lower, asciiLower = lower)
    }

    private val emojiMap = mapOf(
        "cười" to listOf("😂", "😄"),
        "haha" to listOf("😂", "🤣"),
        "vui" to listOf("😄", "🥳"),
        "hạnh phúc" to listOf("🥰", "💖"),
        "yêu" to listOf("❤️", "😍"),
        "thương" to listOf("🥰", "❤️"),
        "tim" to listOf("❤️", "💕"),
        "cảm ơn" to listOf("🙏", "💖"),
        "ơn" to listOf("🙏", "💐"),
        "chào" to listOf("👋", "😊"),
        "buồn" to listOf("😢", "😔"),
        "khóc" to listOf("😭", "😢"),
        "giận" to listOf("😠", "😤"),
        "ngủ" to listOf("😴", "🌙"),
        "tối" to listOf("🌙", "✨"),
        "sáng" to listOf("☀️", "🌅"),
        "nắng" to listOf("☀️", "😎"),
        "mưa" to listOf("🌧️", "☔"),
        "cơm" to listOf("🍚", "😋"),
        "ăn" to listOf("🍜", "😋"),
        "cà phê" to listOf("☕", "😌"),
        "trà" to listOf("🧋", "🍵"),
        "mừng" to listOf("🎉", "🥳"),
        "sinh nhật" to listOf("🎂", "🎉"),
        "hoa" to listOf("🌸", "💐"),
        "lửa" to listOf("🔥", "⚡"),
        "tuyệt" to listOf("👍", "🔥"),
        "ok" to listOf("👌", "👍"),
        "được" to listOf("👍", "✅"),
        "tiền" to listOf("💸", "💰"),
        "học" to listOf("📚", "✍️"),
        "sách" to listOf("📖", "📚"),
        "nhạc" to listOf("🎵", "🎧"),
        "xe" to listOf("🚗", "🛵"),
        "nhà" to listOf("🏠", "🏡"),
        "làm" to listOf("💼", "💻"),
        // English keywords
        "happy" to listOf("😄", "🎉"),
        "love" to listOf("❤️", "😍"),
        "thanks" to listOf("🙏", "💖"),
        "thank" to listOf("🙏", "😊"),
        "hello" to listOf("👋", "😊"),
        "hi" to listOf("👋", "😄"),
        "sad" to listOf("😢", "😔"),
        "sleep" to listOf("😴", "🌙"),
        "good" to listOf("👍", "✨"),
        "great" to listOf("🔥", "👏"),
        "coffee" to listOf("☕", "🌞"),
        "food" to listOf("🍕", "🍔"),
        "fire" to listOf("🔥", "💥"),
        "music" to listOf("🎵", "🎶"),
        "birthday" to listOf("🎂", "🎉"),
        "star" to listOf("⭐", "✨")
    )

    fun isNumericEditor(editorInfo: EditorInfo?): Boolean {
        val inputType = editorInfo?.inputType ?: 0
        val cls = inputType and InputType.TYPE_MASK_CLASS
        return cls == InputType.TYPE_CLASS_NUMBER ||
            cls == InputType.TYPE_CLASS_PHONE ||
            cls == InputType.TYPE_CLASS_DATETIME
    }

    fun shouldSuppressSuggestions(editorInfo: EditorInfo?): Boolean {
        if (isNumericEditor(editorInfo)) return true
        val inputType = editorInfo?.inputType ?: 0
        if ((inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) return true
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_URI
    }

    fun shouldAutoCapitalize(beforeCursor: String, editorInfo: EditorInfo?): Boolean {
        val inputType = editorInfo?.inputType ?: 0
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE) return false
        if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_URI
        ) {
            return false
        }

        if (beforeCursor.isEmpty()) return true
        if (beforeCursor.last() == '\n') return true

        val trimmedEnd = beforeCursor.trimEnd { it == ' ' || it == '\t' }
        val hasTrailingSpace = trimmedEnd.length < beforeCursor.length
        if (hasTrailingSpace && trimmedEnd.isNotEmpty()) {
            val punct = trimmedEnd.last()
            if (punct == '.' || punct == '!' || punct == '?') {
                return true
            }
        }
        return false
    }

    fun predictSuggestions(
        currentWord: String,
        previousWord: String,
        isVietnamese: Boolean,
        nextWordEnabled: Boolean,
        emojiEnabled: Boolean
    ): List<SuggestionChip> {
        val result = ArrayList<SuggestionChip>(4)
        val seenText = HashSet<String>(6)

        fun addWord(word: String) {
            val clean = word.trim()
            if (clean.isEmpty()) return
            if (seenText.add(clean.lowercase())) {
                result.add(SuggestionChip(text = clean, isEmoji = false))
            }
        }

        fun addEmojisForKeyword(keyword: String) {
            if (!emojiEnabled) return
            val keyLower = keyword.trim().lowercase()
            if (keyLower.isEmpty()) return
            val hits = emojiMap[keyLower] ?: emojiMap[stripAccents(keyLower)] ?: return
            for (em in hits) {
                if (seenText.add(em)) {
                    result.add(SuggestionChip(text = em, isEmoji = true))
                    if (result.count { it.isEmoji } >= 2) break
                }
            }
        }

        val curTrim = currentWord.trim()
        val prevTrim = previousWord.trim()

        if (curTrim.isNotEmpty()) {
            if (nextWordEnabled) {
                addWord(curTrim)

                val curLower = curTrim.lowercase()
                val curAscii = stripAccents(curLower)
                val entries = if (isVietnamese) viLexiconEntries else enLexiconEntries

                var asciiBackup1: String? = null
                var asciiBackup2: String? = null
                var exactCount = 0

                for (entry in entries) {
                    if (entry.lower == curLower) continue
                    if (entry.lower.startsWith(curLower)) {
                        addWord(preserveCase(curTrim, entry.text))
                        exactCount++
                        if (exactCount >= 2) break
                    } else if (asciiBackup2 == null && entry.asciiLower.startsWith(curAscii)) {
                        if (asciiBackup1 == null) {
                            asciiBackup1 = entry.text
                        } else if (!entry.text.equals(asciiBackup1, ignoreCase = true)) {
                            asciiBackup2 = entry.text
                        }
                    }
                }
                if (result.size < 3 && asciiBackup1 != null) {
                    addWord(preserveCase(curTrim, asciiBackup1))
                }
                if (result.size < 3 && asciiBackup2 != null) {
                    addWord(preserveCase(curTrim, asciiBackup2))
                }
            }
            addEmojisForKeyword(curTrim)
            if (emojiEnabled && result.none { it.isEmoji } && prevTrim.isNotEmpty()) {
                addEmojisForKeyword(prevTrim)
            }
        } else if (prevTrim.isNotEmpty()) {
            if (nextWordEnabled) {
                val prevLower = prevTrim.lowercase()
                val map = if (isVietnamese) viNextWordMap else enNextWordMap
                val nextWords = map[prevLower]
                    ?: if (isVietnamese) enNextWordMap[prevLower] else null
                if (nextWords != null) {
                    for (nw in nextWords) {
                        if (result.count { !it.isEmoji } >= 3) break
                        addWord(nw)
                    }
                }
            }
            addEmojisForKeyword(prevTrim)
        }

        if (result.size > 3) {
            val firstEmoji = result.firstOrNull { it.isEmoji }
            val trimmed = ArrayList<SuggestionChip>(3)
            val wordLimit = if (firstEmoji != null) 2 else 3
            for (chip in result) {
                if (!chip.isEmoji && trimmed.size < wordLimit) {
                    trimmed.add(chip)
                }
            }
            if (firstEmoji != null && trimmed.size < 3) {
                trimmed.add(firstEmoji)
            }
            return trimmed
        }
        return result
    }

    private fun preserveCase(source: String, replacement: String): String {
        if (source.all { it.isUpperCase() } && source.length > 1) {
            return replacement.uppercase()
        }
        if (source.firstOrNull()?.isUpperCase() == true) {
            return replacement.replaceFirstChar { it.uppercaseChar() }
        }
        return replacement
    }

    private fun stripAccents(s: String): String {
        var needsNorm = false
        for (i in s.indices) {
            if (s[i].code > 127) {
                needsNorm = true
                break
            }
        }
        if (!needsNorm) return s
        val nfd = Normalizer.normalize(s, Normalizer.Form.NFD)
        return combiningMarksRegex.replace(nfd, "")
            .replace('đ', 'd')
            .replace('Đ', 'D')
    }
}
