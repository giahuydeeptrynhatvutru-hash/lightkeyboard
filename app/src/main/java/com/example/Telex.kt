package com.example

object Telex {

    enum class Tone {
        NONE,
        HUYEN, // f
        SAC,   // s
        HOI,   // r
        NGA,   // x
        NANG   // j
    }

    data class CharToken(
        var base: Char, // lowercase base: a, ă, â, e, ê, i, o, ô, ơ, u, ư, y, d, đ, or other
        val isUpper: Boolean,
        var escapedModifier: Boolean = false
    )

    private val telexToneKeys = mapOf(
        'f' to Tone.HUYEN,
        's' to Tone.SAC,
        'r' to Tone.HOI,
        'x' to Tone.NGA,
        'j' to Tone.NANG
    )

    private val modifiedVowels = setOf('ă', 'â', 'ê', 'ô', 'ơ', 'ư')
    private val allVowels = setOf('a', 'ă', 'â', 'e', 'ê', 'i', 'o', 'ô', 'ơ', 'u', 'ư', 'y')
    private val trailingConsonants = setOf('c', 'g', 'h', 'm', 'n', 'p', 't')

    // Map: base lowercase vowel -> [NONE, HUYEN, SAC, HOI, NGA, NANG]
    private val vowelToneTable: Map<Char, String> = mapOf(
        'a' to "aàáảãạ",
        'ă' to "ăằắẳẵặ",
        'â' to "âầấẩẫậ",
        'e' to "eèéẻẽẹ",
        'ê' to "êềếểễệ",
        'i' to "iìíỉĩị",
        'o' to "oòóỏõọ",
        'ô' to "ôồốổỗộ",
        'ơ' to "ơờớởỡợ",
        'u' to "uùúủũụ",
        'ư' to "ưừứửữự",
        'y' to "yỳýỷỹỵ"
    )

    // Precomputed O(1) lookup for decomposing any precomposed Vietnamese char -> (lowercase base, Tone)
    private val decomposedCharMap: Map<Char, Pair<Char, Tone>> = buildMap {
        val tones = Tone.entries
        for ((base, forms) in vowelToneTable) {
            for (idx in forms.indices) {
                val ch = forms[idx]
                val tone = tones[idx]
                put(ch, base to tone)
                val upper = ch.uppercaseChar()
                if (upper != ch) {
                    put(upper, base to tone)
                }
            }
        }
        put('đ', 'đ' to Tone.NONE)
        put('Đ', 'đ' to Tone.NONE)
    }

    /**
     * Stateful Vietnamese Telex syllable session matching Windows Vietnamese Telex behavior:
     * - Incremental tone & circumflex/horn/breve/đ composition (including post-coda edits)
     * - Backspace deletes the trailing rendered character (and strips its tone if the toned vowel itself was deleted),
     *   clearing any double-key escape lock so re-typing a tone key (e.g. "laj" -> Backspace -> "la" + 'j' -> "lạ") works immediately.
     */
    class Session {
        private val tokens = mutableListOf<CharToken>()
        private var activeTone = Tone.NONE
        private var toneEscapedChar: Char? = null

        var currentText: String = ""
            private set

        fun isEmpty(): Boolean = tokens.isEmpty()

        fun clear() {
            tokens.clear()
            activeTone = Tone.NONE
            toneEscapedChar = null
            currentText = ""
        }

        fun attachWord(word: String): String {
            tokens.clear()
            activeTone = Tone.NONE
            toneEscapedChar = null
            for (rawChar in word) {
                val isUpper = rawChar.isUpperCase()
                val info = decomposedCharMap[rawChar]
                if (info != null) {
                    val (base, tone) = info
                    if (tone != Tone.NONE) {
                        activeTone = tone
                    }
                    tokens.add(CharToken(base, isUpper))
                } else {
                    tokens.add(CharToken(rawChar.lowercaseChar(), isUpper))
                }
            }
            currentText = renderTokens(tokens, activeTone)
            return currentText
        }

        fun step(rawChar: Char): String {
            val lower = rawChar.lowercaseChar()
            val isUpper = rawChar.isUpperCase()

            // 1. Tone removal ('z')
            if (lower == 'z') {
                if (activeTone != Tone.NONE) {
                    activeTone = Tone.NONE
                    toneEscapedChar = null
                } else {
                    toneEscapedChar = null
                    tokens.add(CharToken(lower, isUpper))
                }
                currentText = renderTokens(tokens, activeTone)
                return currentText
            }

            // 2. Tone marks (f, s, r, x, j) if the syllable has a vowel
            val toneKey = telexToneKeys[lower]
            if (toneKey != null && hasAnyVowel(tokens)) {
                if (activeTone == toneKey) {
                    activeTone = Tone.NONE
                    toneEscapedChar = lower
                    tokens.add(CharToken(lower, isUpper))
                } else if (toneEscapedChar == lower && tokens.lastOrNull()?.base == lower) {
                    tokens.add(CharToken(lower, isUpper))
                } else {
                    activeTone = toneKey
                    toneEscapedChar = null
                }
                currentText = renderTokens(tokens, activeTone)
                return currentText
            }

            toneEscapedChar = null

            // 3. dd -> đ (and đd -> dd)
            if (lower == 'd' && tokens.isNotEmpty()) {
                val last = tokens.last()
                if (last.base == 'd' && !last.escapedModifier) {
                    last.base = 'đ'
                    currentText = renderTokens(tokens, activeTone)
                    return currentText
                } else if (last.base == 'đ') {
                    last.base = 'd'
                    last.escapedModifier = true
                    tokens.add(CharToken(lower, isUpper, escapedModifier = true))
                    currentText = renderTokens(tokens, activeTone)
                    return currentText
                }
            }

            // 4. Circumflex double vowels: aa -> â, ee -> ê, oo -> ô
            if ((lower == 'a' || lower == 'e' || lower == 'o') && tokens.isNotEmpty()) {
                val circumflex = when (lower) {
                    'a' -> 'â'
                    'e' -> 'ê'
                    'o' -> 'ô'
                    else -> lower
                }
                val last = tokens.last()
                if (last.base == circumflex) {
                    last.base = lower
                    last.escapedModifier = true
                    tokens.add(CharToken(lower, isUpper, escapedModifier = true))
                    currentText = renderTokens(tokens, activeTone)
                    return currentText
                }

                var scanEnd = tokens.lastIndex
                while (scanEnd >= 0 && tokens[scanEnd].base in trailingConsonants) {
                    scanEnd--
                }
                var cancelIdx = -1
                var matchIdx = -1
                for (idx in scanEnd downTo 0) {
                    val b = tokens[idx].base
                    if (b !in allVowels) break
                    if (b == circumflex) {
                        cancelIdx = idx
                        break
                    }
                    if (b == lower && !tokens[idx].escapedModifier) {
                        matchIdx = idx
                        break
                    }
                }
                if (cancelIdx >= 0) {
                    tokens[cancelIdx].base = lower
                    tokens[cancelIdx].escapedModifier = true
                    tokens.add(CharToken(lower, isUpper, escapedModifier = true))
                    currentText = renderTokens(tokens, activeTone)
                    return currentText
                }
                if (matchIdx >= 0) {
                    tokens[matchIdx].base = circumflex
                    currentText = renderTokens(tokens, activeTone)
                    return currentText
                }
            }

            // 5. 'w' modifier: aw -> ă, ow -> ơ, uw -> ư, uow -> ươ
            if (lower == 'w' && tokens.isNotEmpty()) {
                if (applyWModifier(tokens)) {
                    currentText = renderTokens(tokens, activeTone)
                    return currentText
                }
                if (cancelWModifier(tokens)) {
                    tokens.add(CharToken(lower, isUpper, escapedModifier = true))
                    currentText = renderTokens(tokens, activeTone)
                    return currentText
                }
            }

            // 6. Normal character append
            tokens.add(CharToken(lower, isUpper))
            currentText = renderTokens(tokens, activeTone)
            return currentText
        }

        fun backspace(): String {
            if (tokens.isEmpty()) {
                currentText = ""
                return ""
            }
            val toneIdx = if (activeTone != Tone.NONE) findToneTargetIndex(tokens) else -1
            val removedLastIdx = tokens.lastIndex
            tokens.removeAt(removedLastIdx)
            toneEscapedChar = null

            if (toneIdx == removedLastIdx || !hasAnyVowel(tokens)) {
                activeTone = Tone.NONE
            }
            currentText = renderTokens(tokens, activeTone)
            return currentText
        }
    }

    fun convert(raw: String): String {
        if (raw.isEmpty()) return ""
        val session = Session()
        for (ch in raw) {
            session.step(ch)
        }
        return session.currentText
    }

    private fun renderTokens(tokens: List<CharToken>, activeTone: Tone): String {
        if (tokens.isEmpty()) return ""
        val toneIndex = if (activeTone != Tone.NONE) findToneTargetIndex(tokens) else -1
        val result = StringBuilder(tokens.size)
        for (i in tokens.indices) {
            val token = tokens[i]
            var ch = token.base
            if (i == toneIndex) {
                val table = vowelToneTable[ch]
                if (table != null) {
                    ch = table[activeTone.ordinal]
                }
            }
            result.append(if (token.isUpper) ch.uppercaseChar() else ch)
        }
        return result.toString()
    }

    private fun hasAnyVowel(tokens: List<CharToken>): Boolean {
        for (i in tokens.indices) {
            if (tokens[i].base in allVowels) return true
        }
        return false
    }

    private fun findClusterBounds(tokens: List<CharToken>): IntRange? {
        var vowelEnd = tokens.lastIndex
        while (vowelEnd >= 0 && tokens[vowelEnd].base in trailingConsonants) {
            vowelEnd--
        }
        if (vowelEnd < 0 || tokens[vowelEnd].base !in allVowels) return null
        var vowelStart = vowelEnd
        while (vowelStart > 0 && tokens[vowelStart - 1].base in allVowels) {
            vowelStart--
        }
        return vowelStart..vowelEnd
    }

    private fun applyWModifier(tokens: MutableList<CharToken>): Boolean {
        val range = findClusterBounds(tokens) ?: return false

        for (idx in range.last downTo range.first + 1) {
            val prev = tokens[idx - 1]
            val curr = tokens[idx]
            if (prev.base == 'u' && curr.base == 'o' &&
                !prev.escapedModifier && !curr.escapedModifier &&
                !isQuU(tokens, idx - 1)
            ) {
                prev.base = 'ư'
                curr.base = 'ơ'
                return true
            }
            if (prev.base == 'ư' && curr.base == 'o' && !curr.escapedModifier) {
                curr.base = 'ơ'
                return true
            }
            if (prev.base == 'u' && curr.base == 'a' &&
                !prev.escapedModifier &&
                !isQuU(tokens, idx - 1)
            ) {
                prev.base = 'ư'
                return true
            }
            if (prev.base == 'ư' && curr.base == 'a') {
                return false
            }
        }

        val target = tokens[range.last]
        if (target.escapedModifier) return false

        when (target.base) {
            'a' -> {
                target.base = 'ă'
                return true
            }
            'o' -> {
                target.base = 'ơ'
                return true
            }
            'u' -> {
                if (!isQuU(tokens, range.last)) {
                    target.base = 'ư'
                    return true
                }
            }
        }
        return false
    }

    private fun cancelWModifier(tokens: MutableList<CharToken>): Boolean {
        val range = findClusterBounds(tokens) ?: return false
        for (idx in range.last downTo range.first + 1) {
            if (tokens[idx - 1].base == 'ư' && tokens[idx].base == 'ơ') {
                tokens[idx - 1].base = 'u'
                tokens[idx - 1].escapedModifier = true
                tokens[idx].base = 'o'
                tokens[idx].escapedModifier = true
                return true
            }
            if (tokens[idx - 1].base == 'ư' && tokens[idx].base == 'a') {
                tokens[idx - 1].base = 'u'
                tokens[idx - 1].escapedModifier = true
                return true
            }
        }
        val target = tokens[range.last]
        return when (target.base) {
            'ă' -> {
                target.base = 'a'
                target.escapedModifier = true
                true
            }
            'ơ' -> {
                target.base = 'o'
                target.escapedModifier = true
                true
            }
            'ư' -> {
                target.base = 'u'
                target.escapedModifier = true
                true
            }
            else -> false
        }
    }

    private fun isQuU(tokens: List<CharToken>, uIndex: Int): Boolean {
        return uIndex == 1 && tokens[0].base == 'q' && tokens[1].base == 'u'
    }

    private fun isGiI(tokens: List<CharToken>, iIndex: Int): Boolean {
        return iIndex == 1 && tokens[0].base == 'g' && tokens[1].base == 'i'
    }

    private fun findToneTargetIndex(tokens: List<CharToken>): Int {
        val rawVowelIndices = mutableListOf<Int>()
        for (i in tokens.indices) {
            if (tokens[i].base in allVowels) {
                rawVowelIndices.add(i)
            }
        }
        if (rawVowelIndices.isEmpty()) return -1

        val vowelIndices = rawVowelIndices.filter { idx ->
            val skipQu = isQuU(tokens, idx) && rawVowelIndices.any { it > idx }
            val skipGi = isGiI(tokens, idx) && rawVowelIndices.any { it > idx }
            !skipQu && !skipGi
        }

        if (vowelIndices.isEmpty()) return rawVowelIndices.first()

        val modifiedIndices = vowelIndices.filter { tokens[it].base in modifiedVowels }
        if (modifiedIndices.isNotEmpty()) {
            return modifiedIndices.last()
        }

        val hasTrailingConsonant = vowelIndices.last() < tokens.lastIndex
        return when (vowelIndices.size) {
            1 -> vowelIndices[0]
            2 -> if (hasTrailingConsonant) vowelIndices[1] else vowelIndices[0]
            else -> vowelIndices[1]
        }
    }
}
