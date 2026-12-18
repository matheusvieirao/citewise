package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.FindingSeverity
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument

/**
 * A deterministic rule. Implementations must not perform I/O: all data comes
 * from the parsed document and the read-only catalog port.
 */
interface ReviewRule {
    val code: RuleCode

    fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding>
}

/**
 * What a rule reports before the engine applies the profile's severity and
 * derives the masked excerpt from the source span.
 */
data class RuleFinding(
    val code: RuleCode,
    val start: Int,
    val end: Int,
    val message: String,
    val suggestions: List<String> = emptyList(),
)

data class Finding(
    val code: RuleCode,
    val severity: FindingSeverity,
    val start: Int,
    val end: Int,
    val excerpt: String,
    val message: String,
    val suggestions: List<String>,
)

data class EnabledRule(
    val code: RuleCode,
    val severityOverride: FindingSeverity? = null,
)

/**
 * A profile selects which rules run for a (document type, channel) pair and
 * may override each selected rule's default severity. Stage 2 loads the seed
 * profiles from a classpath resource; Stage 3 moves them to PostgreSQL.
 */
data class AnalysisProfile(
    val id: Long? = null,
    val name: String,
    val documentType: DocumentType,
    val channel: AnalysisChannel,
    val enabledRules: List<EnabledRule>,
)
