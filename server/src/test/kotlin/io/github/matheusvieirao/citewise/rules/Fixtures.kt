package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.catalog.InMemoryRuleCatalog
import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentMetadata
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.ReportingPeriod
import io.github.matheusvieirao.citewise.rules.parser.DocumentParser
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument
import java.time.LocalDate

object Fixtures {
    val emptyCatalog: RuleCatalog = InMemoryRuleCatalog(emptyList())

    fun cleanText(type: DocumentType): String = when (type) {
        DocumentType.LEASE_AMENDMENT -> """
            HEADER
            Property: Northwind Residences - Maple Court
            Reporting Period: 2026-01-01 to 2026-01-31
            Document Date: 2026-01-15
            Tenant: Jordan Example
            Unit: B-204
            Effective Date: 2026-01-20

            BODY
            The monthly rent is ${'$'} 1,250.00 (one thousand two hundred fifty dollars and 00/100).
            This fictional amendment is governed by NHR Art. 12, §3, item II.

            SIGNATURES
            Property: Northwind Residences - Maple Court
            Reporting Period: 2026-01-01 to 2026-01-31
        """.trimIndent()

        DocumentType.EXPENSE_REPORT -> """
            HEADER
            Property: Northwind Residences - Cedar Heights
            Reporting Period: 2026-02-01 to 2026-02-28
            Document Date: 2026-02-20
            Submitted By: Jordan Example
            Expense Category: Maintenance
            Total Amount: ${'$'} 85.50 (eighty-five dollars and 50/100)

            BODY
            An expense of ${'$'} 85.50 (eighty-five dollars and 50/100) was incurred for a fictional repair
            under NHR Art. 5, §1, item I.

            SIGNATURES
            Property: Northwind Residences - Cedar Heights
            Reporting Period: 2026-02-01 to 2026-02-28
        """.trimIndent()

        DocumentType.RESIDENT_NOTICE -> """
            HEADER
            Property: Northwind Residences - Pine Terrace
            Reporting Period: 2026-03-01 to 2026-03-31
            Document Date: 2026-03-14
            Recipient: Jordan Example
            Unit: C-301
            Notice Type: Inspection Notice

            BODY
            This fictional notice explains an inspection and refers to NHR Art. 30, §1.

            SIGNATURES
            Property: Northwind Residences - Pine Terrace
            Reporting Period: 2026-03-01 to 2026-03-31
        """.trimIndent()
    }

    fun cleanMetadata(type: DocumentType): DocumentMetadata = when (type) {
        DocumentType.LEASE_AMENDMENT -> DocumentMetadata(
            propertyName = "Northwind Residences - Maple Court",
            reportingPeriod = ReportingPeriod(
                start = LocalDate.parse("2026-01-01"),
                end = LocalDate.parse("2026-01-31"),
            ),
        )

        DocumentType.EXPENSE_REPORT -> DocumentMetadata(
            propertyName = "Northwind Residences - Cedar Heights",
            reportingPeriod = ReportingPeriod(
                start = LocalDate.parse("2026-02-01"),
                end = LocalDate.parse("2026-02-28"),
            ),
        )

        DocumentType.RESIDENT_NOTICE -> DocumentMetadata(
            propertyName = "Northwind Residences - Pine Terrace",
            reportingPeriod = ReportingPeriod(
                start = LocalDate.parse("2026-03-01"),
                end = LocalDate.parse("2026-03-31"),
            ),
        )
    }

    fun cleanRequest(type: DocumentType): DocumentSubmissionRequest = DocumentSubmissionRequest(
        documentType = type,
        text = cleanText(type),
        metadata = cleanMetadata(type),
    )

    fun parse(
        text: String,
        type: DocumentType = DocumentType.RESIDENT_NOTICE,
        metadata: DocumentMetadata? = null,
    ): ParsedDocument = DocumentParser().parse(type, text, metadata)

    fun allRulesProfile(
        type: DocumentType = DocumentType.RESIDENT_NOTICE,
        channel: AnalysisChannel = AnalysisChannel.WEB,
        overrides: Map<RuleCode, io.github.matheusvieirao.citewise.contract.FindingSeverity> = emptyMap(),
    ): AnalysisProfile = AnalysisProfile(
        name = "test-${type.name.lowercase()}-${channel.name.lowercase()}",
        documentType = type,
        channel = channel,
        enabledRules = RuleCode.entries.map { EnabledRule(it, overrides[it]) },
    )

    fun analyze(
        document: ParsedDocument,
        profile: AnalysisProfile = allRulesProfile(document.documentType),
        catalog: RuleCatalog = emptyCatalog,
    ): List<Finding> =
        AnalysisEngine(RuleRegistry(DefaultRules.all)).analyze(document, profile, catalog)
}
