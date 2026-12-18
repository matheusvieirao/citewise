package io.github.matheusvieirao.citewise.rules.impl

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.rules.RuleCode
import io.github.matheusvieirao.citewise.rules.RuleFinding
import io.github.matheusvieirao.citewise.rules.ReviewRule
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument
import java.math.BigDecimal
import java.util.Locale

class AmountWordsMismatchRule : ReviewRule {
    override val code: RuleCode = RuleCode.AMOUNT_WORDS_MISMATCH

    override fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding> {
        val text = document.text
        val findings = mutableListOf<RuleFinding>()
        for (numeric in AmountTextParser.numericAmounts(text)) {
            val parsed = AmountTextParser.amountInWordsAfter(text, numeric) ?: continue
            if (parsed.value.compareTo(numeric.value) != 0) {
                findings += RuleFinding(
                    code = code,
                    start = numeric.start,
                    end = parsed.spanEndExclusive,
                    message = "The numeric amount ${formatUsd(numeric.value)} does not match the amount in words " +
                        "(${formatUsd(parsed.value)}).",
                    suggestions = listOf(
                        "Make the numeric amount and the amount in words agree.",
                        "If the words are correct, change the numeric amount to ${formatUsd(parsed.value)}.",
                    ),
                )
            }
        }
        return findings
    }

    private fun formatUsd(value: BigDecimal): String =
        "$ " + String.format(Locale.US, "%,.2f", value)
}

data class ParsedNumericAmount(
    val value: BigDecimal,
    val start: Int,
    val endExclusive: Int,
)

data class ParsedWordsAmount(
    val value: BigDecimal,
    val spanEndExclusive: Int,
)

/**
 * Parses only the canonical English forms accepted by the review domain:
 *
 *   $ 1,250.00 (one thousand two hundred fifty dollars and 00/100)
 *   $ 0.50 zero dollars and fifty cents
 *
 * Whitespace, including line breaks, is allowed inside the numeric part after
 * the dollar sign and inside the words. Parentheses around the words are
 * optional. The words parser consumes a valid prefix, so normal sentence text
 * after the amount is ignored. Unknown forms are not treated as an amount in
 * words and therefore do not trigger this rule.
 */
object AmountTextParser {
    private val NUMERIC_AMOUNT = Regex(
        """\$\s*((?:\d{1,3}(?:,\d{3})+|\d+)(?:\.\s*\d{2})?)(?![0-9A-Za-z])""",
    )
    private val WORD_TOKEN = Regex("""\d{1,2}\s*/\s*\d{2,3}|[A-Za-z]+""")
    private val UNITS = mapOf(
        "zero" to 0L, "one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L,
        "five" to 5L, "six" to 6L, "seven" to 7L, "eight" to 8L, "nine" to 9L,
        "ten" to 10L, "eleven" to 11L, "twelve" to 12L, "thirteen" to 13L,
        "fourteen" to 14L, "fifteen" to 15L, "sixteen" to 16L, "seventeen" to 17L,
        "eighteen" to 18L, "nineteen" to 19L,
    )
    private val TENS = mapOf(
        "twenty" to 20L, "thirty" to 30L, "forty" to 40L, "fifty" to 50L,
        "sixty" to 60L, "seventy" to 70L, "eighty" to 80L, "ninety" to 90L,
    )
    private const val MAX_DOLLARS = 999_999_999L
    private const val MAX_WORD_TOKENS = 48

    fun numericAmounts(text: String): List<ParsedNumericAmount> =
        NUMERIC_AMOUNT.findAll(text).mapNotNull { match ->
            val raw = match.groupValues[1].replace(Regex("\\s+"), "")
            val numeric = parseNumeric(raw) ?: return@mapNotNull null
            ParsedNumericAmount(
                value = numeric,
                start = match.range.first,
                endExclusive = match.range.last + 1,
            )
        }.toList()

    fun amountInWordsAfter(text: String, numeric: ParsedNumericAmount): ParsedWordsAmount? {
        val afterNumeric = numeric.endExclusive
        var cursor = skipWhitespace(text, afterNumeric)
        if (cursor >= text.length) return null

        if (text[cursor] == '(') {
            val close = text.indexOf(')', cursor + 1)
            if (close < 0) return null
            val parsed = parseWords(text, cursor + 1, close) ?: return null
            return parsed.copy(spanEndExclusive = close + 1)
        }

        while (cursor < text.length && text[cursor] in ",:-–—") cursor++
        cursor = skipWhitespace(text, cursor)
        if (cursor >= text.length) return null
        val limit = naturalLimit(text, cursor)
        return parseWords(text, cursor, limit)
    }

    private fun naturalLimit(text: String, start: Int): Int {
        val upperBound = minOf(text.length, start + 400)
        var index = start
        while (index < upperBound) {
            val c = text[index]
            if (c == '$' || c == ';') return index
            if (c == '.' && (index + 1 >= text.length || text[index + 1].isWhitespace() || text[index + 1] == ')')) {
                return index
            }
            index++
        }
        return index
    }

    private fun parseNumeric(raw: String): BigDecimal? {
        val parts = raw.split('.', limit = 2)
        val integerText = parts[0].replace(",", "")
        if (integerText.isEmpty() || !integerText.all { it.isDigit() }) return null
        val cents = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return try {
            BigDecimal(integerText).add(BigDecimal.valueOf(cents.toLong(), 2))
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun parseWords(text: String, start: Int, end: Int): ParsedWordsAmount? {
        if (end <= start) return null
        val tokens = WORD_TOKEN.findAll(text.substring(start, end))
            .map { WordToken(it.value.lowercase(Locale.ROOT), start + it.range.first, start + it.range.last + 1) }
            .take(MAX_WORD_TOKENS)
            .toList()
        if (tokens.isEmpty()) return null

        var index = 0
        var total = 0L
        var current = 0L
        var sawNumber = false
        var dollarTokenIndex = -1

        while (index < tokens.size) {
            val word = tokens[index].text
            if (word == "dollar" || word == "dollars") {
                dollarTokenIndex = index
                break
            }
            if (word == "and") {
                index++
                continue
            }
            when (word) {
                "hundred" -> {
                    if (!sawNumber || current == 0L) return null
                    if (current > MAX_DOLLARS / 100) return null
                    current *= 100
                }

                "thousand" -> {
                    if (!sawNumber || current == 0L) return null
                    if (current > MAX_DOLLARS / 1_000) return null
                    val add = current * 1_000
                    if (total > MAX_DOLLARS - add) return null
                    total += add
                    current = 0
                }

                "million" -> {
                    if (!sawNumber || current == 0L) return null
                    if (current > MAX_DOLLARS / 1_000_000) return null
                    val add = current * 1_000_000
                    if (total > MAX_DOLLARS - add) return null
                    total += add
                    current = 0
                }

                else -> {
                    val increment = UNITS[word] ?: TENS[word] ?: return null
                    current += increment
                    sawNumber = true
                }
            }
            index++
        }
        if (!sawNumber || dollarTokenIndex < 0) return null
        if (total > MAX_DOLLARS - current) return null
        total += current
        if (total !in 0..MAX_DOLLARS) return null

        val centsResult = parseCents(tokens, dollarTokenIndex + 1)
        val cents = centsResult?.first ?: 0
        val lastTokenIndex = centsResult?.second?.minus(1) ?: dollarTokenIndex
        val value = BigDecimal(total).add(BigDecimal.valueOf(cents.toLong(), 2))
        return ParsedWordsAmount(
            value = value,
            spanEndExclusive = tokens[lastTokenIndex].endExclusive,
        )
    }

    private fun parseCents(tokens: List<WordToken>, afterDollar: Int): Pair<Int, Int>? {
        var index = afterDollar
        if (index < tokens.size && tokens[index].text == "and") index++
        if (index >= tokens.size) return null

        val fraction = FRACTION.matchEntire(tokens[index].text)
        if (fraction != null) {
            val numerator = fraction.groupValues[1].replace(" ", "").toIntOrNull() ?: return null
            val denominator = fraction.groupValues[2].toIntOrNull() ?: return null
            if (denominator != 100 || numerator !in 0..99) return null
            index++
            if (index < tokens.size && (tokens[index].text == "cent" || tokens[index].text == "cents")) index++
            return numerator to index
        }

        var value = 0
        var sawNumber = false
        while (index < tokens.size && index < afterDollar + 8) {
            val word = tokens[index].text
            if (word == "cent" || word == "cents") {
                if (!sawNumber || value > 99) return null
                return value to index + 1
            }
            if (word == "and") {
                index++
                continue
            }
            val increment = UNITS[word] ?: TENS[word] ?: return null
            value += increment.toInt()
            sawNumber = true
            if (value > 99) return null
            index++
        }
        return null
    }

    private val FRACTION = Regex("""(\d{1,2})\s*/\s*(\d{2,3})""")

    private fun skipWhitespace(text: String, from: Int): Int {
        var index = from
        while (index < text.length && text[index].isWhitespace()) index++
        return index
    }

    private data class WordToken(
        val text: String,
        val start: Int,
        val endExclusive: Int,
    )
}
