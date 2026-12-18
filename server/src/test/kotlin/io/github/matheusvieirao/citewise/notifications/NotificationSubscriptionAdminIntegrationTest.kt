package io.github.matheusvieirao.citewise.notifications

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.batch.BatchTestData
import io.github.matheusvieirao.citewise.contract.RecipientGroupResponse
import io.github.matheusvieirao.citewise.contract.SubscriptionResponse
import io.github.matheusvieirao.citewise.security.adminJwt
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.json.JsonMapper

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
class NotificationSubscriptionAdminIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    @AfterEach
    fun clean() = BatchTestData.clean(jdbcTemplate)

    @Test
    fun `ADMIN manages recipient groups and subscriptions through the admin API`() {
        val group = createGroup("Northwind Compliance", "Compliance@Northwind.Example")
        assertEquals("compliance@northwind.example", group.emailAddress)

        mockMvc.perform(get("/api/v1/admin/recipient-groups").with(adminJwt()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].name").value("Northwind Compliance"))

        mockMvc.perform(
            post("/api/v1/admin/recipient-groups")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(mapOf("name" to "Duplicate", "emailAddress" to "compliance@northwind.example"))),
        ).andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"))

        mockMvc.perform(
            put("/api/v1/admin/recipient-groups/{id}", group.id)
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(mapOf("name" to "Northwind Operations", "emailAddress" to "ops@northwind.example"))),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.name").value("Northwind Operations"))
            .andExpect(jsonPath("$.emailAddress").value("ops@northwind.example"))

        val subscriptionBody = mockMvc.perform(
            post("/api/v1/admin/subscriptions")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    jsonMapper.writeValueAsString(
                        mapOf(
                            "recipientGroupId" to group.id,
                            "ruleCode" to "invalid_tax_id",
                            "trigger" to true,
                            "visible" to false,
                        ),
                    ),
                ),
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.ruleCode").value("INVALID_TAX_ID"))
            .andExpect(jsonPath("$.trigger").value(true))
            .andExpect(jsonPath("$.visible").value(false))
            .andReturn().response.contentAsString
        val subscription = jsonMapper.readValue(subscriptionBody, SubscriptionResponse::class.java)
        assertEquals(group.id, subscription.recipientGroupId)
        assertEquals("Northwind Operations", subscription.recipientGroupName)
        assertEquals("INVALID_TAX_ID", subscription.ruleCode)

        mockMvc.perform(get("/api/v1/admin/subscriptions").with(adminJwt()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].recipientGroupName").value("Northwind Operations"))

        mockMvc.perform(
            post("/api/v1/admin/subscriptions")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    jsonMapper.writeValueAsString(
                        mapOf(
                            "recipientGroupId" to group.id,
                            "ruleCode" to "INVALID_TAX_ID",
                            "trigger" to false,
                            "visible" to false,
                        ),
                    ),
                ),
        ).andExpect(status().isConflict)
            .andExpect(jsonPath("$.code").value("RESOURCE_CONFLICT"))

        mockMvc.perform(
            post("/api/v1/admin/subscriptions")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    jsonMapper.writeValueAsString(
                        mapOf("recipientGroupId" to group.id, "ruleCode" to "NOT_A_RULE", "trigger" to true, "visible" to true),
                    ),
                ),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.errors[0].field").value("ruleCode"))

        mockMvc.perform(
            post("/api/v1/admin/subscriptions")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    jsonMapper.writeValueAsString(
                        mapOf("recipientGroupId" to 999999, "ruleCode" to "INVALID_TAX_ID", "trigger" to true, "visible" to true),
                    ),
                ),
        ).andExpect(status().isNotFound)
            .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))

        mockMvc.perform(
            put("/api/v1/admin/subscriptions/{id}", subscription.id)
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"trigger":false,"visible":true}"""),
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.trigger").value(false))
            .andExpect(jsonPath("$.visible").value(true))

        mockMvc.perform(
            delete("/api/v1/admin/subscriptions/{id}", subscription.id).with(adminJwt()),
        ).andExpect(status().isNoContent)
        mockMvc.perform(get("/api/v1/admin/subscriptions").with(adminJwt()))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(0))
        mockMvc.perform(
            delete("/api/v1/admin/subscriptions/{id}", subscription.id).with(adminJwt()),
        ).andExpect(status().isNotFound)
    }

    @Test
    fun `recipient group input is validated`() {
        mockMvc.perform(
            post("/api/v1/admin/recipient-groups")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"Bad address","emailAddress":"not-an-email"}"""),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.errors[0].field").value("emailAddress"))

        mockMvc.perform(
            post("/api/v1/admin/recipient-groups")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"name":"  ","emailAddress":"ok@northwind.example"}"""),
        ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
    }

    private fun createGroup(name: String, email: String): RecipientGroupResponse {
        val body = mockMvc.perform(
            post("/api/v1/admin/recipient-groups")
                .with(adminJwt())
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(mapOf("name" to name, "emailAddress" to email))),
        ).andExpect(status().isCreated)
            .andReturn().response.contentAsString
        return jsonMapper.readValue(body, RecipientGroupResponse::class.java)
    }
}
