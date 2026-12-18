package io.github.matheusvieirao.citewise

import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@SpringBootTest
@AutoConfigureMockMvc
@Import(UnexpectedErrorHandlingTest.FailingController::class, TestcontainersConfiguration::class)
@WithMockUser(roles = ["ADMIN"])
class UnexpectedErrorHandlingTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `unexpected exception returns a generic problem without its internal message`() {
        mockMvc.perform(get("/api/v1/admin/test/failure"))
            .andExpect(status().isInternalServerError())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.type").value("urn:citewise:problem:internal-error"))
            .andExpect(jsonPath("$.title").value("Internal server error"))
            .andExpect(jsonPath("$.status").value(500))
            .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
            .andExpect(jsonPath("$.instance").value("/api/v1/admin/test/failure"))
            .andExpect(content().string(not(containsString("private-value-should-not-leak"))))
    }

    @RestController
    class FailingController {
        @GetMapping("/api/v1/admin/test/failure")
        fun fail(): String = throw IllegalStateException("private-value-should-not-leak")
    }
}
