package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.rules.impl.InvalidTaxIdRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class InvalidTaxIdRuleTest {

    private val rule = InvalidTaxIdRule()

    @ParameterizedTest
    @ValueSource(
        strings = [
            "529.982.247-25",
            "390.533.447-05",
            "52998224725",
            "11.222.333/0001-81",
            "12.ABC.345/01DE-35",
            "AB.CDE.FGH/0001-95",
            "12.abc.345/01de-35",
        ],
    )
    fun `valid CPF and CNPJ formats produce no finding`(taxId: String) {
        assertTrue(findingsFor(taxId).isEmpty())
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "529.982.247-24",
            "123.456.789-00",
            "111.111.111-11",
            "00000000000",
            "11.222.333/0001-80",
            "12.ABC.345/01DE-36",
            "11.111.111/1111-11",
        ],
    )
    fun `invalid check digits and repeated digits produce one finding`(taxId: String) {
        val findings = findingsFor(taxId)

        assertEquals(1, findings.size)
        assertEquals(RuleCode.INVALID_TAX_ID, findings.single().code)
        assertTrue(findings.single().suggestions.isNotEmpty())
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "123.456.789-0",
            "123.456.789-090",
            "12.ABC.345/01DE-3",
            "prefix 529.982.247-25 suffix",
            "ref 12.ABC.345/01DE-35.",
        ],
    )
    fun `text boundaries around identifiers are respected`(text: String) {
        val findings = findingsFor(text)
        assertEquals(0, findings.size)
    }

    private fun findingsFor(text: String): List<RuleFinding> =
        rule.evaluate(Fixtures.parse("BODY\nTax ID: $text"), Fixtures.emptyCatalog)
}
