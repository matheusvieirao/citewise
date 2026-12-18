package io.github.matheusvieirao.citewise.rules.impl

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.rules.RuleCode
import io.github.matheusvieirao.citewise.rules.RuleFinding
import io.github.matheusvieirao.citewise.rules.ReviewRule
import io.github.matheusvieirao.citewise.rules.parser.DocumentSection
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument
import io.github.matheusvieirao.citewise.rules.parser.ParsedField
import java.util.Locale

class HeaderInconsistencyRule : ReviewRule {
    override val code: RuleCode = RuleCode.HEADER_INCONSISTENCY

    override fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding> {
        val findings = mutableListOf<RuleFinding>()
        val headerProperty = document.field(DocumentSection.HEADER, "Property")
        val headerPeriodField = document.field(DocumentSection.HEADER, "Reporting Period")
        val headerPeriod = headerPeriodField?.value?.let(::parseReportingPeriod)?.takeIf { it.start <= it.end }

        if (headerProperty?.value != null) {
            val expected = normalizeProperty(headerProperty.value)
            val signatureProperty = document.field(DocumentSection.SIGNATURES, "Property")?.value
            if (signatureProperty != null && normalizeProperty(signatureProperty) != expected) {
                findings += problem(
                    field = headerProperty,
                    message = "HEADER property differs from the SIGNATURES property.",
                    suggestion = "Use the same property name in HEADER and SIGNATURES.",
                )
            }
            val metadataProperty = document.metadata?.propertyName?.takeIf { it.isNotBlank() }
            if (metadataProperty != null && normalizeProperty(metadataProperty) != expected) {
                findings += problem(
                    field = headerProperty,
                    message = "HEADER property differs from the request metadata propertyName.",
                    suggestion = "Align the HEADER property with the request metadata propertyName.",
                )
            }
        }

        if (headerPeriodField != null && headerPeriod != null) {
            val signaturePeriod = document.field(DocumentSection.SIGNATURES, "Reporting Period")?.value
                ?.let(::parseReportingPeriod)
                ?.takeIf { it.start <= it.end }
            if (signaturePeriod != null && signaturePeriod != headerPeriod) {
                findings += problem(
                    field = headerPeriodField,
                    message = "HEADER reporting period ${headerPeriod.describe()} differs from " +
                        "SIGNATURES reporting period ${signaturePeriod.describe()}.",
                    suggestion = "Use the same reporting period in HEADER and SIGNATURES.",
                )
            }
            val metadataPeriod = document.metadata?.reportingPeriod
            if (metadataPeriod != null && metadataPeriod != headerPeriod) {
                findings += problem(
                    field = headerPeriodField,
                    message = "HEADER reporting period ${headerPeriod.describe()} differs from " +
                        "request metadata reportingPeriod ${metadataPeriod.describe()}.",
                    suggestion = "Align the HEADER reporting period with the request metadata reportingPeriod.",
                )
            }
        }
        return findings
    }

    private fun problem(field: ParsedField, message: String, suggestion: String): RuleFinding =
        RuleFinding(
            code = code,
            start = field.valueStart,
            end = field.valueEnd,
            message = message,
            suggestions = listOf(suggestion),
        )

    private fun normalizeProperty(value: String): String =
        value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
}
