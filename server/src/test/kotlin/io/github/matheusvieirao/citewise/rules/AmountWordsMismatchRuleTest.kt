package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.rules.impl.AmountWordsMismatchRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class AmountWordsMismatchRuleTest {

    private val rule = AmountWordsMismatchRule()

    @ParameterizedTest
    @ValueSource(
        strings = [
            "\$ 0.00 (zero dollars and 00/100)",
            "\$ 0.50 (zero dollars and 50/100)",
            "\$ 1,250.00 (one thousand two hundred fifty dollars and 00/100)",
            "\$ 1,000.00 (one thousand dollars)",
            "\$ 12.34 (twelve dollars and thirty-four cents)",
            "\$ 123.45 (one hundred twenty-three dollars and forty-five cents)",
            "\$ 1,234.56 (one thousand two hundred and thirty-four dollars and fifty-six cents)",
            "\$ 2,500,000.00 (two million five hundred thousand dollars and 00/100)",
            "\$ 1,000,000.00 (one million dollars and zero cents)",
            "\$ 1,250.00 (one thousand two hundred\nfifty dollars and 00/100)",
            "\$ 1,250.\n00 (one thousand two hundred fifty dollars and 00/100)",
            "\$ 1,250.00\n(one thousand two hundred fifty dollars and 00/100)",
            "\$ 1,250.00 one thousand two hundred fifty dollars and 00/100.",
        ],
    )
    fun `matching amounts in numeric and word form produce no finding`(amountText: String) {
        assertTrue(findings(amountText).isEmpty())
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "\$ 1,250.00 (one thousand two hundred forty dollars and 00/100)",
            "\$ 12.34 (twelve dollars and 43/100)",
            "\$ 100.00 (one hundred dollars and 01/100)",
            "\$ 2,500,000.00 (two million four hundred thousand dollars and 00/100)",
            "\$ 0.00 (zero dollars and 01/100)",
        ],
    )
    fun `disagreeing numeric and word amounts produce one finding`(amountText: String) {
        val findings = findings(amountText)

        assertEquals(1, findings.size)
        assertEquals(RuleCode.AMOUNT_WORDS_MISMATCH, findings.single().code)
        assertTrue(findings.single().message.contains("does not match"))
        assertTrue(findings.single().suggestions.isNotEmpty())
    }

    @Test
    fun `finding span covers the numeric amount and the parenthetical words`() {
        val amountText = "\$ 1,250.00 (one thousand two hundred forty dollars and 00/100)."
        val text = "BODY\n$amountText"
        val finding = rule.evaluate(Fixtures.parse(text), Fixtures.emptyCatalog).single()

        assertEquals(text.indexOf("\$"), finding.start)
        assertEquals(text.indexOf(')') + 1, finding.end)
        assertEquals(amountText.removeSuffix("."), text.substring(finding.start, finding.end))
    }

    @Test
    fun `amount without words and numeric-only text are ignored`() {
        assertTrue(findings("The rent is \$ 1,250.00 due on 2026-01-20.").isEmpty())
        assertTrue(findings("No dollar amount and no words appear here.").isEmpty())
        assertTrue(findings("The reference is $1,250.00 but no spelled amount follows.").isEmpty())
    }

    @Test
    fun `multiple amounts are checked independently`() {
        val findings = findings(
            "The first amount is \$ 10.00 (ten dollars and 00/100); the second is " +
                "\$ 20.00 (twenty-one dollars and 00/100).",
        )

        assertEquals(1, findings.size)
        assertTrue(findings.single().message.contains("\$ 20.00"))
    }

    private fun findings(amountText: String): List<RuleFinding> =
        rule.evaluate(Fixtures.parse("BODY\n$amountText", metadata = null), Fixtures.emptyCatalog)
}
