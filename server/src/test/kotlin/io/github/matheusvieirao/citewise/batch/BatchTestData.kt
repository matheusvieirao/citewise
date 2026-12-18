package io.github.matheusvieirao.citewise.batch

import org.springframework.jdbc.core.JdbcTemplate

object BatchTestData {
    private val TABLES_IN_DELETE_ORDER = listOf(
        "notification_outbox",
        "notification_subscriptions",
        "recipient_groups",
        "reconciliation_actions",
        "reconciliation_runs",
        "dead_letters",
        "document_jobs",
        "batch_submissions",
        "document_findings",
        "document_reviews",
    )

    /** Non-transactional worker tests commit data; this restores a clean slate between them. */
    fun clean(jdbcTemplate: JdbcTemplate) {
        TABLES_IN_DELETE_ORDER.forEach { jdbcTemplate.update("DELETE FROM $it") }
    }

    fun tablesContaining(jdbcTemplate: JdbcTemplate, value: String): List<String> {
        val tables = jdbcTemplate.queryForList(
            "SELECT tablename FROM pg_tables WHERE schemaname = current_schema()",
            String::class.java,
        ).filterNotNull()
        return tables.filter { table ->
            val quoted = "\"${table.replace("\"", "\"\"")}\""
            val count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM $quoted AS row_value WHERE row_to_json(row_value)::text LIKE ?",
                Long::class.java,
                "%$value%",
            ) ?: 0L
            count > 0
        }
    }
}
