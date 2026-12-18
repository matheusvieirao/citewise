package io.github.matheusvieirao.citewise.rules.impl

import io.github.matheusvieirao.citewise.contract.ReportingPeriod
import java.time.LocalDate

internal val REPORTING_PERIOD_REGEX = Regex(
    """^\s*(\d{4}-\d{2}-\d{2})\s+to\s+(\d{4}-\d{2}-\d{2})\s*$""",
    RegexOption.IGNORE_CASE,
)

internal fun parseReportingPeriod(value: String): ReportingPeriod? {
    val match = REPORTING_PERIOD_REGEX.matchEntire(value) ?: return null
    return try {
        ReportingPeriod(
            start = LocalDate.parse(match.groupValues[1]),
            end = LocalDate.parse(match.groupValues[2]),
        )
    } catch (_: RuntimeException) {
        null
    }
}

internal fun hasReportingPeriodShape(value: String): Boolean =
    REPORTING_PERIOD_REGEX.matches(value)

internal fun ReportingPeriod.describe(): String = "$start to $end"
