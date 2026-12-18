package io.github.matheusvieirao.citewise.rules.impl

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.rules.RuleCode
import io.github.matheusvieirao.citewise.rules.RuleFinding
import io.github.matheusvieirao.citewise.rules.ReviewRule
import io.github.matheusvieirao.citewise.rules.parser.DocumentSection
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument
import io.github.matheusvieirao.citewise.rules.parser.normalizeFieldKey

object RequiredHeaderFields {
    val common: List<String> = listOf(
        "Property",
        "Reporting Period",
        "Document Date",
    )
    val typeSpecific: Map<DocumentType, List<String>> = mapOf(
        DocumentType.LEASE_AMENDMENT to listOf("Tenant", "Unit", "Effective Date"),
        DocumentType.EXPENSE_REPORT to listOf("Submitted By", "Expense Category", "Total Amount"),
        DocumentType.RESIDENT_NOTICE to listOf("Recipient", "Unit", "Notice Type"),
    )

    fun forType(type: DocumentType): List<String> =
        common + (typeSpecific[type] ?: error("No required fields defined for $type"))
}

class MissingRequiredFieldRule : ReviewRule {
    override val code: RuleCode = RuleCode.MISSING_REQUIRED_FIELD

    override fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding> {
        val insertionOffset = document.section(DocumentSection.HEADER)?.contentEnd ?: 0
        return RequiredHeaderFields.forType(document.documentType).mapNotNull { label ->
            val normalized = normalizeFieldKey(label)
            val present = document.headerFields.any { it.key == normalized && it.value != null }
            if (present) {
                null
            } else {
                RuleFinding(
                    code = code,
                    start = insertionOffset,
                    end = insertionOffset,
                    message = "Required HEADER field '$label' is missing or blank.",
                    suggestions = listOf("Add the '$label' field to the HEADER section."),
                )
            }
        }
    }
}
