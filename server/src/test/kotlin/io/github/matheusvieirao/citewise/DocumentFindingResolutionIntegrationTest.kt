package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.FindingResolution
import io.github.matheusvieirao.citewise.contract.FindingResponse
import io.github.matheusvieirao.citewise.review.DocumentFindingRepository
import io.github.matheusvieirao.citewise.rules.Fixtures
import io.github.matheusvieirao.citewise.security.analystJwt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
@Transactional
class DocumentFindingResolutionIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Autowired
    private lateinit var findings: DocumentFindingRepository

    @Test
    fun `ignoring a finding records who and when and blocks a later apply`() {
        val review = submit()
        val finding = review.findings.single()
        assertEquals(FindingResolution.OPEN, finding.resolution)
        assertNull(finding.resolvedAt)
        assertNull(finding.appliedSuggestion)

        val ignored = ignoreSuccess(review.id.toString(), finding.id)
        assertEquals(FindingResolution.IGNORED, ignored.resolution)
        assertNotNull(ignored.resolvedAt)
        assertNotNull(ignored.resolvedBy)
        assertNull(ignored.appliedSuggestion)

        val repeated = ignoreSuccess(review.id.toString(), finding.id)
        assertEquals(ignored.resolvedAt, repeated.resolvedAt)

        applyRequest(review.id.toString(), finding.id, 0)
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"))
        assertEquals(
            FindingResolution.IGNORED,
            getReview(review.id.toString()).findings.single().resolution,
        )
        val stored = findings.findById(finding.id).orElseThrow()
        assertEquals(FindingResolution.IGNORED, stored.resolution)
        assertNotNull(stored.resolvedAt)
        assertNotNull(stored.resolvedBy)
        assertNull(stored.appliedSuggestion)
    }

    @Test
    fun `applying a suggestion records its exact text and cannot be replaced by another decision`() {
        val review = submit()
        val finding = review.findings.single()
        val applied = applySuccess(review.id.toString(), finding.id, 0)

        assertEquals(FindingResolution.APPLIED, applied.resolution)
        assertNotNull(applied.resolvedAt)
        assertNotNull(applied.resolvedBy)
        assertEquals(finding.suggestions[0], applied.appliedSuggestion)
        assertEquals(finding.suggestions, applied.suggestions)

        applyRequest(review.id.toString(), finding.id, 0).andExpect(status().isOk)
        applyRequest(review.id.toString(), finding.id, 1)
            .andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"))
        ignoreRequest(review.id.toString(), finding.id).andExpect(status().isConflict)

        val fetched = getReview(review.id.toString()).findings.single()
        assertEquals(FindingResolution.APPLIED, fetched.resolution)
        assertEquals(finding.suggestions[0], fetched.appliedSuggestion)
        val stored = findings.findById(finding.id).orElseThrow()
        assertEquals(finding.suggestions[0], stored.appliedSuggestion)
    }

    @Test
    fun `suggestion index and finding ownership are validated`() {
        val review = submit()
        val finding = review.findings.single()
        val second = submit()
        val secondFinding = second.findings.single()

        applyRequest(second.id.toString(), secondFinding.id, 99)
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.errors[0].field").value("suggestionIndex"))
        applyRequest(second.id.toString(), secondFinding.id, -1)
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.errors[0].field").value("suggestionIndex"))
        assertEquals(FindingResolution.OPEN, getReview(second.id.toString()).findings.single().resolution)

        ignoreRequest(review.id.toString(), 999_999_999L).andExpect(status().isNotFound)
        ignoreRequest("00000000-0000-0000-0000-000000000000", finding.id).andExpect(status().isNotFound)
        applyRequest(review.id.toString(), secondFinding.id, 0).andExpect(status().isNotFound)
    }

    @Test
    fun `finding actions require an authenticated user role`() {
        val review = submit()
        val finding = review.findings.single()
        mockMvc.perform(post("/api/v1/documents/{doc}/findings/{finding}/ignore", review.id, finding.id))
            .andExpect(status().isUnauthorized)
        mockMvc.perform(
            post("/api/v1/documents/{doc}/findings/{finding}/apply", review.id, finding.id)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"suggestionIndex":0}"""),
        ).andExpect(status().isUnauthorized)
    }

    private fun submit(request: DocumentSubmissionRequest = citationIncompleteRequest()): DocumentReviewResponse {
        val body = mockMvc.perform(
            post("/api/v1/documents")
                .with(analystJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request)),
        ).andExpect(status().isCreated).andReturn().response.contentAsString
        return jsonMapper.readValue(body, DocumentReviewResponse::class.java)
    }

    private fun citationIncompleteRequest(): DocumentSubmissionRequest {
        val base = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)
        return base.copy(
            text = base.text.replace(
                "NHR Art. 30, §1.",
                "NHR Art. 30, §1. See §3, item II.",
            ),
        )
    }

    private fun getReview(id: String): DocumentReviewResponse {
        val body = mockMvc.perform(get("/api/v1/documents/{id}", id).with(analystJwt()))
            .andExpect(status().isOk).andReturn().response.contentAsString
        return jsonMapper.readValue(body, DocumentReviewResponse::class.java)
    }

    private fun ignoreRequest(documentId: String, findingId: Long): ResultActions =
        mockMvc.perform(
            post("/api/v1/documents/{doc}/findings/{finding}/ignore", documentId, findingId).with(analystJwt()),
        )

    private fun ignoreSuccess(documentId: String, findingId: Long): FindingResponse {
        val body = mockMvc.perform(
            post("/api/v1/documents/{doc}/findings/{finding}/ignore", documentId, findingId).with(analystJwt()),
        ).andExpect(status().isOk).andReturn().response.contentAsString
        return jsonMapper.readValue(body, FindingResponse::class.java)
    }

    private fun applyRequest(documentId: String, findingId: Long, suggestionIndex: Int): ResultActions =
        mockMvc.perform(
            post("/api/v1/documents/{doc}/findings/{finding}/apply", documentId, findingId)
                .with(analystJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"suggestionIndex":$suggestionIndex}"""),
        )

    private fun applySuccess(documentId: String, findingId: Long, suggestionIndex: Int): FindingResponse {
        val body = applyRequest(documentId, findingId, suggestionIndex)
            .andExpect(status().isOk).andReturn().response.contentAsString
        return jsonMapper.readValue(body, FindingResponse::class.java)
    }
}
