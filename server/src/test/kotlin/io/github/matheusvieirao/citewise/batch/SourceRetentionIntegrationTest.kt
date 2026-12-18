package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class SourceRetentionIntegrationTest {

    @Autowired
    private lateinit var retention: SourceRetentionService

    @Autowired
    private lateinit var submissionService: BatchSubmissionService

    @Autowired
    private lateinit var reviews: DocumentReviewRepository

    @Autowired
    private lateinit var clock: Clock

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    @AfterEach
    fun clean() = BatchTestData.clean(jdbcTemplate)

    @Test
    fun `purge clears only expired encrypted sources`() {
        val now = clock.instant()
        val request = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)
        val expired = submissionService.submit("citewise-batch", "expired-key", request).response.id
        val live = submissionService.submit("citewise-batch", "live-key", request).response.id
        val expiredReview = reviews.findById(expired).orElseThrow()
        expiredReview.sourceExpiresAt = now.minusSeconds(1)
        reviews.saveAndFlush(expiredReview)

        val purged = retention.purgeExpired(now)

        assertEquals(1, purged)
        val wiped = reviews.findById(expired).orElseThrow()
        assertNull(wiped.sourceCiphertext)
        assertNull(wiped.sourceExpiresAt)
        val stillHeld = reviews.findById(live).orElseThrow()
        assertNotNull(stillHeld.sourceCiphertext)
        assertNotNull(stillHeld.sourceExpiresAt)
        assertEquals(0, retention.purgeExpired(now))
    }
}
