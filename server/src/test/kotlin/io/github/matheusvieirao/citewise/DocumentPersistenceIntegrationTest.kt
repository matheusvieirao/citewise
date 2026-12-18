package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.FindingSeverity
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.review.DocumentFindingEntity
import io.github.matheusvieirao.citewise.review.DocumentFindingRepository
import io.github.matheusvieirao.citewise.review.DocumentReviewEntity
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.review.SourceDigest
import io.github.matheusvieirao.citewise.rules.AnalysisProfileRepository
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
@Transactional
@WithMockUser(roles = ["ANALYST"])
class DocumentPersistenceIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Autowired
    private lateinit var reviewRepository: DocumentReviewRepository

    @Autowired
    private lateinit var findingRepository: DocumentFindingRepository

    @Autowired
    private lateinit var profileRepository: AnalysisProfileRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `submit persists hash, metadata, findings and suggestions without raw source text`() {
        val type = DocumentType.LEASE_AMENDMENT
        val marker = "Fictional marker unique to this submitted document"
        val rawCpf = "529.982.247-24"
        val text = Fixtures.cleanText(type) + "\n$marker, filing reference for CPF $rawCpf."
        val request = DocumentSubmissionRequest(type, text, Fixtures.cleanMetadata(type))
        val result = mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request)),
        ).andExpect(status().isCreated)
            .andReturn().response.contentAsString
        val response = jsonMapper.readValue(result, DocumentReviewResponse::class.java)
        val entity = reviewRepository.findById(response.id).orElseThrow()

        assertEquals(DocumentType.LEASE_AMENDMENT, entity.documentType)
        assertEquals(AnalysisChannel.WEB, entity.channel)
        assertEquals(ReviewStatus.COMPLETED, entity.status)
        assertEquals(SourceDigest.sha256Hex(text), entity.sourceSha256)
        assertEquals("Northwind Residences - Maple Court", entity.propertyName)
        assertEquals("2026-01-01", entity.reportingPeriodStart.toString())
        assertEquals("2026-01-31", entity.reportingPeriodEnd.toString())
        assertEquals(response.submittedAt, entity.submittedAt)
        assertEquals(response.completedAt, entity.completedAt)
        assertNotNull(entity.analysisProfileId)
        assertEquals(response.id, entity.id)

        val findings = findingRepository.findAllByDocumentIdOrderByPositionAsc(response.id)
        assertEquals(1, findings.size)
        assertEquals("INVALID_TAX_ID", findings.single().ruleCode)
        assertEquals(FindingSeverity.ERROR, findings.single().severity)
        assertEquals(0, findings.single().position)
        assertEquals("***.***.***-**", findings.single().excerpt)
        assertTrue(findings.single().suggestions.isNotEmpty())
        assertEquals(response.findings.single().suggestions, findings.single().suggestions)

        val rawSourceRows = jdbcTemplate.queryForObject(
            """
            SELECT
              (SELECT count(*) FROM document_reviews AS r WHERE row_to_json(r)::text LIKE ?) +
              (SELECT count(*) FROM document_findings AS f WHERE row_to_json(f)::text LIKE ?)
            """.trimIndent(),
            Long::class.java,
            "%$marker%",
            "%$marker%",
        )
        assertEquals(0L, rawSourceRows)
        val rawTaxIdRows = jdbcTemplate.queryForObject(
            """
            SELECT
              (SELECT count(*) FROM document_reviews AS r WHERE row_to_json(r)::text LIKE ?) +
              (SELECT count(*) FROM document_findings AS f WHERE row_to_json(f)::text LIKE ?)
            """.trimIndent(),
            Long::class.java,
            "%$rawCpf%",
            "%$rawCpf%",
        )
        assertEquals(0L, rawTaxIdRows)
    }

    @Test
    fun `get by id returns the persisted review and unknown id returns a 404 problem`() {
        val type = DocumentType.RESIDENT_NOTICE
        val created = mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Fixtures.cleanRequest(type))),
        ).andExpect(status().isCreated)
            .andReturn().response.contentAsString
        val id = jsonMapper.readValue(created, DocumentReviewResponse::class.java).id

        mockMvc.perform(get("/api/v1/documents/{id}", id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(id.toString()))
            .andExpect(jsonPath("$.documentType").value("RESIDENT_NOTICE"))
            .andExpect(jsonPath("$.status").value("COMPLETED"))
            .andExpect(jsonPath("$.findings").isEmpty)

        val missing = UUID.fromString("00000000-0000-0000-0000-000000000000")
        mockMvc.perform(get("/api/v1/documents/{id}", missing))
            .andExpect(status().isNotFound)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
            .andExpect(jsonPath("$.detail").value(containsString(missing.toString())))
    }

    @Test
    fun `listing is newest first, paginated and carries findings with severity counts`() {
        val profileId = webProfileId(DocumentType.LEASE_AMENDMENT)
        val ids = listOf(
            UUID.fromString("10000000-0000-0000-0000-000000000001"),
            UUID.fromString("10000000-0000-0000-0000-000000000002"),
            UUID.fromString("10000000-0000-0000-0000-000000000003"),
        )
        seedReview(ids[0], "2026-01-01T10:00:00Z", profileId)
        seedReview(ids[1], "2026-01-02T10:00:00Z", profileId)
        seedReview(ids[2], "2026-01-03T10:00:00Z", profileId)

        mockMvc.perform(get("/api/v1/documents").param("page", "0").param("size", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.page").value(0))
            .andExpect(jsonPath("$.size").value(2))
            .andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.totalPages").value(2))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[0].id").value(ids[2].toString()))
            .andExpect(jsonPath("$.items[1].id").value(ids[1].toString()))
            .andExpect(jsonPath("$.items[0].findings.length()").value(2))
            .andExpect(jsonPath("$.items[0].findings[0].suggestions.length()").value(2))
            .andExpect(jsonPath("$.items[0].severityCounts.error").value(1))
            .andExpect(jsonPath("$.items[0].severityCounts.warning").value(1))
            .andExpect(jsonPath("$.items[0].severityCounts.info").value(0))

        mockMvc.perform(get("/api/v1/documents").param("page", "1").param("size", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(ids[0].toString()))

        mockMvc.perform(get("/api/v1/documents").param("page", "5").param("size", "2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items").isEmpty)
            .andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.totalPages").value(2))
    }

    @Test
    fun `empty listing has zero totals`() {
        mockMvc.perform(get("/api/v1/documents"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items").isEmpty)
            .andExpect(jsonPath("$.totalElements").value(0))
            .andExpect(jsonPath("$.totalPages").value(0))
    }

    @Test
    fun `page size is capped and invalid page parameters return a validation problem`() {
        mockMvc.perform(get("/api/v1/documents").param("size", "101"))
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))

        mockMvc.perform(get("/api/v1/documents").param("page", "-1"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
    }

    private fun webProfileId(type: DocumentType): Long =
        profileRepository.findAll()
            .first { it.documentType == type && it.channel == AnalysisChannel.WEB }
            .id!!

    private fun seedReview(id: UUID, submittedAt: String, profileId: Long) {
        val time = Instant.parse(submittedAt)
        reviewRepository.save(
            DocumentReviewEntity(
                id = id,
                documentType = DocumentType.LEASE_AMENDMENT,
                channel = AnalysisChannel.WEB,
                status = ReviewStatus.COMPLETED,
                sourceSha256 = SourceDigest.sha256Hex("seeded $id"),
                submittedAt = time,
                completedAt = time,
                analysisProfileId = profileId,
            ),
        )
        findingRepository.saveAll(
            listOf(
                DocumentFindingEntity(
                    documentId = id,
                    position = 0,
                    ruleCode = "AMOUNT_WORDS_MISMATCH",
                    severity = FindingSeverity.ERROR,
                    startOffset = 1,
                    endOffset = 5,
                    excerpt = "error",
                    message = "first",
                    suggestions = listOf("a", "b"),
                ),
                DocumentFindingEntity(
                    documentId = id,
                    position = 1,
                    ruleCode = "CITATION_INCOMPLETE",
                    severity = FindingSeverity.WARNING,
                    startOffset = 6,
                    endOffset = 9,
                    excerpt = "warning",
                    message = "second",
                    suggestions = emptyList(),
                ),
            ),
        )
    }
}
