package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.rules.impl.InvalidDateRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class InvalidDateRuleTest {

    private val rule = InvalidDateRule()

    @ParameterizedTest
    @ValueSource(
        strings = [
            "HEADER\nReporting Period: 2024-02-01 to 2024-02-29\nDocument Date: 2024-02-29\nBODY\nLeap day: 29 February 2024.",
            "HEADER\nReporting Period: 2026-01-01 to 2026-01-31\nBODY\nStart: 2026-01-01. End: 2026-01-31.",
            "HEADER\nReporting Period: 2026-01-01 to 2026-01-31\nBODY\nAbbreviated: 29 Jan 2026 and 31 January 2026.",
            "HEADER\nReporting Period: 2024-02-01 to 2024-02-29\nBODY\nAnother leap-day form: 29th Feb 2024.",
        ],
    )
    fun `valid inclusive dates and leap days produce no finding`(text: String) {
        assertTrue(findings(text).isEmpty())
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "2023-02-29",
            "2026-02-30",
            "2026-04-31",
            "2026-13-01",
        ],
    )
    fun `impossible ISO calendar dates produce one finding`(invalidDate: String) {
        val text = "HEADER\nReporting Period: 2026-01-01 to 2026-12-31\nBODY\nDate: $invalidDate."
        val finding = findings(text).single()

        assertEquals(RuleCode.INVALID_DATE, finding.code)
        assertEquals(invalidDate, text.substring(finding.start, finding.end))
        assertTrue(finding.message.contains("not a valid calendar date"))
    }

    @Test
    fun `29 February in a non-leap year is invalid in both supported formats`() {
        val text = "HEADER\nReporting Period: 2023-02-01 to 2023-02-28\nBODY\n" +
            "ISO: 2023-02-29. Words: 29 February 2023."
        val findings = findings(text)

        assertEquals(2, findings.size)
        assertEquals(
            setOf("2023-02-29", "29 February 2023"),
            findings.map { text.substring(it.start, it.end) }.toSet(),
        )
    }

    @Test
    fun `date outside the header reporting period is reported`() {
        val text = "HEADER\nReporting Period: 2026-01-01 to 2026-01-31\nBODY\n" +
            "Inside 2026-01-31, outside 2026-02-01, and still outside 15 February 2026."
        val findings = findings(text)

        assertEquals(2, findings.size)
        assertEquals(
            setOf("2026-02-01", "15 February 2026"),
            findings.map { text.substring(it.start, it.end) }.toSet(),
        )
        assertTrue(findings.all { it.message.contains("outside the reporting period") })
        assertFalse(findings.any { text.substring(it.start, it.end) == "2026-01-31" })
    }

    @Test
    fun `inverted or malformed reporting period produces one finding without cascading`() {
        val inverted = findings("HEADER\nReporting Period: 2026-02-01 to 2026-01-01\nBODY\nDate: 2026-01-15.")
        assertEquals(1, inverted.size)
        assertTrue(inverted.single().message.contains("after its end"))

        val malformed = findings("HEADER\nReporting Period: January 2026\nBODY\nDate: 2026-01-15.")
        assertEquals(1, malformed.size)
        assertTrue(malformed.single().message.contains("YYYY-MM-DD"))
    }

    @Test
    fun `invalid date inside reporting period is reported once`() {
        val findings = findings("HEADER\nReporting Period: 2026-02-30 to 2026-03-01\nBODY\nNothing else.")

        assertEquals(1, findings.size)
        assertEquals("2026-02-30", "HEADER\nReporting Period: 2026-02-30 to 2026-03-01\nBODY\nNothing else."
            .substring(findings.single().start, findings.single().end))
    }

    @Test
    fun `without a valid reporting period only impossible calendar dates are reported`() {
        val findings = findings("BODY\nValid 2026-01-15 and invalid 2026-02-30; outside cannot be known: 2030-01-01.")

        assertEquals(1, findings.size)
        assertTrue(findings.single().message.contains("not a valid calendar date"))
    }

    private fun findings(text: String): List<RuleFinding> =
        rule.evaluate(Fixtures.parse(text), Fixtures.emptyCatalog)
}
