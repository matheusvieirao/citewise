package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.contract.CreateNhrClauseRequest
import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.NhrClauseRefDto
import io.github.matheusvieirao.citewise.contract.NhrClauseResponse
import io.github.matheusvieirao.citewise.contract.RulebookStatus
import io.github.matheusvieirao.citewise.contract.UpdateNhrClauseRequest
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
@Transactional
@WithMockUser(roles = ["ADMIN"])
class AdminNhrCatalogIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Test
    fun `list exposes the Flyway-seeded catalog in deterministic order`() {
        val body = mockMvc.perform(get("/api/v1/admin/nhr-clauses"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(24))
            .andReturn().response.contentAsString
        val clauses = jsonMapper.readValue(body, Array<NhrClauseResponse>::class.java).toList()

        assertEquals(24, clauses.size)
        assertEquals(1, clauses.first().article)
        assertEquals(RulebookStatus.REPEALED, clauses.single { it.article == 13 }.status)
        assertEquals(NhrClauseRefDto(14, 1, "I"), clauses.single { it.article == 13 }.replacedBy)
    }

    @Test
    fun `admin can add a clause and later repeal it and the next review sees the change`() {
        val createBody = jsonMapper.writeValueAsString(
            CreateNhrClauseRequest(article = 60, paragraph = 2, item = "i", status = RulebookStatus.ACTIVE),
        )
        val createdResponse = mockMvc.perform(
            post("/api/v1/admin/nhr-clauses")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody),
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.article").value(60))
            .andExpect(jsonPath("$.paragraph").value(2))
            .andExpect(jsonPath("$.item").value("I"))
            .andReturn().response.contentAsString
        val created = jsonMapper.readValue(createdResponse, NhrClauseResponse::class.java)

        val type = DocumentType.RESIDENT_NOTICE
        val text = Fixtures.cleanText(type).replace("NHR Art. 30, §1", "NHR Art. 60, §2, item I")
        val request = DocumentSubmissionRequest(type, text, Fixtures.cleanMetadata(type))
        val activeReview = mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request)),
        ).andExpect(status().isCreated)
            .andReturn().response.contentAsString
        assertEquals(0, jsonMapper.readValue(activeReview, DocumentReviewResponse::class.java).findings.size)

        val updateBody = jsonMapper.writeValueAsString(
            UpdateNhrClauseRequest(
                status = RulebookStatus.REPEALED,
                replacedBy = NhrClauseRefDto(12, 3, "II"),
            ),
        )
        mockMvc.perform(
            put("/api/v1/admin/nhr-clauses/{id}", created.id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateBody),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("REPEALED"))
            .andExpect(jsonPath("$.replacedBy.article").value(12))

        val repealedReview = mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request)),
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.findings.length()").value(1))
            .andExpect(jsonPath("$.findings[0].code").value("CITATION_REPEALED"))
            .andExpect(jsonPath("$.findings[0].suggestions[0]").value("NHR Art. 12, §3, item II"))
            .andReturn().response.contentAsString
        assertTrue(repealedReview.contains("CITATION_REPEALED"))
    }

    @Test
    fun `duplicate clause returns conflict and repealed clause requires an active replacement`() {
        val duplicate = CreateNhrClauseRequest(article = 12, paragraph = 3, item = "II", status = RulebookStatus.ACTIVE)
        mockMvc.perform(
            post("/api/v1/admin/nhr-clauses")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(duplicate)),
        ).andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"))

        val missingReplacement = CreateNhrClauseRequest(article = 61, status = RulebookStatus.REPEALED)
        mockMvc.perform(
            post("/api/v1/admin/nhr-clauses")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(missingReplacement)),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.errors[0].field").value("replacedBy"))
    }
}
