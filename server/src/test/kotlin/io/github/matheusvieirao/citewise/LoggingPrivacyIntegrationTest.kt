package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.http.CorrelationIdFilter
import io.github.matheusvieirao.citewise.rules.Fixtures
import io.github.matheusvieirao.citewise.security.analystJwt
import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
@Transactional
@ExtendWith(OutputCaptureExtension::class)
class LoggingPrivacyIntegrationTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManager: EntityManager

    @Test
    fun `a submitted tax id and person name appear in neither structured logs nor any persisted column`(
        output: CapturedOutput,
    ) {
        val taxId = "529.982.247-24"
        val personName = "Zephyrine Marigold"
        val correlationId = "privacy-check-20261218"
        val type = DocumentType.LEASE_AMENDMENT
        val text = Fixtures.cleanText(type)
            .replace("Tenant: Jordan Example", "Tenant: $personName")
            .replace(
                "This fictional amendment is governed by NHR Art. 12, §3, item II.",
                "The tenant filing cites CPF $taxId and NHR Art. 12, §3, item II.",
            )
        val request = Fixtures.cleanRequest(type).copy(text = text)

        val body = mockMvc.perform(
            post("/api/v1/documents")
                .with(analystJwt())
                .header(CorrelationIdFilter.HEADER, correlationId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(request)),
        ).andExpect(status().isCreated)
            .andExpect(header().string(CorrelationIdFilter.HEADER, correlationId))
            .andReturn().response.contentAsString
        val review = jsonMapper.readValue(body, DocumentReviewResponse::class.java)
        assertTrue(review.findings.any { it.code == "INVALID_TAX_ID" })
        entityManager.flush()

        assertFalse(output.all.contains(taxId), "The raw tax id leaked into captured logs")
        assertFalse(output.all.contains(personName), "The raw person name leaked into captured logs")
        assertNoColumnContains(taxId, "tax id")
        assertNoColumnContains(personName, "person name")

        val structuredEvents = output.all.lineSequence()
            .mapNotNull { line -> parseJsonLine(line) }
            .filter { it[CorrelationIdFilter.MDC_KEY] == correlationId }
            .toList()
        assertTrue(
            structuredEvents.isNotEmpty(),
            "Expected structured JSON logs carrying correlationId=$correlationId",
        )
        assertTrue(
            structuredEvents.any { (it["message"] as? String)?.contains("http_request_completed") == true },
        )
        assertTrue(
            structuredEvents.any { (it["message"] as? String)?.contains("path=/api/v1/documents") == true },
        )
    }

    private fun assertNoColumnContains(value: String, label: String) {
        val tableNames = jdbcTemplate.queryForList(
            "SELECT tablename FROM pg_tables WHERE schemaname = current_schema()",
            String::class.java,
        ).filterNotNull()
        assertTrue("document_reviews" in tableNames)
        assertTrue("document_findings" in tableNames)
        for (table in tableNames) {
            val quotedTable = "\"${table.replace("\"", "\"\"")}\""
            val occurrences = jdbcTemplate.queryForObject(
                """
                SELECT count(*)
                FROM $quotedTable AS row_value
                WHERE row_to_json(row_value)::text LIKE ? OR row_to_json(row_value)::text LIKE ?
                """.trimIndent(),
                Long::class.java,
                "%$value%",
                "%$value%",
            ) ?: -1L
            assertEquals(0L, occurrences, "The raw $label leaked into database table $table")
        }
    }

    private fun parseJsonLine(line: String): Map<*, *>? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            jsonMapper.readValue(trimmed, Map::class.java) as Map<*, *>
        }.getOrNull()
    }
}
