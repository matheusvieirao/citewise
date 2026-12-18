package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.config.BatchProperties
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import org.slf4j.LoggerFactory
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

/**
 * Safety net for BATCH documents older than the configured window that have
 * no outbox/job row. Existing jobs (including retry backoffs) are left alone;
 * the document row lock and the unique job document_id make reruns idempotent.
 */
@Service
class ReconciliationService(
    private val jdbcTemplate: JdbcTemplate,
    private val documentJobs: DocumentJobRepository,
    private val reconciliationRuns: ReconciliationRunRepository,
    private val reconciliationActions: ReconciliationActionRepository,
    private val properties: BatchProperties,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(ReconciliationService::class.java)

    @Transactional
    fun reconcile(now: Instant): ReconciliationRunEntity {
        val cutoff = now.minus(properties.reconciliationWindow)
        val candidates = jdbcTemplate.queryForList(
            """
            SELECT review.id
            FROM document_reviews AS review
            LEFT JOIN document_jobs AS job ON job.document_id = review.id
            WHERE review.channel = 'BATCH'
              AND review.status IN ('RECEIVED', 'PROCESSING')
              AND review.submitted_at <= ?
            ORDER BY (job.id IS NULL) DESC, review.submitted_at ASC, review.id ASC
            LIMIT ?
            FOR UPDATE OF review SKIP LOCKED
            """.trimIndent(),
            UUID::class.java,
            OffsetDateTime.ofInstant(cutoff, ZoneOffset.UTC),
            properties.reconciliationBatchSize,
        ).filterNotNull()

        val reEnqueued = mutableListOf<UUID>()
        for (documentId in candidates) {
            if (documentJobs.findByDocumentId(documentId) != null) continue
            documentJobs.saveAndFlush(
                DocumentJobEntity(
                    documentId = documentId,
                    status = JobStatus.PENDING,
                    attempts = 0,
                    maxAttempts = properties.maxAttempts,
                    availableAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            reEnqueued.add(documentId)
        }

        val skipped = candidates.size - reEnqueued.size
        val run = reconciliationRuns.saveAndFlush(
            ReconciliationRunEntity(
                startedAt = now,
                completedAt = clock.instant(),
                cutoff = cutoff,
                scannedCount = candidates.size,
                reEnqueuedCount = reEnqueued.size,
                skippedCount = skipped,
            ),
        )
        val runId = requireNotNull(run.id)
        reconciliationActions.saveAll(
            reEnqueued.map { documentId ->
                ReconciliationActionEntity(
                    runId = runId,
                    documentId = documentId,
                    outcome = "REENQUEUED",
                    createdAt = now,
                )
            },
        )
        log.info(
            "reconciliation_completed runId={} scanned={} reEnqueued={} skipped={}",
            runId,
            candidates.size,
            reEnqueued.size,
            skipped,
        )
        return run
    }
}
