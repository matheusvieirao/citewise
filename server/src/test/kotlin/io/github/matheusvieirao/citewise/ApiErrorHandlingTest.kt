package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.error.ProblemKind
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
@Transactional
@WithMockUser(roles = ["ANALYST"])
class ApiErrorHandlingTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `valid request reaches the review operation`() {
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(validRequest()),
        ).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("COMPLETED"))
    }

    @Test
    fun `blank text returns a validation problem with field errors`() {
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"documentType":"RESIDENT_NOTICE","text":"   "}"""),
        ).andExpectProblem(ProblemKind.VALIDATION_FAILED)
            .andExpect(jsonPath("$.errors[0].field").value("text"))
            .andExpect(jsonPath("$.errors[0].message").value("text must not be blank"))
    }

    @Test
    fun `text above the contract limit returns a validation problem`() {
        val text = "a".repeat(200_001)
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"documentType":"RESIDENT_NOTICE","text":"$text"}"""),
        ).andExpectProblem(ProblemKind.VALIDATION_FAILED)
            .andExpect(jsonPath("$.errors[0].field").value("text"))
            .andExpect(jsonPath("$.errors[0].message").value("text must contain at most 200000 characters"))
    }

    @Test
    fun `malformed JSON returns a malformed request problem`() {
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"documentType":"""),
        ).andExpectProblem(ProblemKind.MALFORMED_REQUEST)
    }

    @Test
    fun `missing required field returns a malformed request problem`() {
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"documentType":"RESIDENT_NOTICE"}"""),
        ).andExpectProblem(ProblemKind.MALFORMED_REQUEST)
    }

    @Test
    fun `unknown field is rejected by the strict JSON contract`() {
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"documentType":"RESIDENT_NOTICE","text":"Hello","unexpected":true}"""),
        ).andExpectProblem(ProblemKind.MALFORMED_REQUEST)
    }

    @Test
    fun `unknown enum value returns a malformed request problem`() {
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"documentType":"UNKNOWN","text":"Hello"}"""),
        ).andExpectProblem(ProblemKind.MALFORMED_REQUEST)
    }

    @Test
    fun `unsupported media type returns a problem and the accepted type`() {
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.TEXT_PLAIN)
                .content("Hello"),
        ).andExpectProblem(ProblemKind.UNSUPPORTED_MEDIA_TYPE)
            .andExpect(header().string(HttpHeaders.ACCEPT, containsString(MediaType.APPLICATION_JSON_VALUE)))
    }

    @Test
    fun `unsupported method returns a problem and Allow header`() {
        mockMvc.perform(delete("/api/v1/documents"))
            .andExpectProblem(ProblemKind.METHOD_NOT_ALLOWED)
            .andExpect(header().string(HttpHeaders.ALLOW, containsString("POST")))
    }

    @Test
    fun `unmapped route is denied by the deny-by-default policy with a problem`() {
        mockMvc.perform(get("/api/v1/does-not-exist"))
            .andExpectProblem(ProblemKind.ACCESS_DENIED, instance = "/api/v1/does-not-exist")
    }

    private fun validRequest(): String =
        """
        {
          "documentType": "RESIDENT_NOTICE",
          "text": "Fictional notice from Northwind Residences."
        }
        """.trimIndent()

    private fun ResultActions.andExpectProblem(
        kind: ProblemKind,
        instance: String = "/api/v1/documents",
    ): ResultActions =
        andExpect(status().`is`(kind.status.value()))
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.type").value(kind.type.toString()))
            .andExpect(jsonPath("$.title").value(kind.title))
            .andExpect(jsonPath("$.status").value(kind.status.value()))
            .andExpect(jsonPath("$.code").value(kind.code))
            .andExpect(jsonPath("$.instance").value(instance))
            .andExpect(jsonPath("$.detail").isString())
}
