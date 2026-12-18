package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Service
class SourceRetentionService(
    private val jdbcTemplate: JdbcTemplate,
    private val documentReviews: DocumentReviewRepository,
) {

    /**
     * Clears only expired encrypted sources, in bounded batches, using row locks
     * so a worker and a purge tick cannot overwrite each other's decision.
     */
    @Transactional
    fun purgeExpired(now: Instant): Int {
        val ids = jdbcTemplate.queryForList(
            """
            SELECT id FROM document_reviews
            WHERE source_ciphertext IS NOT NULL
              AND source_expires_at IS NOT NULL
              AND source_expires_at <= ?
            ORDER BY source_expires_at ASC, id ASC
            LIMIT ?
            FOR UPDATE SKIP LOCKED
            """.trimIndent(),
            UUID::class.java,
            OffsetDateTime.ofInstant(now, ZoneOffset.UTC),
            PURGE_BATCH_SIZE,
        ).filterNotNull()
        if (ids.isEmpty()) return 0
        val rows = documentReviews.findAllById(ids)
        rows.forEach { review ->
            review.sourceCiphertext = null
            review.sourceExpiresAt = null
        }
        return rows.size
    }

    private companion object {
        const val PURGE_BATCH_SIZE = 100
    }
}
