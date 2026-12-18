package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.catalog.ClauseRef
import io.github.matheusvieirao.citewise.catalog.ClauseStatus
import io.github.matheusvieirao.citewise.catalog.DatabaseRuleCatalog
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import java.nio.file.Files
import java.nio.file.Path

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class RuleMatrixTest {

    @Autowired
    private lateinit var profiles: AnalysisProfileProvider

    @Autowired
    private lateinit var registry: RuleRegistry

    @Autowired
    private lateinit var catalog: DatabaseRuleCatalog

    @Test
    fun `database profiles cover every document type and channel and enable every registered rule`() {
        val all = profiles.all()

        assertEquals(DocumentType.entries.size * AnalysisChannel.entries.size, all.size)
        for (type in DocumentType.entries) {
            for (channel in AnalysisChannel.entries) {
                val profile = profiles.find(type, channel)
                assertNotNull(profile)
                assertEquals(
                    registry.all().map { it.code }.toSet(),
                    profile!!.enabledRules.map { it.code }.toSet(),
                )
            }
        }
        assertEquals(RuleCode.entries.toSet(), registry.all().map { it.code }.toSet())
    }

    @Test
    fun `committed rule matrix matches the generated matrix`() {
        val generated = RuleMatrixRenderer.render(profiles, registry).replace("\r\n", "\n").trimEnd() + "\n"
        val root = Path.of(System.getProperty("citewise.project.root"))
        val matrix = root.resolve("docs").resolve("rule-matrix.md")

        if (System.getenv("CITEWISE_UPDATE_RULE_MATRIX") == "true") {
            Files.createDirectories(matrix.parent)
            Files.writeString(matrix, generated)
        } else {
            assertTrue(Files.exists(matrix), "Missing $matrix. Regenerate it with CITEWISE_UPDATE_RULE_MATRIX=true.")
            assertEquals(
                generated,
                Files.readString(matrix).replace("\r\n", "\n"),
                "The committed rule matrix is stale. Regenerate it.",
            )
        }
    }

    @Test
    fun `default rulebook contains active and repealed clauses with valid replacements`() {
        val snapshot = catalog.snapshot()
        val active = snapshot.find(ClauseRef(12, 3, "II"))
        assertNotNull(active)
        assertEquals(ClauseStatus.ACTIVE, active!!.status)

        val repealed = snapshot.find(ClauseRef(13, 2, "IV"))
        assertNotNull(repealed)
        assertEquals(ClauseStatus.REPEALED, repealed!!.status)
        assertNotNull(repealed.replacedBy)
        assertNotNull(snapshot.find(repealed.replacedBy!!))
        assertTrue(snapshot.allClauses().any { it.status == ClauseStatus.ACTIVE })
    }
}
