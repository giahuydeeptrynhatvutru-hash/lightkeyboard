package com.example

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

object NotebookTextFormatter {

    private const val MARK_HEADING = "\u0001H:"
    private const val MARK_DIVIDER = "\u0001DIV"
    private const val MARK_MATH_BLOCK = "\u0001M:"
    private const val MARK_TABLE_ROW = "\u0001T:"
    private const val MARK_SUP_OPEN = "\u0004"
    private const val MARK_SUB_OPEN = "\u0005"
    private const val MARK_SCRIPT_CLOSE = "\u0006"

    private val tableDividerRegex =
        Regex("^\\s*\\|?(\\s*:?-{2,}:?\\s*\\|)+(\\s*:?-{2,}:?\\s*\\|?)?\\s*$")
    private val hrRegex = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")

    private val latexSymbols: List<Pair<String, String>> = listOf(
        "\\Leftrightarrow" to "⇔",
        "\\leftrightarrow" to "↔",
        "\\Rightarrow" to "⇒",
        "\\Leftarrow" to "⇐",
        "\\rightarrow" to "→",
        "\\leftarrow" to "←",
        "\\longrightarrow" to "⟶",
        "\\longleftarrow" to "⟵",
        "\\therefore" to "∴",
        "\\because" to "∵",
        "\\parallel" to "∥",
        "\\partial" to "∂",
        "\\approx" to "≈",
        "\\cong" to "≅",
        "\\degree" to "°",
        "\\lambda" to "λ",
        "\\Lambda" to "Λ",
        "\\varphi" to "φ",
        "\\vartheta" to "ϑ",
        "\\notin" to "∉",
        "\\subseteq" to "⊆",
        "\\supseteq" to "⊇",
        "\\subset" to "⊂",
        "\\supset" to "⊃",
        "\\forall" to "∀",
        "\\exists" to "∃",
        "\\nexists" to "∄",
        "\\times" to "×",
        "\\infty" to "∞",
        "\\equiv" to "≡",
        "\\propto" to "∝",
        "\\Delta" to "Δ",
        "\\delta" to "δ",
        "\\Omega" to "Ω",
        "\\omega" to "ω",
        "\\alpha" to "α",
        "\\theta" to "θ",
        "\\Theta" to "Θ",
        "\\sigma" to "σ",
        "\\Sigma" to "Σ",
        "\\angle" to "∠",
        "\\cdots" to "⋯",
        "\\vdots" to "⋮",
        "\\ddots" to "⋱",
        "\\ldots" to "…",
        "\\cdot" to "·",
        "\\beta" to "β",
        "\\gamma" to "γ",
        "\\Gamma" to "Γ",
        "\\epsilon" to "ε",
        "\\varepsilon" to "ε",
        "\\zeta" to "ζ",
        "\\kappa" to "κ",
        "\\nu" to "ν",
        "\\xi" to "ξ",
        "\\psi" to "ψ",
        "\\Psi" to "Ψ",
        "\\chi" to "χ",
        "\\circ" to "°",
        "\\perp" to "⊥",
        "\\dots" to "…",
        "\\neq" to "≠",
        "\\leq" to "≤",
        "\\geq" to "≥",
        "\\div" to "÷",
        "\\sum" to "∑",
        "\\prod" to "∏",
        "\\oint" to "∮",
        "\\int" to "∫",
        "\\nabla" to "∇",
        "\\Phi" to "Φ",
        "\\phi" to "φ",
        "\\rho" to "ρ",
        "\\tau" to "τ",
        "\\eta" to "η",
        "\\cup" to "∪",
        "\\cap" to "∩",
        "\\sim" to "~",
        "\\pm" to "±",
        "\\mp" to "∓",
        "\\ne" to "≠",
        "\\le" to "≤",
        "\\ge" to "≥",
        "\\mu" to "μ",
        "\\pi" to "π",
        "\\Pi" to "Π",
        "\\to" to "→",
        "\\in" to "∈",
        "\\mid" to "|",
        "\\langle" to "⟨",
        "\\rangle" to "⟩",
        "\\lfloor" to "⌊",
        "\\rfloor" to "⌋",
        "\\lceil" to "⌈",
        "\\rceil" to "⌉",
        "\\prime" to "′",
        "\\arcsin" to "arcsin",
        "\\arccos" to "arccos",
        "\\arctan" to "arctan",
        "\\sinh" to "sinh",
        "\\cosh" to "cosh",
        "\\tanh" to "tanh",
        "\\sin" to "sin",
        "\\cos" to "cos",
        "\\tan" to "tan",
        "\\cot" to "cot",
        "\\sec" to "sec",
        "\\csc" to "csc",
        "\\ln" to "ln",
        "\\log" to "log",
        "\\exp" to "exp",
        "\\lim" to "lim",
        "\\max" to "max",
        "\\min" to "min",
        "\\sup" to "sup",
        "\\inf" to "inf",
        "\\det" to "det",
        "\\gcd" to "gcd",
        "\\arg" to "arg",
        "\\deg" to "deg"
    )

    private val superMap = mapOf(
        '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
        '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
        '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
        'n' to 'ⁿ', 'i' to 'ⁱ'
    )

    private val subMap = mapOf(
        '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
        '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
        '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎'
    )

    sealed class FormattedBlock {
        data class TextBlock(val lines: List<String>) : FormattedBlock()
        object DividerBlock : FormattedBlock()
        data class MathDisplayBlock(val rawLatex: String) : FormattedBlock()
        data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : FormattedBlock()
    }

    fun stripMarkdownForInsert(raw: String): String {
        val sb = StringBuilder()
        val expanded = preprocessBlocks(raw, unicodeScriptsOnly = true)
        val lines = expanded.lines()
        for ((index, line) in lines.withIndex()) {
            var clean = line.trimEnd()
            if (clean == MARK_DIVIDER) {
                clean = "---"
            } else {
                if (clean.startsWith(MARK_HEADING)) clean = clean.removePrefix(MARK_HEADING)
                if (clean.startsWith(MARK_MATH_BLOCK)) {
                    clean = convertLatexExpression(clean.removePrefix(MARK_MATH_BLOCK), useSpanTokens = false)
                }
                clean = stripScriptMarkers(clean)
                clean = clean.replace(Regex("^\\s{0,2}#{1,4}\\s+"), "")
                clean = clean.replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
                clean = clean.replace(Regex("__(.+?)__"), "$1")
                clean = clean.replace(Regex("`([^`]+)`"), "$1")
            }
            sb.append(clean)
            if (index < lines.lastIndex) sb.append('\n')
        }
        return sb.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }

    fun formatForDisplay(raw: String, citationColor: Int): CharSequence {
        val normalized = normalizeLines(raw)
        return buildStyledSpannable(normalized.lines(), citationColor)
    }

    fun renderFormattedReply(
        context: Context,
        parent: LinearLayout,
        raw: String,
        textColor: Int,
        secondaryColor: Int,
        dividerColor: Int,
        citationColor: Int,
        isError: Boolean,
        errorBgColor: Int,
        errorTextColor: Int,
        cardBgColor: Int = Color.TRANSPARENT,
        borderColor: Int = Color.TRANSPARENT
    ) {
        fun dp(v: Int): Int = GboardStyle.dp(context, v)

        if (isError) {
            parent.addView(TextView(context).apply {
                text = raw
                setTextColor(errorTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setLineSpacing(dp(2).toFloat(), 1.12f)
                background = GboardStyle.rounded(errorBgColor, dp(12))
                setPadding(dp(12), dp(8), dp(12), dp(8))
            })
            return
        }

        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            if (cardBgColor != Color.TRANSPARENT) {
                background = GboardStyle.rounded(
                    fillColor = cardBgColor,
                    radiusPx = dp(12),
                    strokeColor = borderColor,
                    strokePx = if (borderColor != Color.TRANSPARENT) dp(1) else 0
                )
                setPadding(dp(12), dp(9), dp(12), dp(9))
            }
        }

        val blocks = parseRichBlocks(raw)
        for ((bIdx, block) in blocks.withIndex()) {
            when (block) {
                is FormattedBlock.TextBlock -> {
                    val styled = buildStyledSpannable(block.lines, citationColor)
                    if (styled.isNotBlank()) {
                        wrapper.addView(TextView(context).apply {
                            text = styled
                            setTextColor(textColor)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f)
                            setLineSpacing(dp(3).toFloat(), 1.14f)
                        }, LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            if (bIdx < blocks.lastIndex) bottomMargin = dp(6)
                        })
                    }
                }
                is FormattedBlock.DividerBlock -> {
                    wrapper.addView(View(context).apply {
                        setBackgroundColor(dividerColor)
                    }, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        dp(1).coerceAtLeast(1)
                    ).apply {
                        topMargin = dp(6)
                        bottomMargin = dp(8)
                    })
                }
                is FormattedBlock.MathDisplayBlock -> {
                    val mathView = buildDisplayMathView(
                        context = context,
                        rawLatex = block.rawLatex,
                        textColor = textColor,
                        citationColor = citationColor
                    )
                    wrapper.addView(mathView, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(4)
                        bottomMargin = dp(8)
                    })
                }
                is FormattedBlock.TableBlock -> {
                    val tableView = buildGeminiTableView(
                        context = context,
                        table = block,
                        textColor = textColor,
                        secondaryColor = secondaryColor,
                        dividerColor = dividerColor,
                        citationColor = citationColor
                    )
                    wrapper.addView(tableView, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = dp(4)
                        bottomMargin = dp(8)
                    })
                }
            }
        }

        if (wrapper.childCount == 0) {
            wrapper.addView(TextView(context).apply {
                text = formatForDisplay(raw, citationColor)
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f)
                setLineSpacing(dp(3).toFloat(), 1.14f)
            })
        }

        parent.addView(wrapper, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
    }

    internal fun parseRichBlocks(raw: String): List<FormattedBlock> {
        val srcLines = raw.replace("\r\n", "\n").lines()
        val blocks = mutableListOf<FormattedBlock>()
        val textBuffer = mutableListOf<String>()
        var i = 0
        var inCodeBlock = false

        fun flushTextBuffer() {
            while (textBuffer.isNotEmpty() && textBuffer.first().isBlank()) textBuffer.removeAt(0)
            while (textBuffer.isNotEmpty() && textBuffer.last().isBlank()) textBuffer.removeAt(textBuffer.lastIndex)
            if (textBuffer.isNotEmpty()) {
                blocks.add(FormattedBlock.TextBlock(textBuffer.toList()))
                textBuffer.clear()
            }
        }

        while (i < srcLines.size) {
            val rawLine = srcLines[i]
            val trimmed = rawLine.trim()

            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock
                i++
                continue
            }
            if (inCodeBlock) {
                textBuffer.add("  " + rawLine.trimEnd())
                i++
                continue
            }

            if (hrRegex.matches(trimmed)) {
                flushTextBuffer()
                blocks.add(FormattedBlock.DividerBlock)
                i++
                continue
            }

            // Single-line or multi-line display math $$ ... $$ or \[ ... \]
            if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) {
                val closeToken = if (trimmed.startsWith("$$")) "$$" else "\\]"
                val afterOpen = trimmed.drop(2)
                val sameLineClose = afterOpen.indexOf(closeToken)
                if (sameLineClose >= 0) {
                    val expr = afterOpen.substring(0, sameLineClose).trim()
                    val tail = afterOpen.substring(sameLineClose + 2).trim()
                    if (expr.isNotEmpty()) {
                        flushTextBuffer()
                        blocks.add(FormattedBlock.MathDisplayBlock(expr))
                        if (tail.isNotEmpty()) {
                            textBuffer.add(formatSingleLine(tail, useSpanTokens = true))
                        }
                        i++
                        continue
                    }
                } else {
                    val mathLines = mutableListOf(afterOpen)
                    var j = i + 1
                    var closed = false
                    while (j < srcLines.size) {
                        val nextTrim = srcLines[j].trim()
                        val cIdx = nextTrim.indexOf(closeToken)
                        if (cIdx >= 0) {
                            mathLines.add(nextTrim.substring(0, cIdx))
                            closed = true
                            break
                        }
                        mathLines.add(nextTrim)
                        j++
                    }
                    if (closed) {
                        val expr = mathLines.joinToString(" ").trim()
                        if (expr.isNotEmpty()) {
                            flushTextBuffer()
                            blocks.add(FormattedBlock.MathDisplayBlock(expr))
                            i = j + 1
                            continue
                        }
                    }
                }
            }

            // Markdown table block
            if (isLikelyTableRow(trimmed) && i + 1 < srcLines.size &&
                (tableDividerRegex.matches(srcLines[i + 1].trim()) || isLikelyTableRow(srcLines[i + 1].trim()))
            ) {
                val tableRaw = mutableListOf<String>()
                while (i < srcLines.size && isLikelyTableRow(srcLines[i].trim())) {
                    tableRaw.add(srcLines[i].trim())
                    i++
                }
                val parsed = parseTableBlock(tableRaw)
                if (parsed != null) {
                    flushTextBuffer()
                    blocks.add(parsed)
                }
                continue
            }

            textBuffer.add(formatSingleLine(rawLine, useSpanTokens = true))
            i++
        }
        flushTextBuffer()
        return blocks
    }

    private fun parseTableBlock(block: List<String>): FormattedBlock.TableBlock? {
        val parsedRows = mutableListOf<List<String>>()
        for (row in block) {
            if (tableDividerRegex.matches(row)) continue
            val cells = splitTableCells(row, useSpanTokens = true)
            if (cells.any { it.isNotEmpty() }) {
                parsedRows.add(cells)
            }
        }
        if (parsedRows.isEmpty()) return null
        val colCount = parsedRows.maxOf { it.size }.coerceAtLeast(1)
        val headers = (0 until colCount).map { idx ->
            stripBoldWrapper(parsedRows[0].getOrNull(idx).orEmpty())
        }
        val rows = if (parsedRows.size > 1) {
            parsedRows.drop(1).map { row ->
                (0 until colCount).map { idx -> row.getOrNull(idx).orEmpty().trim() }
            }
        } else {
            emptyList()
        }
        return FormattedBlock.TableBlock(headers, rows)
    }

    private fun buildGeminiTableView(
        context: Context,
        table: FormattedBlock.TableBlock,
        textColor: Int,
        secondaryColor: Int,
        dividerColor: Int,
        citationColor: Int
    ): HorizontalScrollView {
        fun dp(v: Int): Int = GboardStyle.dp(context, v)
        val colCount = table.headers.size.coerceAtLeast(1)

        val hScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = true
            isFillViewport = true
        }
        val grid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Compute reasonable min column widths so multi-column formulas never smash into 1 char per line
        val colWidthsPx = IntArray(colCount) { c ->
            val maxLen = maxOf(
                stripScriptMarkers(table.headers.getOrNull(c).orEmpty()).length,
                table.rows.maxOfOrNull { stripScriptMarkers(it.getOrNull(c).orEmpty()).length } ?: 0
            )
            val widthDp = when {
                colCount == 2 && c == 0 -> (maxLen * 7 + 28).coerceIn(98, 160)
                colCount == 2 -> (maxLen * 7 + 30).coerceIn(118, 220)
                else -> (maxLen * 7 + 24).coerceIn(92, 170)
            }
            dp(widthDp)
        }

        // Header Row
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }
        for (c in 0 until colCount) {
            headerRow.addView(TextView(context).apply {
                text = buildStyledSpannable(listOf(table.headers[c]), citationColor)
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(6), dp(2), dp(10), dp(2))
            }, LinearLayout.LayoutParams(colWidthsPx[c], ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        grid.addView(headerRow)

        grid.addView(View(context).apply {
            setBackgroundColor(dividerColor)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1).coerceAtLeast(1)))

        // Data Rows
        for ((rIdx, row) in table.rows.withIndex()) {
            val rowLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(7), 0, dp(7))
            }
            for (c in 0 until colCount) {
                val cellRaw = row.getOrNull(c).orEmpty()
                rowLayout.addView(TextView(context).apply {
                    text = buildStyledSpannable(listOf(cellRaw), citationColor)
                    setTextColor(textColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setLineSpacing(dp(2).toFloat(), 1.1f)
                    setPadding(dp(6), dp(2), dp(10), dp(2))
                }, LinearLayout.LayoutParams(colWidthsPx[c], ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            grid.addView(rowLayout)

            if (rIdx < table.rows.lastIndex) {
                grid.addView(View(context).apply {
                    setBackgroundColor(Color.argb(90, Color.red(secondaryColor), Color.green(secondaryColor), Color.blue(secondaryColor)))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
            }
        }

        hScroll.addView(grid, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return hScroll
    }

    private fun buildDisplayMathView(
        context: Context,
        rawLatex: String,
        textColor: Int,
        citationColor: Int
    ): HorizontalScrollView {
        fun dp(v: Int): Int = GboardStyle.dp(context, v)
        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }

        val cleanedExpr = rawLatex.trim()
        val fracMatches = findTopLevelFractions(cleanedExpr)
        if (fracMatches.isEmpty()) {
            val display = convertLatexExpression(cleanedExpr, useSpanTokens = true)
            row.addView(TextView(context).apply {
                text = buildStyledSpannable(listOf(display), citationColor)
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.SERIF
                gravity = Gravity.CENTER
            })
        } else {
            var cursor = 0
            for (fm in fracMatches) {
                if (fm.start > cursor) {
                    val seg = cleanedExpr.substring(cursor, fm.start)
                    addMathSegmentViews(context, row, seg, textColor, citationColor)
                }
                val numText = convertLatexExpression(fm.numerator, useSpanTokens = true)
                val denText = convertLatexExpression(fm.denominator, useSpanTokens = true)
                val fracCol = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), 0, dp(4), 0)
                }
                fracCol.addView(TextView(context).apply {
                    text = buildStyledSpannable(listOf(numText), citationColor)
                    setTextColor(textColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    typeface = Typeface.SERIF
                    gravity = Gravity.CENTER
                    setPadding(dp(4), 0, dp(4), dp(2))
                })
                fracCol.addView(View(context).apply {
                    setBackgroundColor(textColor)
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(1).coerceAtLeast(1)
                ))
                fracCol.addView(TextView(context).apply {
                    text = buildStyledSpannable(listOf(denText), citationColor)
                    setTextColor(textColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    typeface = Typeface.SERIF
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(2), dp(4), 0)
                })
                row.addView(fracCol, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ))
                cursor = fm.endExclusive
            }
            if (cursor < cleanedExpr.length) {
                addMathSegmentViews(context, row, cleanedExpr.substring(cursor), textColor, citationColor)
            }
        }

        scroll.addView(row, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return scroll
    }

    private fun addMathSegmentViews(
        context: Context,
        row: LinearLayout,
        segment: String,
        textColor: Int,
        citationColor: Int
    ) {
        fun dp(v: Int): Int = GboardStyle.dp(context, v)
        // Render \lim_{...} with stacked limit subscript directly beneath "lim" like Gemini Image 4
        val limRegex = Regex("\\\\lim\\s*_\\{([^{}]+)\\}")
        var cursor = 0
        for (m in limRegex.findAll(segment)) {
            if (m.range.first > cursor) {
                val before = convertLatexExpression(segment.substring(cursor, m.range.first), useSpanTokens = true)
                if (before.isNotEmpty()) {
                    row.addView(TextView(context).apply {
                        text = buildStyledSpannable(listOf(before), citationColor)
                        setTextColor(textColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                        typeface = Typeface.SERIF
                        setPadding(0, 0, dp(3), 0)
                    })
                }
            }
            val limSub = convertLatexExpression(m.groupValues[1], useSpanTokens = true)
            val limCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(2), dp(6), dp(3), 0)
            }
            limCol.addView(TextView(context).apply {
                text = "lim"
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.SERIF
                gravity = Gravity.CENTER
                includeFontPadding = false
            })
            limCol.addView(TextView(context).apply {
                text = buildStyledSpannable(listOf(limSub), citationColor)
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.SERIF
                gravity = Gravity.CENTER
                includeFontPadding = false
            })
            row.addView(limCol)
            cursor = m.range.last + 1
        }
        if (cursor < segment.length) {
            val tail = convertLatexExpression(segment.substring(cursor), useSpanTokens = true)
            if (tail.isNotEmpty()) {
                row.addView(TextView(context).apply {
                    text = buildStyledSpannable(listOf(tail), citationColor)
                    setTextColor(textColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                    typeface = Typeface.SERIF
                })
            }
        }
    }

    private data class FracMatch(
        val start: Int,
        val endExclusive: Int,
        val numerator: String,
        val denominator: String
    )

    private fun findTopLevelFractions(expr: String): List<FracMatch> {
        val matches = mutableListOf<FracMatch>()
        var idx = 0
        while (idx < expr.length) {
            val isDfrac = expr.startsWith("\\dfrac", idx)
            val isFrac = expr.startsWith("\\frac", idx)
            if (!isDfrac && !isFrac) {
                idx++
                continue
            }
            val cmdLen = if (isDfrac) 6 else 5
            val numGroup = readBraceGroup(expr, idx + cmdLen)
            if (numGroup == null) {
                idx += cmdLen
                continue
            }
            val denGroup = readBraceGroup(expr, numGroup.second)
            if (denGroup == null) {
                idx += cmdLen
                continue
            }
            matches.add(FracMatch(idx, denGroup.second, numGroup.first, denGroup.first))
            idx = denGroup.second
        }
        return matches
    }

    private fun readBraceGroup(text: String, fromIndex: Int): Pair<String, Int>? {
        var i = fromIndex
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length || text[i] != '{') return null
        var depth = 0
        val startInner = i + 1
        while (i < text.length) {
            val c = text[i]
            if (c == '{') depth++
            else if (c == '}') {
                depth--
                if (depth == 0) {
                    return text.substring(startInner, i) to (i + 1)
                }
            }
            i++
        }
        return null
    }

    private fun buildStyledSpannable(lines: List<String>, citationColor: Int): SpannableStringBuilder {
        val out = SpannableStringBuilder()
        val citationRegex = Regex("\\[([^\\]\\n]{2,90})\\]")
        val boldRegex = Regex("\\*\\*(.+?)\\*\\*")

        for ((idx, line) in lines.withIndex()) {
            if (line == MARK_DIVIDER) {
                out.append("────────────")
                if (idx < lines.lastIndex) out.append('\n')
                continue
            }

            val isHeading = line.startsWith(MARK_HEADING)
            val actualLine = when {
                isHeading -> line.removePrefix(MARK_HEADING)
                line.startsWith(MARK_MATH_BLOCK) -> convertLatexExpression(line.removePrefix(MARK_MATH_BLOCK), useSpanTokens = true)
                else -> line
            }

            val lineStart = out.length
            var cursor = 0
            for (m in boldRegex.findAll(actualLine)) {
                if (m.range.first > cursor) {
                    appendWithScripts(out, actualLine.substring(cursor, m.range.first))
                }
                val boldStart = out.length
                appendWithScripts(out, m.groupValues[1])
                out.setSpan(StyleSpan(Typeface.BOLD), boldStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                cursor = m.range.last + 1
            }
            if (cursor < actualLine.length) {
                appendWithScripts(out, actualLine.substring(cursor))
            }

            if (isHeading && out.length > lineStart) {
                out.setSpan(StyleSpan(Typeface.BOLD), lineStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                out.setSpan(RelativeSizeSpan(1.12f), lineStart, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }

            if (idx < lines.lastIndex) out.append('\n')
        }

        val fullText = out.toString()
        for (m in citationRegex.findAll(fullText)) {
            val s = m.range.first
            val e = m.range.last + 1
            out.setSpan(ForegroundColorSpan(citationColor), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            out.setSpan(StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return out
    }

    private fun appendWithScripts(out: SpannableStringBuilder, segment: String) {
        var i = 0
        while (i < segment.length) {
            val isSup = segment.startsWith(MARK_SUP_OPEN, i)
            val isSub = segment.startsWith(MARK_SUB_OPEN, i)
            if (isSup || isSub) {
                val closeIdx = segment.indexOf(MARK_SCRIPT_CLOSE, i + MARK_SUP_OPEN.length)
                if (closeIdx > i) {
                    val content = segment.substring(i + MARK_SUP_OPEN.length, closeIdx)
                    val start = out.length
                    out.append(content)
                    out.setSpan(
                        if (isSup) SuperscriptSpan() else SubscriptSpan(),
                        start,
                        out.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    out.setSpan(RelativeSizeSpan(0.74f), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    i = closeIdx + MARK_SCRIPT_CLOSE.length
                    continue
                }
            }
            out.append(segment[i])
            i++
        }
    }

    private fun stripScriptMarkers(text: String): String {
        return text
            .replace(MARK_SUP_OPEN, "")
            .replace(MARK_SUB_OPEN, "")
            .replace(MARK_SCRIPT_CLOSE, "")
    }

    internal fun normalizeLines(raw: String): String {
        return preprocessBlocks(raw, unicodeScriptsOnly = false)
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun preprocessBlocks(raw: String, unicodeScriptsOnly: Boolean): String {
        val srcLines = raw.replace("\r\n", "\n").lines()
        val outLines = mutableListOf<String>()
        var i = 0
        var inCodeBlock = false

        while (i < srcLines.size) {
            val rawLine = srcLines[i]
            val trimmed = rawLine.trim()

            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock
                i++
                continue
            }
            if (inCodeBlock) {
                outLines.add("  " + rawLine.trimEnd())
                i++
                continue
            }

            if (hrRegex.matches(trimmed)) {
                outLines.add(MARK_DIVIDER)
                i++
                continue
            }

            // Markdown table block detection
            if (isLikelyTableRow(trimmed) && i + 1 < srcLines.size &&
                (tableDividerRegex.matches(srcLines[i + 1].trim()) || isLikelyTableRow(srcLines[i + 1].trim()))
            ) {
                val block = mutableListOf<String>()
                while (i < srcLines.size && isLikelyTableRow(srcLines[i].trim())) {
                    block.add(srcLines[i].trim())
                    i++
                }
                outLines.addAll(formatMarkdownTableAsList(block, useSpanTokens = !unicodeScriptsOnly))
                continue
            }

            outLines.add(formatSingleLine(rawLine, useSpanTokens = !unicodeScriptsOnly))
            i++
        }
        return outLines.joinToString("\n")
    }

    private fun isLikelyTableRow(trimmed: String): Boolean {
        if (!trimmed.contains('|')) return false
        val pipeCount = trimmed.count { it == '|' }
        return pipeCount >= 2 || (trimmed.startsWith('|') && trimmed.endsWith('|'))
    }

    private fun splitTableCells(line: String, useSpanTokens: Boolean): List<String> {
        var s = line.trim()
        if (s.startsWith('|')) s = s.substring(1)
        if (s.endsWith('|')) s = s.substring(0, s.length - 1)
        return s.split('|').map { formatInlineMathAndMarkdown(it.trim(), useSpanTokens) }
    }

    private fun stripBoldWrapper(s: String): String {
        var t = s.trim()
        if (t.startsWith("**") && t.endsWith("**") && t.length > 4) {
            t = t.substring(2, t.length - 2).trim()
        }
        return t
    }

    private fun formatMarkdownTableAsList(block: List<String>, useSpanTokens: Boolean): List<String> {
        val parsedRows = mutableListOf<List<String>>()
        for (row in block) {
            if (tableDividerRegex.matches(row)) continue
            val cells = splitTableCells(row, useSpanTokens)
            if (cells.any { it.isNotEmpty() }) {
                parsedRows.add(cells)
            }
        }
        if (parsedRows.isEmpty()) return emptyList()
        if (parsedRows.size == 1) {
            return listOf(parsedRows[0].filter { it.isNotEmpty() }.joinToString(" • "))
        }

        val headers = parsedRows[0].map { stripBoldWrapper(it) }
        val result = mutableListOf<String>()
        for (rIdx in 1 until parsedRows.size) {
            val row = parsedRows[rIdx]
            val title = stripBoldWrapper(row.getOrNull(0).orEmpty())
            if (title.isNotEmpty()) {
                result.add("• **$title**")
            }
            for (cIdx in 1 until row.size) {
                val cellVal = row[cIdx].trim()
                if (cellVal.isEmpty()) continue
                val colHeader = headers.getOrNull(cIdx).orEmpty()
                if (colHeader.isNotEmpty()) {
                    result.add("   ◦ **$colHeader**: $cellVal")
                } else {
                    result.add("   ◦ $cellVal")
                }
            }
        }
        return result
    }

    private fun formatSingleLine(line: String, useSpanTokens: Boolean): String {
        val clean = line.trimEnd()
        val headingMatch = Regex("^\\s{0,2}#{1,4}\\s+(.+)$").find(clean)
        if (headingMatch != null) {
            return MARK_HEADING + formatInlineMathAndMarkdown(headingMatch.groupValues[1].trim(), useSpanTokens)
        }
        val numberedHeading = Regex("^\\s*(\\d+\\.\\s+\\*\\*.+?\\*\\*|\\d+\\.\\s+(?:Định nghĩa|Bảng công thức|Tổng kết|Tính chất|Lưu ý|Ví dụ).*)$")
        if (numberedHeading.matches(clean.trim())) {
            val stripped = clean.trim().replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
            return MARK_HEADING + formatInlineMathAndMarkdown(stripped, useSpanTokens)
        }
        return when {
            clean.matches(Regex("^\\s{2,}[*\\-]\\s+.*")) ->
                "   ◦ " + formatInlineMathAndMarkdown(clean.replaceFirst(Regex("^\\s{2,}[*\\-]\\s+"), ""), useSpanTokens)
            clean.matches(Regex("^[*\\-]\\s+.*")) ->
                "• " + formatInlineMathAndMarkdown(clean.replaceFirst(Regex("^[*\\-]\\s+"), ""), useSpanTokens)
            else -> formatInlineMathAndMarkdown(clean, useSpanTokens)
        }
    }

    internal fun formatInlineMathAndMarkdown(input: String, useSpanTokens: Boolean = true): String {
        var s = input
        s = s.replace(Regex("__(.+?)__"), "**$1**")
        s = s.replace(Regex("`([^`]+)`"), "$1")
        s = s.replace("\\$", "\u0002DOLLAR\u0002")

        // Unwrap display math $$...$$ and \[...\], plus inline \(...\)
        s = s.replace(Regex("\\$\\$([\\s\\S]+?)\\$\\$")) { convertLatexExpression(it.groupValues[1], useSpanTokens) }
        s = s.replace(Regex("\\\\\\[([\\s\\S]+?)\\\\\\]")) { convertLatexExpression(it.groupValues[1], useSpanTokens) }
        s = s.replace(Regex("\\\\\\((.+?)\\\\\\)")) { convertLatexExpression(it.groupValues[1], useSpanTokens) }

        // Unwrap inline $...$ when it looks like LaTeX/math/units
        s = s.replace(Regex("\\$([^$\\n]+?)\\$")) { m ->
            val inner = m.groupValues[1]
            val looksMath = !inner.startsWith(" ") && !inner.endsWith(" ") && (
                inner.contains('\\') ||
                    inner.contains('^') ||
                    inner.contains('_') ||
                    inner.contains('{') ||
                    inner.contains('=') ||
                    inner.contains('+') ||
                    inner.contains('<') ||
                    inner.contains('>') ||
                    inner.length <= 28
                )
            if (looksMath) convertLatexExpression(inner, useSpanTokens) else m.value
        }

        // Convert any stray LaTeX commands / simple exponents outside $...$ delimiters too (e.g., (\sin x)' or e^x)
        if (s.contains('\\') || s.contains('^') || Regex("[A-Za-z∫∑∏]\\w*_[A-Za-z0-9{]").containsMatchIn(s)) {
            s = convertLatexExpression(s, useSpanTokens, onlySafeScripts = true)
        }

        // Clean single-star *italic* without touching arithmetic like 2 * 3
        s = s.replace(Regex("(?<!\\*)\\*(?!\\s)([^\\*\\n]+?)(?<!\\s)\\*(?!\\*)"), "$1")
        s = s.replace("\u0002DOLLAR\u0002", "$")
        return s
    }

    internal fun convertLatexExpression(
        expr: String,
        useSpanTokens: Boolean = true,
        onlySafeScripts: Boolean = false
    ): String {
        var s = expr.trim()

        // Strip layout-only LaTeX spacing/delimiters
        s = s.replace("\\left", "")
            .replace("\\right", "")
            .replace("\\bigl", "")
            .replace("\\bigr", "")
            .replace("\\Bigl", "")
            .replace("\\Bigr", "")
            .replace("\\qquad", "  ")
            .replace("\\quad", " ")
            .replace("\\,", " ")
            .replace("\\:", " ")
            .replace("\\;", " ")
            .replace("\\!", "")
            .replace("\\|", "‖")
            .replace("\\%", "%")
            .replace("\\&", "&")
            .replace("\\limits", "")
            .replace("\\displaystyle", "")

        // Unwrap \text{...}, \mathrm{...}, etc.
        val textCmdRegex = Regex("\\\\(?:text|mathrm|mathbf|textbf|textit|mathit|operatorname|rm|bf)\\s*\\{([^{}]*)\\}")
        repeat(3) {
            s = s.replace(textCmdRegex) { it.groupValues[1] }
        }

        // Accents: \vec{x}, \hat{x}, \bar{x}, \overline{x}
        s = s.replace(Regex("\\\\vec\\s*\\{([^{}]+)\\}")) { "${it.groupValues[1]}⃗" }
            .replace(Regex("\\\\hat\\s*\\{([^{}]+)\\}")) { "${it.groupValues[1]}̂" }
            .replace(Regex("\\\\(?:bar|overline)\\s*\\{([^{}]+)\\}")) { "${it.groupValues[1]}̄" }

        // Fractions \frac{a}{b} -> inline a/b or (a)/(b)
        val fracRegex = Regex("\\\\d?frac\\s*\\{([^{}]+)\\}\\s*\\{([^{}]+)\\}")
        repeat(3) {
            s = s.replace(fracRegex) { m ->
                val num = m.groupValues[1].trim()
                val den = m.groupValues[2].trim()
                val cleanNum = if (num.contains(' ') || num.contains('+') || num.contains('-')) "($num)" else num
                val cleanDen = if (den.contains(' ') || den.contains('+') || den.contains('-')) "($den)" else den
                "$cleanNum/$cleanDen"
            }
        }

        // Convert \sqrt[n]{x} and \sqrt{x}
        s = s.replace(Regex("\\\\sqrt\\s*\\[([^\\]]+)\\]\\s*\\{([^{}]+)\\}")) { m ->
            val root = formatScriptToken(m.groupValues[1].trim(), isSuper = true, useSpanTokens = useSpanTokens)
            val inner = m.groupValues[2].trim()
            if (inner.length == 1) "${root}√$inner" else "${root}√($inner)"
        }
        s = s.replace(Regex("\\\\sqrt\\s*\\{([^{}]+)\\}")) { m ->
            val inner = m.groupValues[1].trim()
            if (inner.length == 1) "√$inner" else "√($inner)"
        }

        // Degree shorthand
        s = s.replace(Regex("\\^\\s*\\{\\s*\\\\circ\\s*\\}"), "°")
            .replace(Regex("\\^\\s*\\\\circ(?![a-zA-Z])"), "°")

        // Named LaTeX symbols & functions -> Unicode / readable names
        for ((cmd, sym) in latexSymbols) {
            s = s.replace(Regex(Regex.escape(cmd) + "(?![a-zA-Z])"), sym)
        }

        // Integral/Sum limits like ∫_a^b -> ∫ₐᵇ
        s = s.replace(Regex("\\^\\{([^{}]+)\\}")) { m ->
            formatScriptToken(m.groupValues[1].trim(), isSuper = true, useSpanTokens = useSpanTokens)
        }
        s = s.replace(Regex("\\^([A-Za-z0-9+\\-])")) { m ->
            formatScriptToken(m.groupValues[1], isSuper = true, useSpanTokens = useSpanTokens)
        }
        s = s.replace(Regex("_\\{([^{}]+)\\}")) { m ->
            formatScriptToken(m.groupValues[1].trim(), isSuper = false, useSpanTokens = useSpanTokens)
        }
        if (onlySafeScripts) {
            s = s.replace(Regex("(?<=[A-Za-z0-9∫∑∏])_([A-Za-z0-9])")) { m ->
                formatScriptToken(m.groupValues[1], isSuper = false, useSpanTokens = useSpanTokens)
            }
        } else {
            s = s.replace(Regex("_([A-Za-z0-9])")) { m ->
                formatScriptToken(m.groupValues[1], isSuper = false, useSpanTokens = useSpanTokens)
            }
        }

        s = s.replace("{", "").replace("}", "")
        s = s.replace(Regex(" {2,}"), " ").trim()
        return s
    }

    private fun formatScriptToken(raw: String, isSuper: Boolean, useSpanTokens: Boolean): String {
        val clean = raw.trim()
        val unicodeMapped = toUnicodeScript(clean, if (isSuper) superMap else subMap)
        if (unicodeMapped != null) return unicodeMapped
        if (useSpanTokens) {
            return (if (isSuper) MARK_SUP_OPEN else MARK_SUB_OPEN) + clean + MARK_SCRIPT_CLOSE
        }
        return if (clean.length == 1) {
            (if (isSuper) "^" else "_") + clean
        } else {
            (if (isSuper) "^(" else "_(") + clean + ")"
        }
    }

    private fun toUnicodeScript(raw: String, table: Map<Char, Char>): String? {
        if (raw.isEmpty()) return null
        val out = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch == ' ') continue
            val mapped = table[ch] ?: return null
            out.append(mapped)
        }
        return out.toString()
    }
}
