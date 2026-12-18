package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.rules.impl.MissingRequiredFieldRule
import io.github.matheusvieirao.citewise.rules.impl.RequiredHeaderFields
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class MissingRequiredFieldRuleTest {

    private val rule = MissingRequiredFieldRule()

    @ParameterizedTest
    @EnumSource(DocumentType::class)
    fun `complete headers for every document type produce no findings`(type: DocumentType) {
        val document = Fixtures.parse(Fixtures.cleanText(type), type)
        assertTrue(rule.evaluate(document, Fixtures.emptyCatalog).isEmpty())
    }

    @Test
    fun `reports type-specific fields with a zero-length span at the end of HEADER`() {
        val text = """
            HEADER
            Property: Northwind Residences - Pine Terrace
            Reporting Period: 2026-03-01 to 2026-03-31
            Document Date: 2026-03-14

            SIGNATURES
            Property: Northwind Residences - Pine Terrace
        """.trimIndent()
        val document = Fixtures.parse(text, DocumentType.RESIDENT_NOTICE)
        val findings = rule.evaluate(document, Fixtures.emptyCatalog)

        assertEquals(3, findings.size)
        assertEquals(setOf("Recipient", "Unit", "Notice Type"), findings.map { missingLabel(it.message) }.toSet())
        assertTrue(findings.all { it.start == it.end && it.start == text.indexOf("SIGNATURES") })
    }

    @Test
    fun `whitespace-only field is missing`() {
        val text = Fixtures.cleanText(DocumentType.LEASE_AMENDMENT)
            .replace("Tenant: Jordan Example", "Tenant:      ")
        val findings = rule.evaluate(Fixtures.parse(text, DocumentType.LEASE_AMENDMENT), Fixtures.emptyCatalog)

        assertEquals(1, findings.size)
        assertTrue(findings.single().message.contains("'Tenant'"))
    }

    @ParameterizedTest
    @EnumSource(DocumentType::class)
    fun `empty document reports every required field for its type`(type: DocumentType) {
        val findings = rule.evaluate(Fixtures.parse("", type), Fixtures.emptyCatalog)

        assertEquals(RequiredHeaderFields.forType(type).size, findings.size)
        assertTrue(findings.all { it.start == 0 && it.end == 0 })
        assertEquals(
            RequiredHeaderFields.forType(type).toSet(),
            findings.map { missingLabel(it.message) }.toSet(),
        )
    }

    @Test
    fun `required fields differ by document type`() {
        val expected = mapOf(
            DocumentType.LEASE_AMENDMENT to setOf("Tenant", "Unit", "Effective Date"),
            DocumentType.EXPENSE_REPORT to setOf("Submitted By", "Expense Category", "Total Amount"),
            DocumentType.RESIDENT_NOTICE to setOf("Recipient", "Unit", "Notice Type"),
        )
        for ((type, labelsToRemove) in expected) {
            val headerWithoutTypeFields = Fixtures.cleanText(type).lineSequence()
                .filterNot { line -> labelsToRemove.any { line.startsWith("$it:") } }
                .joinToString("\n")
            val findings = rule.evaluate(Fixtures.parse(headerWithoutTypeFields, type), Fixtures.emptyCatalog)

            assertEquals(labelsToRemove, findings.map { missingLabel(it.message) }.toSet())
        }
    }

    private fun missingLabel(message: String): String = message.substringAfter("'").substringBefore("'")
}
