package io.github.matheusvieirao.citewise

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.nio.file.Files
import java.nio.file.Path
import java.nio.charset.StandardCharsets

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
class OpenApiContractTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `OpenAPI document describes the contract with examples`() {
        mockMvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.openapi").exists())
            .andExpect(jsonPath("$.info.title").value("Citewise API"))
            .andExpect(jsonPath("$.info.version").value("v1"))
            .andExpect(jsonPath("$.paths['/api/v1/documents'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/documents'].get").exists())
            .andExpect(jsonPath("$.paths['/api/v1/documents/{id}'].get").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/analysis-profiles'].get").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/analysis-profiles/{id}'].put").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/nhr-clauses'].get").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/nhr-clauses'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/nhr-clauses/{id}'].put").exists())
            .andExpect(jsonPath("$.paths['/api/v1/batch/documents'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/batch/documents/{id}'].get").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/dead-letters'].get").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/dead-letters/{id}/reprocess'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/dead-letters/reprocess'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/dead-letters/{id}/discard'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/recipient-groups'].get").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/recipient-groups'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/recipient-groups/{id}'].put").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/subscriptions'].get").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/subscriptions'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/subscriptions/{id}'].put").exists())
            .andExpect(jsonPath("$.paths['/api/v1/admin/subscriptions/{id}'].delete").exists())
            .andExpect(jsonPath("$.paths['/api/v1/documents/{documentId}/findings/{findingId}/ignore'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/documents/{documentId}/findings/{findingId}/apply'].post").exists())
            .andExpect(
                jsonPath("$.paths['/api/v1/documents'].post.requestBody.content['application/json'].examples['resident-notice']").exists(),
            )
            .andExpect(
                jsonPath("$.paths['/api/v1/documents'].post.responses['201'].content['application/json'].examples['completed-review']").exists(),
            )
            .andExpect(jsonPath("$.paths['/api/v1/documents'].post.responses['400']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/documents'].post.responses['413']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/documents'].post.responses['415']").exists())
            .andExpect(jsonPath("$.components.schemas.DocumentSubmissionRequest").exists())
            .andExpect(jsonPath("$.components.schemas.DocumentReviewResponse").exists())
            .andExpect(jsonPath("$.components.schemas.FindingResponse").exists())
            .andExpect(jsonPath("$.components.schemas.PageResponseDocumentReviewResponse").exists())
            .andExpect(jsonPath("$.components.schemas.AnalysisProfileResponse").exists())
            .andExpect(jsonPath("$.components.schemas.NhrClauseResponse").exists())
            .andExpect(jsonPath("$.components.schemas.RecipientGroupRequest").exists())
            .andExpect(jsonPath("$.components.schemas.RecipientGroupResponse").exists())
            .andExpect(jsonPath("$.components.schemas.CreateSubscriptionRequest").exists())
            .andExpect(jsonPath("$.components.schemas.UpdateSubscriptionRequest").exists())
            .andExpect(jsonPath("$.components.schemas.SubscriptionResponse").exists())
            .andExpect(jsonPath("$.components.schemas.ApplySuggestionRequest").exists())
            .andExpect(jsonPath("$.components.schemas.FindingResponse.properties.resolution").exists())
            .andExpect(jsonPath("$.components.schemas.FindingResponse.properties.resolution.enum[0]").value("OPEN"))
            .andExpect(jsonPath("$.components.schemas.FindingResponse.properties.resolution.enum[1]").value("IGNORED"))
            .andExpect(jsonPath("$.components.schemas.FindingResponse.properties.resolution.enum[2]").value("APPLIED"))
            .andExpect(jsonPath("$.components.schemas.FindingResponse.properties.appliedSuggestion").exists())
            .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
            .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
            .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.bearerFormat").value("JWT"))
            .andExpect(jsonPath("$.security[0].bearerAuth").isArray)
    }

    @Test
    fun `Swagger UI is served`() {
        mockMvc.perform(get("/swagger-ui/index.html"))
            .andExpect(status().isOk)
            .andExpect(content().string(org.hamcrest.Matchers.containsString("Swagger UI")))
    }

    @Test
    fun `committed OpenAPI document matches the generated document`() {
        val generatedResponse = mockMvc.perform(get("/v3/api-docs.yaml"))
            .andExpect(status().isOk)
            .andReturn().response
        val generated = String(generatedResponse.contentAsByteArray, StandardCharsets.UTF_8)
        val root = Path.of(System.getProperty("citewise.project.root"))
        val spec = root.resolve("docs").resolve("openapi.yaml")
        val normalized = generated.replace("\r\n", "\n").trimEnd()

        if (System.getenv("CITEWISE_UPDATE_OPENAPI") == "true") {
            Files.createDirectories(spec.parent)
            Files.writeString(spec, normalized + "\n")
        } else {
            assertTrue(Files.exists(spec), "Missing $spec. Regenerate it with CITEWISE_UPDATE_OPENAPI=true.")
            val committed = Files.readString(spec).replace("\r\n", "\n").trimEnd()
            assertEquals(committed, normalized, "The committed OpenAPI document is stale. Regenerate it.")
        }
    }
}
