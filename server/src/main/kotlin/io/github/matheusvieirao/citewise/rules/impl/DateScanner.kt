package io.github.matheusvieirao.citewise.rules.impl

import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale

data class DateMention(
    val start: Int,
    val end: Int,
    val year: Int,
    val month: Int,
    val day: Int,
) {
    fun localDateOrNull(): LocalDate? =
        try {
            LocalDate.of(year, month, day)
        } catch (_: DateTimeException) {
            null
        }

    fun iso(): String = "%04d-%02d-%02d".format(year, month, day)
}

object DateScanner {
    private val ISO_DATE = Regex("""(?<![0-9])(\d{4})-(\d{2})-(\d{2})(?![0-9])""")
    private val DAY_MONTH_YEAR = Regex(
        """(?<![A-Za-z0-9])(\d{1,2})(?:st|nd|rd|th)?\s+([A-Za-z]{3,9})\s+(\d{4})(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE,
    )
    private val MONTHS = mapOf(
        "january" to 1, "february" to 2, "march" to 3, "april" to 4,
        "may" to 5, "june" to 6, "july" to 7, "august" to 8,
        "september" to 9, "october" to 10, "november" to 11, "december" to 12,
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4,
        "jun" to 6, "jul" to 7, "aug" to 8, "sep" to 9,
        "oct" to 10, "nov" to 11, "dec" to 12,
    )

    fun scan(text: String): List<DateMention> {
        val found = mutableListOf<DateMention>()
        ISO_DATE.findAll(text).forEach { match ->
            found += DateMention(
                start = match.range.first,
                end = match.range.last + 1,
                year = match.groupValues[1].toInt(),
                month = match.groupValues[2].toInt(),
                day = match.groupValues[3].toInt(),
            )
        }
        DAY_MONTH_YEAR.findAll(text).forEach { match ->
            val month = MONTHS[match.groupValues[2].lowercase(Locale.ROOT)] ?: return@forEach
            found += DateMention(
                start = match.range.first,
                end = match.range.last + 1,
                year = match.groupValues[3].toInt(),
                month = month,
                day = match.groupValues[1].toInt(),
            )
        }
        val result = mutableListOf<DateMention>()
        var lastEnd = -1
        for (mention in found.sortedWith(compareBy<DateMention>({ it.start }, { it.end }))) {
            if (mention.start >= lastEnd) {
                result += mention
                lastEnd = mention.end
            }
        }
        return result
    }
}
