package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.review.DocumentFindingRepository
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
import java.time.Clock
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest
@Import(TestcontainersConfiguration::class)
class DocumentJobWorkerConcurrencyTest {

    @Autowired
    private lateinit var worker: DocumentJobWorker

    @Autowired
    private lateinit var submissionService: BatchSubmissionService

    @Autowired
    private lateinit var jobs: DocumentJobRepository

    @Autowired
    private lateinit var reviews: DocumentReviewRepository

    @Autowired
    private lateinit var findings: DocumentFindingRepository

    @Autowired
    private lateinit var clock: Clock

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    @AfterEach
    fun clean() = BatchTestData.clean(jdbcTemplate)

    @Test
    fun `concurrent workers select with SKIP LOCKED and process every job exactly once`() {
        val base = Fixtures.cleanRequest(DocumentType.RESIDENT_NOTICE)
        val request = base.copy(
            text = base.text.replace("NHR Art. 30, §1.", "NHR Art. 30, §1. See §3, item II."),
        )
        val ids = (1..12).map { index ->
            submissionService.submit("citewise-batch", "concurrent-key-$index", request).response.id
        }
        val now = clock.instant().plusSeconds(5)
        val workerCount = 6
        val start = CountDownLatch(1)
        val processedIds = Collections.synchronizedList(mutableListOf<UUID>())
        val executor = Executors.newFixedThreadPool(workerCount)
        try {
            val futures = (1..workerCount).map {
                executor.submit {
                    start.await()
                    while (true) {
                        val outcome = worker.processNextDue(now) ?: break
                        assertEquals(JobOutcome.SUCCEEDED, outcome.outcome)
                        processedIds.add(outcome.documentId)
                    }
                }
            }
            start.countDown()
            futures.forEach { it.get(30, TimeUnit.SECONDS) }
        } finally {
            executor.shutdownNow()
        }

        assertEquals(ids.size, processedIds.size, "A job was processed more than once or not at all")
        assertEquals(ids.toSet(), processedIds.toSet())
        for (id in ids) {
            val job = jobs.findByDocumentId(id)!!
            assertEquals(JobStatus.SUCCEEDED, job.status)
            assertEquals(1, job.attempts, "Document $id was claimed more than once")
            assertEquals(ReviewStatus.COMPLETED, reviews.findById(id).orElseThrow().status)
            assertEquals(listOf("CITATION_INCOMPLETE"), findings.findAllByDocumentIdOrderByPositionAsc(id).map { it.ruleCode })
        }
    }
}
