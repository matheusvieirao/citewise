package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument

class AnalysisEngine(
    private val registry: RuleRegistry,
) {

    fun analyze(
        document: ParsedDocument,
        profile: AnalysisProfile,
        catalog: RuleCatalog,
    ): List<Finding> {
        require(profile.documentType == document.documentType) {
            "Profile ${profile.name} targets ${profile.documentType}, not ${document.documentType}"
        }
        val enabled = LinkedHashMap<RuleCode, EnabledRule>()
        for (selection in profile.enabledRules) {
            require(enabled.put(selection.code, selection) == null) {
                "Profile ${profile.name} lists ${selection.code} more than once"
            }
        }

        val findings = mutableListOf<Finding>()
        for (rule in registry.all()) {
            val selection = enabled[rule.code] ?: continue
            for (draft in rule.evaluate(document, catalog)) {
                require(draft.code == rule.code) {
                    "Rule ${rule.code} returned a finding with code ${draft.code}"
                }
                require(draft.start >= 0 && draft.end >= draft.start && draft.end <= document.text.length) {
                    "Finding span ${draft.start}..${draft.end} is outside a document of length ${document.text.length}"
                }
                findings += Finding(
                    code = draft.code,
                    severity = selection.severityOverride ?: draft.code.defaultSeverity,
                    start = draft.start,
                    end = draft.end,
                    excerpt = ExcerptMasker.excerpt(document, draft.start, draft.end),
                    message = draft.message,
                    suggestions = draft.suggestions,
                )
            }
        }
        return findings.sortedWith(
            compareBy<Finding>(
                { it.start },
                { it.end },
                { it.code.ordinal },
                { it.message },
                { it.suggestions.joinToString(separator = "|") },
            ),
        )
    }
}
