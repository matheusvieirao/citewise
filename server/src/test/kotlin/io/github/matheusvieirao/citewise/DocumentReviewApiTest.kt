package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
@Transactional
@WithMockUser(roles = ["ANALYST"])
class DocumentReviewApiTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @ParameterizedTest
    @EnumSource(DocumentType::class)
    fun `clean fictional document for every type returns a completed review with no findings`(type: DocumentType) {
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Fixtures.cleanRequest(type))),
        ).andExpect(status().isCreated())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.id").isNotEmpty)
            .andExpect(jsonPath("$.documentType").value(type.name))
            .andExpect(jsonPath("$.status").value("COMPLETED"))
            .andExpect(jsonPath("$.submittedAt").isNotEmpty)
            .andExpect(jsonPath("$.completedAt").isNotEmpty)
            .andExpect(jsonPath("$.findings").isEmpty)
            .andExpect(jsonPath("$.severityCounts.error").value(0))
            .andExpect(jsonPath("$.severityCounts.warning").value(0))
            .andExpect(jsonPath("$.severityCounts.info").value(0))
    }

    @Test
    fun `review response contains ordered findings, offsets, suggestions and severity counts`() {
        val type = DocumentType.RESIDENT_NOTICE
        val text = Fixtures.cleanText(type)
            .replace("Notice Type: Inspection Notice", "Notice Type:     ")
            .replace("NHR Art. 30, §1.", "NHR Art. 30, §1. See §3, item II.")
        val start = text.indexOf("§3, item II")
        val end = start + "§3, item II".length
        val request = DocumentSubmissionRequest(type, text, Fixtures.cleanMetadata(type))

        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request)),
        ).andExpect(status().isCreated())
            .andExpect(jsonPath("$.findings.length()").value(2))
            .andExpect(jsonPath("$.findings[0].code").value("MISSING_REQUIRED_FIELD"))
            .andExpect(jsonPath("$.findings[0].severity").value("ERROR"))
            .andExpect(jsonPath("$.findings[0].start").value(text.indexOf("BODY")))
            .andExpect(jsonPath("$.findings[0].end").value(text.indexOf("BODY")))
            .andExpect(jsonPath("$.findings[0].excerpt").value(""))
            .andExpect(jsonPath("$.findings[1].code").value("CITATION_INCOMPLETE"))
            .andExpect(jsonPath("$.findings[1].severity").value("WARNING"))
            .andExpect(jsonPath("$.findings[1].start").value(start))
            .andExpect(jsonPath("$.findings[1].end").value(end))
            .andExpect(jsonPath("$.findings[1].excerpt").value("§3, item II"))
            .andExpect(jsonPath("$.findings[1].suggestions[0]").value("NHR Art. 12, §3, item II"))
            .andExpect(jsonPath("$.severityCounts.error").value(1))
            .andExpect(jsonPath("$.severityCounts.warning").value(1))
            .andExpect(jsonPath("$.severityCounts.info").value(0))
    }

    @Test
    fun `invalid tax ID is masked in the response and never returned raw`() {
        val type = DocumentType.LEASE_AMENDMENT
        val text = Fixtures.cleanText(type) + "\nThe fictional file references CPF 529.982.247-24."
        val request = DocumentSubmissionRequest(type, text, Fixtures.cleanMetadata(type))
        val result = mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request)),
        ).andExpect(status().isCreated())
            .andExpect(jsonPath("$.findings[0].code").value("INVALID_TAX_ID"))
            .andExpect(jsonPath("$.findings[0].excerpt").value("***.***.***-**"))
            .andExpect(content().string(not(containsString("529.982.247-24"))))
            .andReturn()

        assertTrue(result.response.contentAsString.contains("INVALID_TAX_ID"))
    }
}
