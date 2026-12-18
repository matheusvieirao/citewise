package io.github.matheusvieirao.citewise.rules.impl

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.rules.RuleCode
import io.github.matheusvieirao.citewise.rules.RuleFinding
import io.github.matheusvieirao.citewise.rules.ReviewRule
import io.github.matheusvieirao.citewise.rules.parser.DocumentSection
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument

class InvalidDateRule : ReviewRule {
    override val code: RuleCode = RuleCode.INVALID_DATE

    override fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding> {
        val findings = mutableListOf<RuleFinding>()
        val periodField = document.field(DocumentSection.HEADER, "Reporting Period")
        val rawPeriod = periodField?.value
        val period = rawPeriod?.let(::parseReportingPeriod)

        if (periodField != null && rawPeriod != null && !hasReportingPeriodShape(rawPeriod)) {
            findings += RuleFinding(
                code = code,
                start = periodField.valueStart,
                end = periodField.valueEnd,
                message = "Reporting Period must use the format YYYY-MM-DD to YYYY-MM-DD.",
                suggestions = listOf("Use an ISO date range, for example 2026-01-01 to 2026-01-31."),
            )
        } else if (periodField != null && rawPeriod != null && period != null && period.start > period.end) {
            findings += RuleFinding(
                code = code,
                start = periodField.valueStart,
                end = periodField.valueEnd,
                message = "Reporting period start ${period.start} is after its end ${period.end}.",
                suggestions = listOf("Make the reporting period start on or before its end date."),
            )
        }

        val validRange = period?.takeIf { it.start <= it.end }
        for (mention in DateScanner.scan(document.text)) {
            val date = mention.localDateOrNull()
            if (date == null) {
                findings += RuleFinding(
                    code = code,
                    start = mention.start,
                    end = mention.end,
                    message = "The date '${mention.iso()}' is not a valid calendar date.",
                )
            } else if (validRange != null && (date < validRange.start || date > validRange.end)) {
                findings += RuleFinding(
                    code = code,
                    start = mention.start,
                    end = mention.end,
                    message = "The date $date is outside the reporting period ${validRange.describe()}.",
                    suggestions = listOf("Use a date within the reporting period declared in the HEADER."),
                )
            }
        }
        return findings
    }
}
