package io.github.matheusvieirao.citewise

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class FlywaySchemaIntegrationTest {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `Flyway applied all migrations and seeded the reference data`() {
        val versions = jdbcTemplate.queryForList(
            "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank",
            String::class.java,
        )

        assertEquals(listOf("1", "2", "3", "4", "5"), versions)
        assertEquals(24L, jdbcTemplate.queryForObject("SELECT count(*) FROM nhr_clauses", Long::class.java))
        assertEquals(5L, jdbcTemplate.queryForObject("SELECT count(*) FROM nhr_clauses WHERE status = 'REPEALED'", Long::class.java))
        assertEquals(6L, jdbcTemplate.queryForObject("SELECT count(*) FROM analysis_profiles", Long::class.java))
        assertEquals(48L, jdbcTemplate.queryForObject("SELECT count(*) FROM analysis_profile_rules", Long::class.java))
        for (table in listOf("recipient_groups", "notification_subscriptions", "notification_outbox")) {
            assertEquals(
                1L,
                jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM information_schema.tables WHERE table_schema = current_schema() AND table_name = ?",
                    Long::class.java,
                    table,
                ),
            )
        }
        for (column in listOf("resolution", "resolved_at", "resolved_by", "applied_suggestion")) {
            assertEquals(
                1L,
                jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM information_schema.columns " +
                        "WHERE table_schema = current_schema() AND table_name = 'document_findings' AND column_name = ?",
                    Long::class.java,
                    column,
                ),
            )
        }
    }

    @Test
    fun `migration indexes backing actual queries exist`() {
        val indexes = jdbcTemplate.queryForList(
            "SELECT indexname FROM pg_indexes WHERE schemaname = 'public'",
            String::class.java,
        )

        assertTrue("idx_document_reviews_history" in indexes)
        assertTrue("idx_document_reviews_source_expiry" in indexes)
        assertTrue("idx_document_reviews_batch_reconciliation" in indexes)
        assertTrue("idx_document_jobs_due" in indexes)
        assertTrue("idx_dead_letters_history" in indexes)
        assertTrue("idx_notification_outbox_due" in indexes)
        assertTrue("idx_nhr_clauses_replaced_by" in indexes)
        assertTrue("uq_document_findings_order" in indexes)
    }
}
