package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.FindingSeverity
import io.github.matheusvieirao.citewise.rules.impl.InvalidDateRule
import io.github.matheusvieirao.citewise.rules.impl.MissingRequiredFieldRule
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

class AnalysisEngineTest {

    private val engine = AnalysisEngine(RuleRegistry(DefaultRules.all))

    @Test
    fun `disabled rules do not run even when the document would trigger them`() {
        val document = Fixtures.parse("", DocumentType.LEASE_AMENDMENT)
        val profile = AnalysisProfile(
            name = "date-only",
            documentType = DocumentType.LEASE_AMENDMENT,
            channel = AnalysisChannel.WEB,
            enabledRules = listOf(EnabledRule(RuleCode.INVALID_DATE)),
        )

        val findings = engine.analyze(document, profile, Fixtures.emptyCatalog)

        assertTrue(findings.isEmpty())
    }

    @ParameterizedTest
    @EnumSource(DocumentType::class)
    fun `empty document yields only required-field findings for its type`(type: DocumentType) {
        val document = Fixtures.parse("", type)

        val findings = Fixtures.analyze(document, Fixtures.allRulesProfile(type))

        assertEquals(6, findings.size)
        assertTrue(findings.all { it.code == RuleCode.MISSING_REQUIRED_FIELD })
    }

    @Test
    fun `enabled missing-field rule runs and severity override is applied`() {
        val document = Fixtures.parse("", DocumentType.LEASE_AMENDMENT)
        val profile = AnalysisProfile(
            name = "missing-fields-info",
            documentType = DocumentType.LEASE_AMENDMENT,
            channel = AnalysisChannel.WEB,
            enabledRules = listOf(
                EnabledRule(RuleCode.MISSING_REQUIRED_FIELD, FindingSeverity.INFO),
            ),
        )

        val findings = engine.analyze(document, profile, Fixtures.emptyCatalog)

        assertTrue(findings.isNotEmpty())
        assertTrue(findings.all { it.code == RuleCode.MISSING_REQUIRED_FIELD })
        assertTrue(findings.all { it.severity == FindingSeverity.INFO })
    }

    @Test
    fun `without override the rule default severity is used`() {
        val document = Fixtures.parse("", DocumentType.LEASE_AMENDMENT)
        val profile = AnalysisProfile(
            name = "missing-fields-default",
            documentType = DocumentType.LEASE_AMENDMENT,
            channel = AnalysisChannel.WEB,
            enabledRules = listOf(EnabledRule(RuleCode.MISSING_REQUIRED_FIELD)),
        )

        val findings = engine.analyze(document, profile, Fixtures.emptyCatalog)

        assertTrue(findings.all { it.severity == FindingSeverity.ERROR })
    }

    @Test
    fun `findings are deterministically ordered and overlapping spans are preserved`() {
        val text = "abcdefghij"
        val amountRule = FixedRule(
            RuleCode.AMOUNT_WORDS_MISMATCH,
            listOf(
                RuleFinding(RuleCode.AMOUNT_WORDS_MISMATCH, 1, 5, "A1"),
                RuleFinding(RuleCode.AMOUNT_WORDS_MISMATCH, 0, 2, "A0"),
            ),
        )
        val dateRule = FixedRule(
            RuleCode.INVALID_DATE,
            listOf(RuleFinding(RuleCode.INVALID_DATE, 3, 8, "B3")),
        )
        val localEngine = AnalysisEngine(RuleRegistry(listOf(dateRule, amountRule)))
        val document = Fixtures.parse(text)
        val profile = AnalysisProfile(
            name = "overlap",
            documentType = DocumentType.RESIDENT_NOTICE,
            channel = AnalysisChannel.WEB,
            enabledRules = listOf(
                EnabledRule(RuleCode.AMOUNT_WORDS_MISMATCH),
                EnabledRule(RuleCode.INVALID_DATE),
            ),
        )

        val findings = localEngine.analyze(document, profile, Fixtures.emptyCatalog)

        assertEquals(listOf(0, 1, 3), findings.map { it.start })
        assertEquals(listOf("A0", "A1", "B3"), findings.map { it.message })
        assertEquals(listOf("ab", "bcde", "defgh"), findings.map { it.excerpt })
        assertTrue(findings[1].start < findings[2].start && findings[2].start < findings[1].end)
    }

    @Test
    fun `overlapping findings from two real rules are both kept`() {
        val text = "BODY\nFee: \$ 100.00 (one hundred one dollars and 00/100 for CPF 111.111.111-11)."
        val profile = AnalysisProfile(
            name = "real-overlap",
            documentType = DocumentType.RESIDENT_NOTICE,
            channel = AnalysisChannel.WEB,
            enabledRules = listOf(
                EnabledRule(RuleCode.AMOUNT_WORDS_MISMATCH),
                EnabledRule(RuleCode.INVALID_TAX_ID),
            ),
        )
        val document = Fixtures.parse(text)

        val findings = engine.analyze(document, profile, Fixtures.emptyCatalog)

        assertEquals(
            listOf(RuleCode.AMOUNT_WORDS_MISMATCH, RuleCode.INVALID_TAX_ID),
            findings.map { it.code },
        )
        val amount = findings[0]
        val taxId = findings[1]
        assertTrue(amount.start <= taxId.start && taxId.start < amount.end)
        assertFalse(amount.excerpt.contains("111.111.111-11"))
        assertTrue(amount.excerpt.contains("***.***.***-**"))
    }

    @Test
    fun `excerpt is truncated to 120 characters with an ellipsis`() {
        val text = "x".repeat(200)
        val rule = FixedRule(
            RuleCode.INVALID_DATE,
            listOf(RuleFinding(RuleCode.INVALID_DATE, 0, text.length, "long")),
        )
        val localEngine = AnalysisEngine(RuleRegistry(listOf(rule)))
        val profile = AnalysisProfile(
            name = "long-excerpt",
            documentType = DocumentType.RESIDENT_NOTICE,
            channel = AnalysisChannel.WEB,
            enabledRules = listOf(EnabledRule(RuleCode.INVALID_DATE)),
        )

        val finding = localEngine.analyze(Fixtures.parse(text), profile, Fixtures.emptyCatalog).single()

        assertEquals(120, finding.excerpt.length)
        assertTrue(finding.excerpt.endsWith("..."))
    }

    @Test
    fun `tax ID in excerpt is masked and the raw identifier never appears`() {
        val text = "BODY\nTax ID: 529.982.247-24"
        val profile = AnalysisProfile(
            name = "tax-only",
            documentType = DocumentType.RESIDENT_NOTICE,
            channel = AnalysisChannel.WEB,
            enabledRules = listOf(EnabledRule(RuleCode.INVALID_TAX_ID)),
        )
        val finding = engine.analyze(Fixtures.parse(text), profile, Fixtures.emptyCatalog).single()

        assertEquals("***.***.***-**", finding.excerpt)
        assertFalse(finding.excerpt.contains("529"))
        assertFalse(finding.message.contains("529"))
        assertFalse(finding.suggestions.joinToString(" ").contains("529"))
    }

    @Test
    fun `profile with duplicate rule selection and mismatched document type are rejected`() {
        val document = Fixtures.parse("", DocumentType.LEASE_AMENDMENT)
        val duplicate = Fixtures.allRulesProfile(DocumentType.LEASE_AMENDMENT).let {
            it.copy(enabledRules = it.enabledRules + EnabledRule(RuleCode.INVALID_DATE))
        }
        val wrongType = Fixtures.allRulesProfile(DocumentType.EXPENSE_REPORT)

        assertThrows(IllegalArgumentException::class.java) {
            engine.analyze(document, duplicate, Fixtures.emptyCatalog)
        }
        assertThrows(IllegalArgumentException::class.java) {
            engine.analyze(document, wrongType, Fixtures.emptyCatalog)
        }
    }

    @Test
    fun `rule returning a span outside the document is rejected`() {
        val rule = FixedRule(
            RuleCode.INVALID_DATE,
            listOf(RuleFinding(RuleCode.INVALID_DATE, 0, 999, "bad span")),
        )
        val localEngine = AnalysisEngine(RuleRegistry(listOf(rule)))
        val profile = AnalysisProfile(
            name = "bad-span",
            documentType = DocumentType.RESIDENT_NOTICE,
            channel = AnalysisChannel.WEB,
            enabledRules = listOf(EnabledRule(RuleCode.INVALID_DATE)),
        )

        assertThrows(IllegalArgumentException::class.java) {
            localEngine.analyze(Fixtures.parse("short"), profile, Fixtures.emptyCatalog)
        }
    }

    @Test
    fun `all rule code defaults are represented by default registry`() {
        val registered = RuleRegistry(DefaultRules.all).all().map { it.code }.toSet()

        assertEquals(RuleCode.entries.toSet(), registered)
        assertTrue(MissingRequiredFieldRule().code == RuleCode.MISSING_REQUIRED_FIELD)
        assertTrue(InvalidDateRule().code == RuleCode.INVALID_DATE)
    }

    private class FixedRule(
        override val code: RuleCode,
        private val output: List<RuleFinding>,
    ) : ReviewRule {
        override fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding> = output
    }
}
