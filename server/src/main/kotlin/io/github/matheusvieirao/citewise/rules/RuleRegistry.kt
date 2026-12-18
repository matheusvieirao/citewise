package io.github.matheusvieirao.citewise.rules

class RuleRegistry(rules: List<ReviewRule>) {
    private val rulesByCode: Map<RuleCode, ReviewRule>

    init {
        require(rules.map { it.code }.distinct().size == rules.size) {
            "Each rule code may be registered only once"
        }
        rulesByCode = rules.associateBy { it.code }
    }

    fun all(): List<ReviewRule> = rulesByCode.values.sortedBy { it.code.ordinal }

    fun ruleFor(code: RuleCode): ReviewRule? = rulesByCode[code]
}

object DefaultRules {
    val all: List<ReviewRule> = listOf(
        io.github.matheusvieirao.citewise.rules.impl.AmountWordsMismatchRule(),
        io.github.matheusvieirao.citewise.rules.impl.InvalidTaxIdRule(),
        io.github.matheusvieirao.citewise.rules.impl.MissingRequiredFieldRule(),
        io.github.matheusvieirao.citewise.rules.impl.InvalidDateRule(),
        io.github.matheusvieirao.citewise.rules.impl.CitationNotFoundRule(),
        io.github.matheusvieirao.citewise.rules.impl.CitationRepealedRule(),
        io.github.matheusvieirao.citewise.rules.impl.CitationIncompleteRule(),
        io.github.matheusvieirao.citewise.rules.impl.HeaderInconsistencyRule(),
    )
}
