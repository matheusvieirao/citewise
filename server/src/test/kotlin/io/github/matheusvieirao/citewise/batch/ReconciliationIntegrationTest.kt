package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class ReconciliationIntegrationTest {

    @Autowired
    private lateinit var reconciliation: ReconciliationService

    @Autowired
    private lateinit var submissionService: BatchSubmissionService

    @Autowired
    private lateinit var reviews: DocumentReviewRepository

    @Autowired
    private lateinit var jobs: DocumentJobRepository

    @Autowired
    private lateinit var runs: ReconciliationRunRepository

    @Autowired
    private lateinit var actions: ReconciliationActionRepository

    @Autowired
    private lateinit var properties: io.github.matheusvieirao.citewise.config.BatchProperties

    @Autowired
    private lateinit var clock: Clock

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    @AfterEach
    fun clean() = BatchTestData.clean(jdbcTemplate)

    @Test
    fun `reconciliation re-enqueues only old accepted BATCH documents without a job and records the run`() {
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS)
        val oldCutoff = now.minus(properties.reconciliationWindow).minusSeconds(5)
        val missingJobDocument = accept("old-no-job")
        removeJob(missingJobDocument, oldCutoff)
        val pendingJobDocument = accept("old-pending")
        setOld(pendingJobDocument, oldCutoff)
        val pendingJobBefore = jobs.findByDocumentId(pendingJobDocument)!!
        val recentDocument = accept("recent-no-job")
        removeJob(recentDocument, submittedAt = now)

        val first = reconciliation.reconcile(now)

        assertEquals(now.minus(properties.reconciliationWindow), first.cutoff)
        assertEquals(2, first.scannedCount)
        assertEquals(1, first.reEnqueuedCount)
        assertEquals(1, first.skippedCount)
        assertNotNull(first.id)
        assertNotNull(first.completedAt)
        val job = jobs.findByDocumentId(missingJobDocument)!!
        assertEquals(JobStatus.PENDING, job.status)
        assertEquals(0, job.attempts)
        assertEquals(properties.maxAttempts, job.maxAttempts)
        assertEquals(now, job.availableAt)
        val pendingJobAfter = jobs.findByDocumentId(pendingJobDocument)!!
        assertEquals(pendingJobBefore.id, pendingJobAfter.id)
        assertEquals(pendingJobBefore.attempts, pendingJobAfter.attempts)
        assertEquals(pendingJobBefore.availableAt, pendingJobAfter.availableAt)
        assertTrue(jobs.findByDocumentId(recentDocument) == null)
        assertEquals(0, jobs.findAll().count { it.documentId == recentDocument })

        val firstActions = actions.findAll().filter { it.runId == first.id }
        assertEquals(listOf(missingJobDocument), firstActions.map { it.documentId })
        assertEquals("REENQUEUED", firstActions.single().outcome)

        val second = reconciliation.reconcile(now.plusSeconds(1))
        assertEquals(2, second.scannedCount)
        assertEquals(0, second.reEnqueuedCount)
        assertEquals(2, second.skippedCount)
        assertEquals(2L, runs.count())
        assertEquals(1L, actions.count())
        assertEquals(2L, jobs.count())
        assertEquals(1, jobs.findAll().count { it.documentId == missingJobDocument })
    }

    @Test
    fun `a document inside the window is left alone until it becomes old`() {
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS)
        val id = accept("inside-window")
        removeJob(id, submittedAt = now)

        val early = reconciliation.reconcile(now)
        assertEquals(0, early.scannedCount)
        assertEquals(0, early.reEnqueuedCount)
        assertEquals(0L, jobs.count())
        assertEquals(0L, actions.count())

        val later = reconciliation.reconcile(now.plus(properties.reconciliationWindow).plusSeconds(1))
        assertEquals(1, later.scannedCount)
        assertEquals(1, later.reEnqueuedCount)
    }

    @Test
    fun `a pending retry is never reset by reconciliation`() {
        val now = clock.instant().truncatedTo(ChronoUnit.MICROS)
        val id = accept("retry-backoff")
        val review = reviews.findById(id).orElseThrow()
        review.submittedAt = now.minus(properties.reconciliationWindow).minusSeconds(5)
        reviews.saveAndFlush(review)
        val before = jobs.findByDocumentId(id)!!

        val run = reconciliation.reconcile(now)

        assertEquals(1, run.scannedCount)
        assertEquals(0, run.reEnqueuedCount)
        assertEquals(1, run.skippedCount)
        val after = jobs.findByDocumentId(id)!!
        assertEquals(before.id, after.id)
        assertEquals(0, after.attempts)
        assertEquals(before.availableAt, after.availableAt)
        assertEquals(0L, actions.count())
    }

    private fun accept(key: String): UUID =
        submissionService.submit("citewise-batch", key, Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)).response.id

    private fun setOld(id: UUID, submittedAt: Instant) {
        val review = reviews.findById(id).orElseThrow()
        review.submittedAt = submittedAt
        reviews.saveAndFlush(review)
    }

    private fun removeJob(id: UUID, submittedAt: Instant) {
        setOld(id, submittedAt)
        val job = jobs.findByDocumentId(id)!!
        jobs.delete(job)
    }
}
