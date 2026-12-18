package io.github.matheusvieirao.citewise.rules.impl

import io.github.matheusvieirao.citewise.catalog.ClauseRef
import io.github.matheusvieirao.citewise.catalog.ClauseStatus
import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.catalog.RulebookClause
import io.github.matheusvieirao.citewise.rules.RuleCode
import io.github.matheusvieirao.citewise.rules.RuleFinding
import io.github.matheusvieirao.citewise.rules.ReviewRule
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument
import java.util.Locale

data class Citation(
    val article: Int?,
    val paragraph: Int?,
    val item: String?,
    val start: Int,
    val end: Int,
) {
    val suppliedComponents: Int
        get() = (if (article != null) 1 else 0) +
            (if (paragraph != null) 1 else 0) +
            (if (item != null) 1 else 0)

    fun label(): String = buildString {
        if (article != null) {
            append("NHR Art. ").append(article)
            if (paragraph != null) append(", §").append(paragraph)
            if (item != null) append(", item ").append(item)
        } else {
            if (paragraph != null) append("§").append(paragraph)
            if (item != null) {
                if (paragraph != null) append(", ")
                append("item ").append(item)
            }
            if (paragraph == null && item == null) append("empty citation")
        }
    }
}

object CitationExtractor {
    private val ARTICLE_CITATION = Regex(
        """\bNHR\s+Art\.?\s*(\d{1,3})(?:\s*,?\s*§\s*(\d{1,3}))?(?:\s*,?\s*item\s+([IVXLCDM]+|\d+))?""",
        RegexOption.IGNORE_CASE,
    )
    private val ARTICLELESS_CITATION = Regex(
        """(?<![\p{L}\p{N}])§\s*(\d{1,3})(?:\s*,?\s*item\s+([IVXLCDM]+|\d+))?""",
        RegexOption.IGNORE_CASE,
    )

    fun extract(text: String): List<Citation> {
        val found = mutableListOf<Citation>()
        val articleRanges = mutableListOf<IntRange>()
        for (match in ARTICLE_CITATION.findAll(text)) {
            articleRanges += match.range
            found += Citation(
                article = match.groupValues[1].toInt(),
                paragraph = match.groupValues[2].takeIf { it.isNotEmpty() }?.toInt(),
                item = match.groupValues[3].takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT),
                start = match.range.first,
                end = match.range.last + 1,
            )
        }
        for (match in ARTICLELESS_CITATION.findAll(text)) {
            if (articleRanges.any { match.range.first in it }) continue
            found += Citation(
                article = null,
                paragraph = match.groupValues[1].toInt(),
                item = match.groupValues[2].takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT),
                start = match.range.first,
                end = match.range.last + 1,
            )
        }
        return found.sortedWith(compareBy<Citation>({ it.start }, { it.end }))
    }
}

enum class CitationOutcome {
    ACTIVE,
    NOT_FOUND,
    REPEALED,
    INCOMPLETE,
}

data class CitationAssessment(
    val citation: Citation,
    val outcome: CitationOutcome,
    val replacement: ClauseRef? = null,
    val suggestions: List<String> = emptyList(),
)

object CitationAnalyzer {
    /**
     * Deterministic suggestion score for CITATION_INCOMPLETE. Every candidate
     * must match all supplied components. The score is:
     *
     *   (ACTIVE ? 50 : 10) + 5 * suppliedComponents + max(0, 10 - 5 * extraComponents)
     *
     * Active clauses rank above repealed ones, shallower matches rank above
     * deeper ones, and ties are broken by article, paragraph, then item.
     */
    fun score(clause: RulebookClause, citation: Citation): Int {
        val extraComponents = clause.ref.componentsCount - citation.suppliedComponents
        return (if (clause.status == ClauseStatus.ACTIVE) 50 else 10) +
            5 * citation.suppliedComponents +
            maxOf(0, 10 - 5 * extraComponents)
    }

    fun assess(document: ParsedDocument, catalog: RuleCatalog): List<CitationAssessment> =
        CitationExtractor.extract(document.text).map { assessCitation(it, catalog) }

    private fun assessCitation(citation: Citation, catalog: RuleCatalog): CitationAssessment {
        if (citation.article != null) {
            val exactRef = ClauseRef(citation.article, citation.paragraph, citation.item)
            val exact = catalog.find(exactRef)
            if (exact != null) {
                return if (exact.status == ClauseStatus.ACTIVE) {
                    CitationAssessment(citation, CitationOutcome.ACTIVE)
                } else {
                    CitationAssessment(
                        citation = citation,
                        outcome = CitationOutcome.REPEALED,
                        replacement = exact.replacedBy,
                        suggestions = listOfNotNull(exact.replacedBy?.canonical()),
                    )
                }
            }
        }

        val candidates = catalog.allClauses()
            .filter { candidate ->
                candidate.ref.componentsCount > citation.suppliedComponents &&
                    (citation.article == null || candidate.ref.article == citation.article) &&
                    (citation.paragraph == null || candidate.ref.paragraph == citation.paragraph) &&
                    (citation.item == null || candidate.ref.item == citation.item)
            }
            .sortedWith(
                compareByDescending<RulebookClause> { score(it, citation) }
                    .thenBy { it.ref.article }
                    .thenBy { it.ref.paragraph ?: Int.MAX_VALUE }
                    .thenBy { it.ref.item ?: "" },
            )
            .take(3)
        return if (candidates.isEmpty()) {
            CitationAssessment(citation, CitationOutcome.NOT_FOUND)
        } else {
            CitationAssessment(
                citation = citation,
                outcome = CitationOutcome.INCOMPLETE,
                suggestions = candidates.map { it.ref.canonical() },
            )
        }
    }
}

class CitationNotFoundRule : ReviewRule {
    override val code: RuleCode = RuleCode.CITATION_NOT_FOUND

    override fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding> =
        CitationAnalyzer.assess(document, catalog)
            .filter { it.outcome == CitationOutcome.NOT_FOUND }
            .map { assessment ->
                RuleFinding(
                    code = code,
                    start = assessment.citation.start,
                    end = assessment.citation.end,
                    message = "The cited clause ${assessment.citation.label()} does not exist in the NHR catalog.",
                )
            }
}

class CitationRepealedRule : ReviewRule {
    override val code: RuleCode = RuleCode.CITATION_REPEALED

    override fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding> =
        CitationAnalyzer.assess(document, catalog)
            .filter { it.outcome == CitationOutcome.REPEALED }
            .map { assessment ->
                val replacement = assessment.replacement?.canonical() ?: "no replacement"
                RuleFinding(
                    code = code,
                    start = assessment.citation.start,
                    end = assessment.citation.end,
                    message = "The cited clause ${assessment.citation.label()} is repealed. Use $replacement.",
                    suggestions = assessment.suggestions,
                )
            }
}

class CitationIncompleteRule : ReviewRule {
    override val code: RuleCode = RuleCode.CITATION_INCOMPLETE

    override fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding> =
        CitationAnalyzer.assess(document, catalog)
            .filter { it.outcome == CitationOutcome.INCOMPLETE }
            .map { assessment ->
                val explanation = if (assessment.citation.article == null) {
                    "The citation ${assessment.citation.label()} is missing its article."
                } else {
                    "The citation ${assessment.citation.label()} is missing part of its path."
                }
                RuleFinding(
                    code = code,
                    start = assessment.citation.start,
                    end = assessment.citation.end,
                    message = explanation,
                    suggestions = assessment.suggestions,
                )
            }
}
