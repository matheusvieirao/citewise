package io.github.matheusvieirao.citewise.catalog

import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * Builds a read-only catalog snapshot from PostgreSQL. The rules receive the
 * immutable snapshot, never a repository or an EntityManager.
 */
@Component
class DatabaseRuleCatalog(
    private val repository: NhrClauseRepository,
) {
    @Transactional(readOnly = true)
    fun snapshot(): RuleCatalog {
        val rows = repository.findAll()
        val refsById = rows.associate { row ->
            requireNotNull(row.id) { "Persisted NHR clause has no id" } to row.toRef()
        }
        return InMemoryRuleCatalog(
            rows.map { row ->
                RulebookClause(
                    ref = refsById.getValue(requireNotNull(row.id)),
                    status = row.status,
                    replacedBy = row.replacedById?.let { refsById.getValue(it) },
                )
            },
        )
    }
}
