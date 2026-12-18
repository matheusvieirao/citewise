package io.github.matheusvieirao.citewise.rules.impl

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.rules.RuleCode
import io.github.matheusvieirao.citewise.rules.RuleFinding
import io.github.matheusvieirao.citewise.rules.ReviewRule
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument
import java.util.Locale

class InvalidTaxIdRule : ReviewRule {
    override val code: RuleCode = RuleCode.INVALID_TAX_ID

    override fun evaluate(document: ParsedDocument, catalog: RuleCatalog): List<RuleFinding> =
        TaxIdentifiers.findCandidates(document.text)
            .filterNot { TaxIdentifiers.isValid(it.raw) }
            .map { candidate ->
                val label = candidate.kind.name
                val normalized = candidate.raw.filter { it.isLetterOrDigit() }.uppercase(Locale.ROOT)
                val reason = if (normalized.toSet().size == 1) {
                    "The $label repeats the same character and is not a valid identifier."
                } else {
                    "The $label has invalid check digits."
                }
                RuleFinding(
                    code = code,
                    start = candidate.start,
                    end = candidate.end,
                    message = reason,
                    suggestions = listOf("Verify the $label and repeat the analysis."),
                )
            }
}
