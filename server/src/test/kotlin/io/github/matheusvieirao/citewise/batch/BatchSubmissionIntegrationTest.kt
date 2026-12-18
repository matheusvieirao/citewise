package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.review.DocumentFindingRepository
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.review.SourceDigest
import io.github.matheusvieirao.citewise.rules.Fixtures
import io.github.matheusvieirao.citewise.security.batchJwt
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
class BatchSubmissionIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var reviews: DocumentReviewRepository

    @Autowired
    private lateinit var findingRows: DocumentFindingRepository

    @Autowired
    private lateinit var jobs: DocumentJobRepository

    @Autowired
    private lateinit var submissions: BatchSubmissionRepository

    @Autowired
    private lateinit var cipher: SourceTextCipher

    @Autowired
    private lateinit var properties: io.github.matheusvieirao.citewise.config.BatchProperties

    @BeforeEach
    @AfterEach
    fun clean() = BatchTestData.clean(jdbcTemplate)

    @Test
    fun `first BATCH submission encrypts the source and creates one pending job in the same transaction`() {
        val base = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)
        val personName = "Zephyrine Marigold"
        val taxId = "529.982.247-24"
        val request = base.copy(
            text = base.text
                .replace("Recipient: Jordan Example", "Recipient: $personName")
                .replace(
                    "This fictional notice explains an inspection",
                    "This fictional notice cites CPF $taxId and explains an inspection",
                ),
        )
        val result = submit("first-key", request)

        assertEquals(202, result.statusCode)
        assertEquals("RECEIVED", result.body["status"])
        val id = UUID.fromString(result.body["id"] as String)
        assertNotNull(result.location)
        assertTrue(result.location!!.endsWith("/api/v1/batch/documents/$id"))

        val review = reviews.findById(id).orElseThrow()
        assertEquals(ReviewStatus.RECEIVED, review.status)
        assertEquals(DocumentType.RESIDENT_NOTICE, review.documentType)
        assertEquals(SourceDigest.sha256Hex(request.text), review.sourceSha256)
        assertNull(review.completedAt)
        val envelope = review.sourceCiphertext
        assertNotNull(envelope)
        requireNotNull(envelope)
        assertNotEquals(request.text, envelope)
        assertFalse(envelope.contains("Northwind"))
        assertEquals(request.text, cipher.decrypt(envelope, id))
        assertEquals(review.submittedAt.plus(properties.sourceTtl), review.sourceExpiresAt)

        val job = jobs.findByDocumentId(id)!!
        assertEquals(JobStatus.PENDING, job.status)
        assertEquals(0, job.attempts)
        assertEquals(properties.maxAttempts, job.maxAttempts)
        assertEquals(review.submittedAt, job.availableAt)
        assertNull(job.finishedAt)
        assertTrue(findingRows.findAllByDocumentIdOrderByPositionAsc(id).isEmpty())
        assertTrue(BatchTestData.tablesContaining(jdbcTemplate, personName).isEmpty())
        assertTrue(BatchTestData.tablesContaining(jdbcTemplate, taxId).isEmpty())

        val claim = submissions.findByClientIdAndIdempotencyKey("citewise-batch", "first-key")!!
        assertEquals(id, claim.documentId)
        assertEquals(SourceDigest.sha256Hex(jsonMapper.writeValueAsString(request)), claim.requestSha256)
        assertEquals(1, submissions.count())
    }

    @Test
    fun `same key and same request replays the original document without new work`() {
        val request = Fixtures.cleanRequest(DocumentType.LEASE_AMENDMENT)
        val first = submit("replay-key", request)
        val second = submit("replay-key", request)

        assertEquals(202, second.statusCode)
        assertEquals(first.body["id"], second.body["id"])
        assertEquals("RECEIVED", second.body["status"])
        assertEquals(1, reviews.count())
        assertEquals(1, jobs.count())
        assertEquals(1, submissions.count())
    }

    @Test
    fun `same key with a different request is a conflict and creates nothing`() {
        val firstRequest = Fixtures.cleanRequest(DocumentType.LEASE_AMENDMENT)
        submit("conflict-key", firstRequest)
        val changed = firstRequest.copy(text = firstRequest.text + "\nA different fictional line.")

        val result = submit("conflict-key", changed, expectStatus = 409)
        assertEquals("RESOURCE_CONFLICT", result.body["code"])
        assertEquals(1, reviews.count())
        assertEquals(1, jobs.count())
        assertEquals(1, submissions.count())
    }

    @Test
    fun `idempotency keys are scoped apart and a different key creates a different document`() {
        val request = Fixtures.cleanRequest(DocumentType.EXPENSE_REPORT)
        val first = submit("key-one", request)
        val second = submit("key-two", request)

        assertNotEquals(first.body["id"], second.body["id"])
        assertEquals(2, reviews.count())
        assertEquals(2, jobs.count())
        assertEquals(2, submissions.count())
    }

    @Test
    fun `another machine client cannot read a document it did not submit`() {
        val id = UUID.fromString(submit("owner-key", Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)).body["id"] as String)

        mockMvc.perform(get("/api/v1/batch/documents/{id}", id).with(batchJwt("another-batch-client")))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
        mockMvc.perform(get("/api/v1/batch/documents/{id}", id).with(batchJwt()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(id.toString()))
    }

    @Test
    fun `missing, blank, or oversized Idempotency-Key is a validation problem`() {
        val request = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)
        mockMvc.perform(
            post("/api/v1/batch/documents")
                .with(batchJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request)),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"))

        val blank = submit("   ", request, expectStatus = 400)
        assertEquals("VALIDATION_FAILED", blank.body["code"])

        val oversized = submit("x".repeat(129), request, expectStatus = 400)
        assertEquals("VALIDATION_FAILED", oversized.body["code"])
        assertEquals(0, reviews.count())
    }

    private fun submit(
        key: String,
        request: DocumentSubmissionRequest,
        expectStatus: Int = 202,
    ): HttpResult {
        val builder = post("/api/v1/batch/documents")
            .with(batchJwt())
            .contentType(MediaType.APPLICATION_JSON)
            .content(jsonMapper.writeValueAsString(request))
        builder.header("Idempotency-Key", key)
        val result = mockMvc.perform(builder).andReturn().response
        assertEquals(expectStatus, result.status, "unexpected status: ${result.contentAsString}")
        @Suppress("UNCHECKED_CAST")
        val body = jsonMapper.readValue(result.contentAsByteArray, Map::class.java) as Map<String, Any?>
        return HttpResult(result.status, result.getHeader(HttpHeaders.LOCATION), body)
    }

    private data class HttpResult(
        val statusCode: Int,
        val location: String?,
        val body: Map<String, Any?>,
    )
}
