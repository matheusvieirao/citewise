package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.ReportingPeriod
import io.github.matheusvieirao.citewise.rules.impl.HeaderInconsistencyRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.time.LocalDate

class HeaderInconsistencyRuleTest {

    private val rule = HeaderInconsistencyRule()

    @ParameterizedTest
    @EnumSource(DocumentType::class)
    fun `consistent clean document produces no finding`(type: DocumentType) {
        val document = Fixtures.parse(Fixtures.cleanText(type), type, Fixtures.cleanMetadata(type))
        assertTrue(rule.evaluate(document, Fixtures.emptyCatalog).isEmpty())
    }

    @Test
    fun `property differs from request metadata`() {
        val type = DocumentType.LEASE_AMENDMENT
        val metadata = Fixtures.cleanMetadata(type).copy(propertyName = "Northwind Residences - Other Court")
        val text = Fixtures.cleanText(type)
        val finding = rule.evaluate(Fixtures.parse(text, type, metadata), Fixtures.emptyCatalog).single()

        assertTrue(finding.message.contains("request metadata propertyName"))
        assertEquals("Northwind Residences - Maple Court", text.substring(finding.start, finding.end))
    }

    @Test
    fun `reporting period differs from request metadata`() {
        val type = DocumentType.EXPENSE_REPORT
        val metadata = Fixtures.cleanMetadata(type).copy(
            reportingPeriod = ReportingPeriod(
                start = LocalDate.parse("2026-03-01"),
                end = LocalDate.parse("2026-03-31"),
            ),
        )
        val text = Fixtures.cleanText(type)
        val finding = rule.evaluate(Fixtures.parse(text, type, metadata), Fixtures.emptyCatalog).single()

        assertTrue(finding.message.contains("request metadata reportingPeriod"))
        assertEquals("2026-02-01 to 2026-02-28", text.substring(finding.start, finding.end))
    }

    @Test
    fun `property differs from signatures`() {
        val type = DocumentType.RESIDENT_NOTICE
        val text = replaceSignatureField(
            Fixtures.cleanText(type),
            "Property",
            "Northwind Residences - Different Building",
        )
        val finding = rule.evaluate(Fixtures.parse(text, type), Fixtures.emptyCatalog).single()

        assertTrue(finding.message.contains("SIGNATURES property"))
        assertTrue(text.substring(finding.start, finding.end).contains("Pine Terrace"))
    }

    @Test
    fun `reporting period differs from signatures`() {
        val type = DocumentType.RESIDENT_NOTICE
        val text = replaceSignatureField(
            Fixtures.cleanText(type),
            "Reporting Period",
            "2026-04-01 to 2026-04-30",
        )
        val finding = rule.evaluate(Fixtures.parse(text, type), Fixtures.emptyCatalog).single()

        assertTrue(finding.message.contains("SIGNATURES reporting period"))
        assertTrue(finding.message.contains("2026-03-01 to 2026-03-31"))
        assertTrue(finding.message.contains("2026-04-01 to 2026-04-30"))
    }

    @Test
    fun `case and repeated whitespace do not make a property inconsistent`() {
        val type = DocumentType.LEASE_AMENDMENT
        val metadata = Fixtures.cleanMetadata(type).copy(
            propertyName = "  northwind residences -  maple court  ",
        )
        val document = Fixtures.parse(Fixtures.cleanText(type), type, metadata)

        assertTrue(rule.evaluate(document, Fixtures.emptyCatalog).isEmpty())
    }

    @Test
    fun `absent signature fields and blank metadata property are not mismatches`() {
        val type = DocumentType.RESIDENT_NOTICE
        val headerOnly = Fixtures.cleanText(type).substringBefore("SIGNATURES") + "SIGNATURES\n"
        val metadata = Fixtures.cleanMetadata(type).copy(propertyName = "   ")
        val document = Fixtures.parse(headerOnly, type, metadata)

        assertTrue(rule.evaluate(document, Fixtures.emptyCatalog).isEmpty())
    }

    @Test
    fun `multiple real inconsistencies are all returned`() {
        val type = DocumentType.LEASE_AMENDMENT
        val metadata = Fixtures.cleanMetadata(type).copy(
            propertyName = "Northwind Residences - Other Court",
            reportingPeriod = ReportingPeriod(
                start = LocalDate.parse("2026-02-01"),
                end = LocalDate.parse("2026-02-28"),
            ),
        )
        val findings = rule.evaluate(
            Fixtures.parse(Fixtures.cleanText(type), type, metadata),
            Fixtures.emptyCatalog,
        )

        assertEquals(2, findings.size)
        assertTrue(findings.any { it.message.contains("request metadata propertyName") })
        assertTrue(findings.any { it.message.contains("request metadata reportingPeriod") })
    }

    private fun replaceSignatureField(text: String, label: String, value: String): String {
        val split = text.indexOf("SIGNATURES")
        val before = text.substring(0, split)
        val signaturePart = text.substring(split)
            .replace(Regex("(?m)^$label:.*$"), "$label: $value")
        return before + signaturePart
    }
}
