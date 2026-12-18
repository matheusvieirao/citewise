package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.catalog.ClauseRef
import io.github.matheusvieirao.citewise.catalog.ClauseStatus
import io.github.matheusvieirao.citewise.catalog.InMemoryRuleCatalog
import io.github.matheusvieirao.citewise.catalog.RulebookClause
import io.github.matheusvieirao.citewise.rules.impl.CitationAnalyzer
import io.github.matheusvieirao.citewise.rules.impl.CitationExtractor
import io.github.matheusvieirao.citewise.rules.impl.CitationIncompleteRule
import io.github.matheusvieirao.citewise.rules.impl.CitationNotFoundRule
import io.github.matheusvieirao.citewise.rules.impl.CitationOutcome
import io.github.matheusvieirao.citewise.rules.impl.CitationRepealedRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CitationRulesTest {

    private val catalog = InMemoryRuleCatalog(
        listOf(
            clause(8, 3, null),
            clause(12),
            clause(12, 3, "I"),
            clause(12, 3, "II"),
            clause(14, 1, "I"),
            clause(20, 3, "II"),
            clause(25, 3, "II"),
            clause(22, 3, "II", status = ClauseStatus.REPEALED, replacedBy = ClauseRef(12, 3, "II")),
            clause(13, 2, "IV", status = ClauseStatus.REPEALED, replacedBy = ClauseRef(14, 1, "I")),
        ),
    )
    private val notFound = CitationNotFoundRule()
    private val repealed = CitationRepealedRule()
    private val incomplete = CitationIncompleteRule()

    @Test
    fun `active exact citations produce no finding`() {
        val text = "BODY\nSee NHR Art. 12, §3, item II and NHR Art. 12."
        val document = Fixtures.parse(text)

        assertTrue(notFound.evaluate(document, catalog).isEmpty())
        assertTrue(repealed.evaluate(document, catalog).isEmpty())
        assertTrue(incomplete.evaluate(document, catalog).isEmpty())
    }

    @Test
    fun `unknown exact citation is reported as not found`() {
        val text = "BODY\nSee NHR Art. 99, §2, item IV."
        val finding = notFound.evaluate(Fixtures.parse(text), catalog).single()

        assertEquals(RuleCode.CITATION_NOT_FOUND, finding.code)
        assertEquals("NHR Art. 99, §2, item IV", text.substring(finding.start, finding.end))
        assertTrue(finding.message.contains("does not exist"))
        assertTrue(finding.suggestions.isEmpty())
        assertTrue(repealed.evaluate(Fixtures.parse(text), catalog).isEmpty())
        assertTrue(incomplete.evaluate(Fixtures.parse(text), catalog).isEmpty())
    }

    @Test
    fun `repealed citation suggests the exact replacement`() {
        val text = "BODY\nSee NHR Art. 22, §3, item II."
        val finding = repealed.evaluate(Fixtures.parse(text), catalog).single()

        assertEquals(RuleCode.CITATION_REPEALED, finding.code)
        assertEquals("NHR Art. 22, §3, item II", text.substring(finding.start, finding.end))
        assertEquals(listOf("NHR Art. 12, §3, item II"), finding.suggestions)
        assertTrue(finding.message.contains("is repealed"))
        assertTrue(notFound.evaluate(Fixtures.parse(text), catalog).isEmpty())
        assertTrue(incomplete.evaluate(Fixtures.parse(text), catalog).isEmpty())
    }

    @Test
    fun `incomplete citation without article ranks active matches first and caps suggestions at three`() {
        val text = "BODY\nSee §3, item II."
        val finding = incomplete.evaluate(Fixtures.parse(text), catalog).single()

        assertEquals(RuleCode.CITATION_INCOMPLETE, finding.code)
        assertEquals("§3, item II", text.substring(finding.start, finding.end))
        assertEquals(
            listOf(
                "NHR Art. 12, §3, item II",
                "NHR Art. 20, §3, item II",
                "NHR Art. 25, §3, item II",
            ),
            finding.suggestions,
        )
        assertTrue(finding.message.contains("missing its article"))
        assertTrue(notFound.evaluate(Fixtures.parse(text), catalog).isEmpty())
        assertTrue(repealed.evaluate(Fixtures.parse(text), catalog).isEmpty())
    }

    @Test
    fun `incomplete paragraph-only citation prefers the shallower active match`() {
        val text = "BODY\nSee §3."
        val finding = incomplete.evaluate(Fixtures.parse(text), catalog).single()

        assertEquals(
            listOf(
                "NHR Art. 8, §3",
                "NHR Art. 12, §3, item I",
                "NHR Art. 12, §3, item II",
            ),
            finding.suggestions,
        )
    }

    @Test
    fun `article prefix with missing item suggests the child clauses`() {
        val text = "BODY\nSee NHR Art. 12, §3."
        val finding = incomplete.evaluate(Fixtures.parse(text), catalog).single()

        assertEquals(
            listOf("NHR Art. 12, §3, item I", "NHR Art. 12, §3, item II"),
            finding.suggestions,
        )
        assertTrue(notFound.evaluate(Fixtures.parse(text), catalog).isEmpty())
        assertTrue(repealed.evaluate(Fixtures.parse(text), catalog).isEmpty())
    }

    @Test
    fun `incomplete fragment with no candidates falls back to not found`() {
        val text = "BODY\nSee §9, item IX."

        assertTrue(incomplete.evaluate(Fixtures.parse(text), catalog).isEmpty())
        assertEquals(
            "BODY\nSee §9, item IX.".length - 1,
            notFound.evaluate(Fixtures.parse(text), catalog).single().end,
        )
    }

    @Test
    fun `articleless fragments inside a full citation are not extracted twice`() {
        val text = "NHR Art. 12, §3, item II. See §3, item II."
        val citations = CitationExtractor.extract(text)

        assertEquals(2, citations.size)
        assertEquals(12, citations[0].article)
        assertEquals(3, citations[0].paragraph)
        assertEquals("II", citations[0].item)
        assertEquals(null, citations[1].article)
        assertEquals(3, citations[1].paragraph)
        assertEquals("II", citations[1].item)
    }

    @Test
    fun `scoring is deterministic and favors active and shallower matches`() {
        val citation = CitationExtractor.extract("See §3.").single()
        val shallowActive = RulebookClause(ClauseRef(8, 3), ClauseStatus.ACTIVE)
        val deepActive = RulebookClause(ClauseRef(12, 3, "I"), ClauseStatus.ACTIVE)
        val deepRepealed = RulebookClause(ClauseRef(22, 3, "II"), ClauseStatus.REPEALED)

        val shallowScore = CitationAnalyzer.score(shallowActive, citation)
        val deepScore = CitationAnalyzer.score(deepActive, citation)
        val repealedScore = CitationAnalyzer.score(deepRepealed, citation)

        assertEquals(60, shallowScore)
        assertEquals(55, deepScore)
        assertEquals(15, repealedScore)
        assertTrue(shallowScore > deepScore)
        assertTrue(deepScore > repealedScore)

        val assessments = CitationAnalyzer.assess(Fixtures.parse("BODY\nSee §3."), catalog)
        assertEquals(CitationOutcome.INCOMPLETE, assessments.single().outcome)
        assertFalse(assessments.single().suggestions.isEmpty())
    }

    private fun clause(
        article: Int,
        paragraph: Int? = null,
        item: String? = null,
        status: ClauseStatus = ClauseStatus.ACTIVE,
        replacedBy: ClauseRef? = null,
    ): RulebookClause = RulebookClause(ClauseRef(article, paragraph, item), status, replacedBy)
}
