package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.contract.DeadLetterResponse
import io.github.matheusvieirao.citewise.contract.DeadLetterStatus
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.rules.Fixtures
import io.github.matheusvieirao.citewise.security.adminJwt
import io.github.matheusvieirao.citewise.security.analystJwt
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
class DeadLetterOperationsIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Autowired
    private lateinit var worker: DocumentJobWorker

    @Autowired
    private lateinit var submissionService: BatchSubmissionService

    @Autowired
    private lateinit var reviews: DocumentReviewRepository

    @Autowired
    private lateinit var jobs: DocumentJobRepository

    @Autowired
    private lateinit var deadLetters: DeadLetterRepository

    @Autowired
    private lateinit var cipher: SourceTextCipher

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    @AfterEach
    fun clean() = BatchTestData.clean(jdbcTemplate)

    @Test
    fun `ADMIN can list dead letters and ANALYST is forbidden`() {
        val (documentId, _) = createDeadLetter("list-key")

        mockMvc.perform(get("/api/v1/admin/dead-letters").with(adminJwt()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.items[0].documentId").value(documentId.toString()))
            .andExpect(jsonPath("$.items[0].status").value("OPEN"))
            .andExpect(jsonPath("$.items[0].errorClass").value(SourceProtectionException::class.java.name))
            .andExpect(jsonPath("$.items[0].errorMessage").value("Encrypted source is malformed."))
            .andExpect(jsonPath("$.items[0].attempts").value(5))

        mockMvc.perform(get("/api/v1/admin/dead-letters").with(analystJwt()))
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
    }

    @Test
    fun `reprocess one resets the job, then the worker completes it and wipes the source`() {
        val (documentId, letterId) = createDeadLetter("reprocess-one-key")
        repairSource(documentId)

        val body = mockMvc.perform(
            post("/api/v1/admin/dead-letters/{id}/reprocess", letterId).with(adminJwt()),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("REPROCESSED"))
            .andExpect(jsonPath("$.resolvedAt").isNotEmpty)
            .andReturn().response.contentAsString
        val letter = jsonMapper.readValue(body, DeadLetterResponse::class.java)
        assertEquals(letterId, letter.id)
        assertEquals(DeadLetterStatus.REPROCESSED, letter.status)

        val pendingJob = jobs.findByDocumentId(documentId)!!
        assertEquals(JobStatus.PENDING, pendingJob.status)
        assertEquals(0, pendingJob.attempts)
        assertNull(pendingJob.lastErrorClass)
        val pendingReview = reviews.findById(documentId).orElseThrow()
        assertEquals(ReviewStatus.RECEIVED, pendingReview.status)
        assertNull(pendingReview.completedAt)

        val outcome = worker.processNextDue(pendingJob.availableAt)!!
        assertEquals(JobOutcome.SUCCEEDED, outcome.outcome)
        assertEquals(ReviewStatus.COMPLETED, reviews.findById(documentId).orElseThrow().status)
        assertNull(reviews.findById(documentId).orElseThrow().sourceCiphertext)
        assertEquals(DeadLetterStatus.REPROCESSED, deadLetters.findById(letterId).orElseThrow().status)
    }

    @Test
    fun `reprocess many resets each selected dead letter in one transaction`() {
        val first = createDeadLetter("reprocess-many-one")
        val second = createDeadLetter("reprocess-many-two")
        repairSource(first.first)
        repairSource(second.first)

        mockMvc.perform(
            post("/api/v1/admin/dead-letters/reprocess")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(mapOf("ids" to listOf(first.second, second.second)))),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].status").value("REPROCESSED"))
            .andExpect(jsonPath("$[1].status").value("REPROCESSED"))

        for ((documentId, _) in listOf(first, second)) {
            val job = jobs.findByDocumentId(documentId)!!
            assertEquals(JobStatus.PENDING, job.status)
            assertEquals(0, job.attempts)
            assertEquals(null, job.lastErrorClass)
        }
        val outcome = worker.processNextDue(jobs.findByDocumentId(first.first)!!.availableAt)!!
        assertEquals(JobOutcome.SUCCEEDED, outcome.outcome)
    }

    @Test
    fun `discard requires a reason, wipes the source, and makes the decision terminal`() {
        val (documentId, letterId) = createDeadLetter("discard-key")

        mockMvc.perform(
            post("/api/v1/admin/dead-letters/{id}/discard", letterId)
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"reason":"   "}"""),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))

        mockMvc.perform(
            post("/api/v1/admin/dead-letters/{id}/discard", letterId)
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"reason":"Operator could not reproduce the fictional failure."}"""),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("DISCARDED"))
            .andExpect(jsonPath("$.discardReason").value("Operator could not reproduce the fictional failure."))
            .andExpect(jsonPath("$.resolvedAt").isNotEmpty)

        val letter = deadLetters.findById(letterId).orElseThrow()
        assertEquals(DeadLetterStatus.DISCARDED, letter.status)
        assertEquals(JobStatus.DISCARDED, jobs.findByDocumentId(documentId)!!.status)
        val review = reviews.findById(documentId).orElseThrow()
        assertNull(review.sourceCiphertext)
        assertNull(review.sourceExpiresAt)
        assertEquals(ReviewStatus.FAILED, review.status)

        mockMvc.perform(
            post("/api/v1/admin/dead-letters/{id}/reprocess", letterId).with(adminJwt()),
        ).andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"))
        mockMvc.perform(
            post("/api/v1/admin/dead-letters/{id}/discard", letterId)
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"reason":"Second decision."}"""),
        ).andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"))
    }

    @Test
    fun `reprocess is refused when the encrypted source has expired`() {
        val (documentId, letterId) = createDeadLetter("expired-source-key")
        repairSource(documentId)
        val review = reviews.findById(documentId).orElseThrow()
        review.sourceExpiresAt = review.sourceExpiresAt!!.minusSeconds(3_600)
        reviews.saveAndFlush(review)

        mockMvc.perform(
            post("/api/v1/admin/dead-letters/{id}/reprocess", letterId).with(adminJwt()),
        ).andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"))
        assertEquals(DeadLetterStatus.OPEN, deadLetters.findById(letterId).orElseThrow().status)
        assertEquals(JobStatus.DEAD_LETTERED, jobs.findByDocumentId(documentId)!!.status)
    }

    @Test
    fun `bulk reprocess validates its id list`() {
        mockMvc.perform(
            post("/api/v1/admin/dead-letters/reprocess")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"ids":[]}"""),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
    }

    private fun createDeadLetter(key: String): Pair<UUID, Long> {
        val id = submissionService.submit(
            "citewise-batch",
            key,
            Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE),
        ).response.id
        val review = reviews.findById(id).orElseThrow()
        review.sourceCiphertext = "v1.broken.broken"
        reviews.saveAndFlush(review)
        var now = jobs.findByDocumentId(id)!!.availableAt
        var outcome: JobProcessingResult
        do {
            outcome = worker.processNextDue(now)!!
            if (outcome.outcome == JobOutcome.RETRY_SCHEDULED) {
                now = outcome.nextAvailableAt!!
            }
        } while (outcome.outcome != JobOutcome.DEAD_LETTERED)
        val letter = deadLetters.findAll().single { it.documentId == id }
        return id to requireNotNull(letter.id)
    }

    private fun repairSource(documentId: UUID) {
        val request = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)
        val review = reviews.findById(documentId).orElseThrow()
        review.sourceCiphertext = cipher.encrypt(request.text, documentId)
        reviews.saveAndFlush(review)
    }
}
