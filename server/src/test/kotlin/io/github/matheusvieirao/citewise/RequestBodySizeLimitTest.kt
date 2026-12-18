package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.error.ProblemKind
import org.junit.jupiter.api.Test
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

@SpringBootTest(properties = ["citewise.http.max-request-bytes=1024"])
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
@Transactional
@WithMockUser(roles = ["ANALYST"])
class RequestBodySizeLimitTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `request above the configured limit returns an RFC 9457 problem`() {
        val body = """{"documentType":"RESIDENT_NOTICE","text":"${"a".repeat(1_200)}"}"""

        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body),
        ).andExpect(status().isContentTooLarge())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.type").value(ProblemKind.REQUEST_TOO_LARGE.type.toString()))
            .andExpect(jsonPath("$.title").value(ProblemKind.REQUEST_TOO_LARGE.title))
            .andExpect(jsonPath("$.status").value(413))
            .andExpect(jsonPath("$.code").value("REQUEST_TOO_LARGE"))
            .andExpect(jsonPath("$.instance").value("/api/v1/documents"))
    }

    @Test
    fun `request below the limit still reaches the controller`() {
        mockMvc.perform(
            post("/api/v1/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"documentType":"RESIDENT_NOTICE","text":"short"}"""),
        ).andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("COMPLETED"))
    }
}
