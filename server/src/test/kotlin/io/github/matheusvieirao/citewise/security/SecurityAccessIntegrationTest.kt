package io.github.matheusvieirao.citewise.security

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
@Transactional
class SecurityAccessIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Test
    fun `unauthenticated user endpoint returns an RFC 9457 401 with a bearer challenge`() {
        mockMvc.perform(get("/api/v1/documents"))
            .andExpect(status().isUnauthorized)
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.type").value("urn:citewise:problem:unauthenticated"))
            .andExpect(jsonPath("$.title").value("Authentication required"))
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
            .andExpect(jsonPath("$.instance").value("/api/v1/documents"))
    }

    @Test
    fun `authenticated principal without a required role gets a 403 problem`() {
        mockMvc.perform(get("/api/v1/documents").with(authenticatedWithoutAuthorities()))
            .andExpect(status().isForbidden)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.type").value("urn:citewise:problem:access-denied"))
            .andExpect(jsonPath("$.title").value("Access denied"))
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
    }

    @Test
    fun `ANALYST can submit and read web documents`() {
        mockMvc.perform(get("/api/v1/documents").with(analystJwt()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.items").isArray)

        val created = mockMvc.perform(
            post("/api/v1/documents")
                .with(analystJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cleanRequestJson()),
        ).andExpect(status().isCreated)
            .andReturn().response.contentAsString
        val id = jsonMapper.readValue(created, DocumentReviewResponse::class.java).id

        mockMvc.perform(get("/api/v1/documents/{id}", id).with(analystJwt()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.id").value(id.toString()))
    }

    @Test
    fun `ADMIN can use admin endpoints and can also submit web documents`() {
        mockMvc.perform(get("/api/v1/admin/analysis-profiles").with(adminJwt()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(6))

        mockMvc.perform(
            post("/api/v1/documents")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cleanRequestJson()),
        ).andExpect(status().isCreated)
    }

    @Test
    fun `ANALYST cannot access an admin endpoint`() {
        mockMvc.perform(get("/api/v1/admin/analysis-profiles").with(analystJwt()))
            .andExpect(status().isForbidden)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
    }

    @Test
    fun `a scope-only machine token cannot access human endpoints`() {
        mockMvc.perform(get("/api/v1/documents").with(batchJwt()))
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))

        mockMvc.perform(
            post("/api/v1/documents")
                .with(batchJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(cleanRequestJson()),
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))

        mockMvc.perform(get("/api/v1/admin/analysis-profiles").with(batchJwt()))
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
    }

    @Test
    fun `a scope-only machine token is accepted by the real batch endpoint`() {
        mockMvc.perform(
            post("/api/v1/batch/documents")
                .with(batchJwt())
                .header("Idempotency-Key", "stage4-security-smoke")
                .contentType(MediaType.APPLICATION_JSON)
                .content(cleanRequestJson()),
        )
            .andExpect(status().isAccepted)
            .andExpect(jsonPath("$.status").value("RECEIVED"))
    }

    @Test
    fun `ANALYST and ADMIN roles do not grant the machine batch endpoint`() {
        mockMvc.perform(
            post("/api/v1/batch/documents")
                .with(analystJwt())
                .header("Idempotency-Key", "stage4-security-analyst")
                .contentType(MediaType.APPLICATION_JSON)
                .content(cleanRequestJson()),
        )
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))

        mockMvc.perform(
            post("/api/v1/batch/documents")
                .with(adminJwt())
                .header("Idempotency-Key", "stage4-security-admin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(cleanRequestJson()),
        )
            .andExpect(status().isForbidden)
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
    }

    private fun cleanRequestJson(): String =
        jsonMapper.writeValueAsString(Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE))
}
