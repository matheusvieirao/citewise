package io.github.matheusvieirao.citewise.catalog

enum class ClauseStatus {
    ACTIVE,
    REPEALED,
}

data class ClauseRef(
    val article: Int,
    val paragraph: Int? = null,
    val item: String? = null,
) {
    init {
        require(article > 0) { "article must be positive" }
        require(paragraph == null || paragraph > 0) { "paragraph must be positive" }
        require(item == null || item.matches(Regex("[IVXLCDM]+|[0-9]+"))) {
            "item must be a Roman numeral or a number"
        }
    }

    val componentsCount: Int
        get() = 1 + (if (paragraph != null) 1 else 0) + (if (item != null) 1 else 0)

    fun canonical(): String = buildString {
        append("NHR Art. ").append(article)
        if (paragraph != null) {
            append(", §").append(paragraph)
        }
        if (item != null) {
            append(", item ").append(item)
        }
    }
}

data class RulebookClause(
    val ref: ClauseRef,
    val status: ClauseStatus,
    val replacedBy: ClauseRef? = null,
)

/**
 * Read-only catalog port consumed by rules. DatabaseRuleCatalog builds a
 * fresh in-memory snapshot from PostgreSQL before rules run, so rules perform
 * no I/O themselves.
 */
interface RuleCatalog {
    fun allClauses(): List<RulebookClause>

    fun find(ref: ClauseRef): RulebookClause?
}

class InMemoryRuleCatalog(clauses: List<RulebookClause>) : RuleCatalog {
    private val orderedClauses: List<RulebookClause> = clauses.toList()
    private val byReference: Map<ClauseRef, RulebookClause>

    init {
        val duplicates = orderedClauses.groupBy { it.ref }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Duplicate NHR clause references: $duplicates" }
        byReference = orderedClauses.associateBy { it.ref }
        for (clause in orderedClauses.filter { it.status == ClauseStatus.REPEALED }) {
            require(clause.replacedBy != null) {
                "${clause.ref.canonical()} is REPEALED and must name a replacement"
            }
            require(byReference.containsKey(clause.replacedBy)) {
                "${clause.ref.canonical()} points to a missing replacement ${clause.replacedBy.canonical()}"
            }
        }
    }

    override fun allClauses(): List<RulebookClause> = orderedClauses

    override fun find(ref: ClauseRef): RulebookClause? = byReference[ref]
}

data class RulebookFile(
    val clauses: List<RulebookClause>,
)
