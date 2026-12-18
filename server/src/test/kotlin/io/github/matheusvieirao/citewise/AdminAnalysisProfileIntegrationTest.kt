package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.AnalysisProfileResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.EnabledRuleUpdate
import io.github.matheusvieirao.citewise.contract.FindingSeverity
import io.github.matheusvieirao.citewise.contract.UpdateAnalysisProfileRequest
import io.github.matheusvieirao.citewise.rules.AnalysisProfileRepository
import io.github.matheusvieirao.citewise.rules.Fixtures
import io.github.matheusvieirao.citewise.rules.RuleCode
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
class AdminAnalysisProfileIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Autowired
    private lateinit var profileRepository: AnalysisProfileRepository

    @Test
    fun `list returns all six seeded profiles with all eight rules`() {
        val body = mockMvc.perform(get("/api/v1/admin/analysis-profiles"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(6))
            .andReturn().response.contentAsString
        val profiles = jsonMapper.readValue(body, Array<AnalysisProfileResponse>::class.java)

        assertTrue(profiles.all { it.enabledRules.size == 8 })
        assertEquals(
            setOf("web-lease-amendment-default", "web-expense-report-default", "web-resident-notice-default"),
            profiles.filter { it.channel == AnalysisChannel.WEB }.map { it.name }.toSet(),
        )
    }

    @Test
    fun `updating a profile changes enabled rules and severity override for the next review`() {
        val profileId = profileRepository.findAll()
            .first { it.documentType == DocumentType.RESIDENT_NOTICE && it.channel == AnalysisChannel.WEB }
            .id!!
        val enabledRules = RuleCode.entries
            .filter { it != RuleCode.CITATION_INCOMPLETE }
            .map { EnabledRuleUpdate(code = it.name, severityOverride = if (it == RuleCode.HEADER_INCONSISTENCY) FindingSeverity.INFO else null) }
        val updateBody = jsonMapper.writeValueAsString(UpdateAnalysisProfileRequest(enabledRules))

        val responseBody = mockMvc.perform(
            put("/api/v1/admin/analysis-profiles/{id}", profileId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateBody),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.enabledRules.length()").value(7))
            .andReturn().response.contentAsString
        val updated = jsonMapper.readValue(responseBody, AnalysisProfileResponse::class.java)
        assertEquals(false, updated.enabledRules.any { it.code == "CITATION_INCOMPLETE" })
        assertEquals(
            "INFO",
            updated.enabledRules.single { it.code == "HEADER_INCONSISTENCY" }.severityOverride?.name,
        )

        val withIncompleteCitation = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE).let { request ->
            request.copy(text = request.text.replace("NHR Art. 30, §1.", "NHR Art. 30, §1. See §3, item II."))
        }
        val reviewBody = mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(withIncompleteCitation)),
        ).andExpect(status().isCreated)
            .andReturn().response.contentAsString
        val review = jsonMapper.readValue(reviewBody, io.github.matheusvieirao.citewise.contract.DocumentReviewResponse::class.java)
        assertTrue(review.findings.isEmpty(), "Disabled CITATION_INCOMPLETE must not run")
        assertEquals(0, review.severityCounts.warning)

        val metadataMismatch = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE).let { request ->
            request.copy(metadata = request.metadata!!.copy(propertyName = "Northwind Residences - Other Property"))
        }
        val mismatchBody = mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(metadataMismatch)),
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.findings.length()").value(1))
            .andExpect(jsonPath("$.findings[0].code").value("HEADER_INCONSISTENCY"))
            .andExpect(jsonPath("$.findings[0].severity").value("INFO"))
            .andExpect(jsonPath("$.severityCounts.info").value(1))
            .andReturn().response.contentAsString
        assertTrue(mismatchBody.contains("HEADER_INCONSISTENCY"))
    }

    @Test
    fun `invalid rule codes and duplicates return validation problems`() {
        val profileId = profileRepository.findAll().first().id!!
        val invalid = jsonMapper.writeValueAsString(
            UpdateAnalysisProfileRequest(listOf(EnabledRuleUpdate("NOT_A_RULE"))),
        )
        mockMvc.perform(
            put("/api/v1/admin/analysis-profiles/{id}", profileId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(invalid),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.errors[0].field").value("enabledRules[0].code"))

        val duplicate = jsonMapper.writeValueAsString(
            UpdateAnalysisProfileRequest(
                listOf(
                    EnabledRuleUpdate(RuleCode.INVALID_DATE.name),
                    EnabledRuleUpdate(RuleCode.INVALID_DATE.name),
                ),
            ),
        )
        mockMvc.perform(
            put("/api/v1/admin/analysis-profiles/{id}", profileId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(duplicate),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
    }

    @Test
    fun `unknown profile returns a 404 problem`() {
        mockMvc.perform(get("/api/v1/admin/analysis-profiles/{id}", 999999))
            .andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
    }
}
