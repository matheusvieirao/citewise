package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.config.BatchProperties
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DeadLetterStatus
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.review.DocumentFindingRepository
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Duration
import java.util.UUID

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class DocumentJobWorkerIntegrationTest {

    @Autowired
    private lateinit var worker: DocumentJobWorker

    @Autowired
    private lateinit var submissionService: BatchSubmissionService

    @Autowired
    private lateinit var reviews: DocumentReviewRepository

    @Autowired
    private lateinit var findings: DocumentFindingRepository

    @Autowired
    private lateinit var jobs: DocumentJobRepository

    @Autowired
    private lateinit var deadLetters: DeadLetterRepository

    @Autowired
    private lateinit var cipher: SourceTextCipher

    @Autowired
    private lateinit var properties: BatchProperties

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    @AfterEach
    fun clean() = BatchTestData.clean(jdbcTemplate)

    @Test
    fun `worker completes a BATCH review, persists findings, and wipes the encrypted source`() {
        val base = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)
        val request = base.copy(
            text = base.text.replace("NHR Art. 30, §1.", "NHR Art. 30, §1. See §3, item II."),
        )
        val id = accept("success-key", request)
        val before = jobs.findByDocumentId(id)!!
        assertEquals(JobStatus.PENDING, before.status)

        val outcome = worker.processNextDue(before.availableAt)!!

        assertEquals(JobOutcome.SUCCEEDED, outcome.outcome)
        assertEquals(id, outcome.documentId)
        assertEquals(1, outcome.attempts)
        val review = reviews.findById(id).orElseThrow()
        assertEquals(ReviewStatus.COMPLETED, review.status)
        assertEquals(AnalysisChannel.BATCH, review.channel)
        assertNotNull(review.completedAt)
        assertNull(review.sourceCiphertext)
        assertNull(review.sourceExpiresAt)
        val rows = findings.findAllByDocumentIdOrderByPositionAsc(id)
        assertEquals(1, rows.size)
        assertEquals("CITATION_INCOMPLETE", rows.single().ruleCode)
        assertEquals("§3, item II", rows.single().excerpt)
        val job = jobs.findByDocumentId(id)!!
        assertEquals(JobStatus.SUCCEEDED, job.status)
        assertEquals(1, job.attempts)
        assertNotNull(job.finishedAt)
        assertNull(job.lastErrorClass)
        assertNull(job.lastErrorMessage)
        assertTrue(deadLetters.count() == 0L)
        assertNull(worker.processNextDue(before.availableAt.plusSeconds(1)))

        val response = submissionService.findForClient("citewise-batch", id)
        assertEquals(ReviewStatus.COMPLETED, response.status)
        assertEquals(listOf("CITATION_INCOMPLETE"), response.findings.map { it.code })

        val replay = submissionService.submit("citewise-batch", "success-key", request)
        assertTrue(replay.replayed)
        assertEquals(id, replay.response.id)
        assertEquals(ReviewStatus.COMPLETED, replay.response.status)
        assertEquals(listOf("CITATION_INCOMPLETE"), replay.response.findings.map { it.code })
        assertEquals(1L, reviews.count())
        assertEquals(1L, jobs.count())
    }

    @Test
    fun `a failure schedules exponential retries and the job is not reclaimed before it is due`() {
        val id = accept("retry-key")
        corruptSource(id)
        val submittedAt = jobs.findByDocumentId(id)!!.availableAt

        val first = worker.processNextDue(submittedAt)!!
        assertEquals(JobOutcome.RETRY_SCHEDULED, first.outcome)
        assertEquals(1, first.attempts)
        val firstBackoff = properties.initialBackoff
        assertEquals(submittedAt.plus(firstBackoff), first.nextAvailableAt)
        val afterFirst = jobs.findByDocumentId(id)!!
        assertEquals(JobStatus.PENDING, afterFirst.status)
        assertEquals(1, afterFirst.attempts)
        assertEquals(firstBackoff, Duration.between(submittedAt, afterFirst.availableAt))
        assertNull(worker.processNextDue(first.nextAvailableAt!!.minusMillis(1)))

        val second = worker.processNextDue(first.nextAvailableAt!!)!!
        assertEquals(JobOutcome.RETRY_SCHEDULED, second.outcome)
        assertEquals(2, second.attempts)
        assertEquals(firstBackoff.multipliedBy(2), Duration.between(first.nextAvailableAt, second.nextAvailableAt))
        assertEquals(ReviewStatus.RECEIVED, reviews.findById(id).orElseThrow().status)
        assertEquals(0L, deadLetters.count())
    }

    @Test
    fun `a later successful retry completes and wipes the source`() {
        val request = Fixtures.cleanRequest(DocumentType.EXPENSE_REPORT)
        val id = accept("eventual-success-key", request)
        corruptSource(id)
        val first = worker.processNextDue(jobs.findByDocumentId(id)!!.availableAt)!!
        assertEquals(JobOutcome.RETRY_SCHEDULED, first.outcome)

        val review = reviews.findById(id).orElseThrow()
        review.sourceCiphertext = cipher.encrypt(request.text, id)
        reviews.saveAndFlush(review)

        val second = worker.processNextDue(first.nextAvailableAt!!)!!
        assertEquals(JobOutcome.SUCCEEDED, second.outcome)
        assertEquals(2, second.attempts)
        val completed = reviews.findById(id).orElseThrow()
        assertEquals(ReviewStatus.COMPLETED, completed.status)
        assertNull(completed.sourceCiphertext)
        assertEquals(JobStatus.SUCCEEDED, jobs.findByDocumentId(id)!!.status)
        assertEquals(0L, deadLetters.count())
    }

    @Test
    fun `after max attempts the job becomes a dead letter without source text`() {
        val base = Fixtures.cleanRequest(DocumentType.LEASE_AMENDMENT)
        val personName = "Zephyrine Marigold"
        val taxId = "529.982.247-24"
        val request = base.copy(
            text = base.text
                .replace("Tenant: Jordan Example", "Tenant: $personName")
                .replace(
                    "This fictional amendment is governed by NHR Art. 12, §3, item II.",
                    "Filing cites CPF $taxId and NHR Art. 12, §3, item II.",
                ),
        )
        val id = accept("dead-letter-key", request)
        corruptSource(id)
        var now = jobs.findByDocumentId(id)!!.availableAt
        var result: JobProcessingResult
        do {
            result = worker.processNextDue(now)!!
            if (result.outcome == JobOutcome.RETRY_SCHEDULED) {
                now = result.nextAvailableAt!!
            }
        } while (result.outcome != JobOutcome.DEAD_LETTERED)

        assertEquals(properties.maxAttempts, result.attempts)
        val job = jobs.findByDocumentId(id)!!
        assertEquals(JobStatus.DEAD_LETTERED, job.status)
        assertEquals(properties.maxAttempts, job.attempts)
        assertEquals(SourceProtectionException::class.java.name, job.lastErrorClass)
        assertEquals("Encrypted source is malformed.", job.lastErrorMessage)
        assertEquals(ReviewStatus.FAILED, reviews.findById(id).orElseThrow().status)

        val letter = deadLetters.findAll().single()
        assertEquals(DeadLetterStatus.OPEN, letter.status)
        assertEquals(id, letter.documentId)
        assertEquals(properties.maxAttempts, letter.attempts)
        assertEquals(SourceProtectionException::class.java.name, letter.errorClass)
        assertEquals("Encrypted source is malformed.", letter.errorMessage)
        assertNull(letter.resolvedAt)
        assertNull(letter.discardReason)
        assertNull(worker.processNextDue(now.plusSeconds(3600)))

        val leaked = jdbcTemplate.queryForObject(
            """
            SELECT count(*) FROM dead_letters
            WHERE row_to_json(dead_letters)::text LIKE ?
               OR row_to_json(dead_letters)::text LIKE ?
               OR row_to_json(dead_letters)::text LIKE ?
            """.trimIndent(),
            Long::class.java,
            "%$personName%",
            "%$taxId%",
            "%Filing cites%",
        ) ?: -1L
        assertEquals(0L, leaked)
        // The encrypted source is retained only for a possible ADMIN reprocess until its TTL.
        assertNotNull(reviews.findById(id).orElseThrow().sourceCiphertext)
    }

    private fun accept(key: String, request: DocumentSubmissionRequest = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)): UUID =
        submissionService.submit("citewise-batch", key, request).response.id

    private fun corruptSource(id: UUID) {
        val review = reviews.findById(id).orElseThrow()
        review.sourceCiphertext = "v1.broken.broken"
        reviews.saveAndFlush(review)
    }
}
