package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class BatchIdempotencyConcurrencyTest {

    @Autowired
    private lateinit var submissionService: BatchSubmissionService

    @Autowired
    private lateinit var reviews: DocumentReviewRepository

    @Autowired
    private lateinit var jobs: DocumentJobRepository

    @Autowired
    private lateinit var submissions: BatchSubmissionRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    @AfterEach
    fun clean() = BatchTestData.clean(jdbcTemplate)

    @Test
    fun `concurrent submissions with the same key create exactly one document and one job`() {
        val request = Fixtures.cleanRequest(DocumentType.LEASE_AMENDMENT)
        val threads = 4
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(threads)
        val results = mutableListOf<BatchSubmissionResult>()
        try {
            val futures = (1..threads).map {
                executor.submit<BatchSubmissionResult> {
                    start.await()
                    submissionService.submit("citewise-batch", "same-key-race", request)
                }
            }
            start.countDown()
            for (future in futures) results += future.get(30, TimeUnit.SECONDS)
        } finally {
            executor.shutdownNow()
        }

        val responses = results.map { it.response }
        assertEquals(1, responses.map { it.id }.distinct().size)
        assertEquals(1, results.count { !it.replayed })
        assertEquals(threads - 1, results.count { it.replayed })
        assertEquals(1L, reviews.count())
        assertEquals(1L, jobs.count())
        assertEquals(1L, submissions.count())
    }
}
