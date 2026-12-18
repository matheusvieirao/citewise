package io.github.matheusvieirao.citewise.review

import jakarta.persistence.EntityManager
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * First step of the N+1-safe listing: fetch only the page's IDs in the final
 * order, then batch-fetch the rows. No collection is joined for pagination.
 */
@Component
class DocumentPageQuery(
    private val entityManager: EntityManager,
) {
    fun findPageIds(limit: Int, offset: Long): List<UUID> {
        if (offset > Int.MAX_VALUE) return emptyList()
        return entityManager.createQuery(
            "select review.id from DocumentReviewEntity review " +
                "order by review.submittedAt desc, review.id desc",
            UUID::class.java,
        )
            .setFirstResult(offset.toInt())
            .setMaxResults(limit)
            .resultList
    }
}
