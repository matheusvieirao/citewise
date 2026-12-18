package io.github.matheusvieirao.citewise

import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.FindingSeverity
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.review.DocumentFindingEntity
import io.github.matheusvieirao.citewise.review.DocumentFindingRepository
import io.github.matheusvieirao.citewise.review.DocumentReviewEntity
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.review.DocumentReviewService
import io.github.matheusvieirao.citewise.review.SourceDigest
import io.github.matheusvieirao.citewise.rules.AnalysisProfileRepository
import jakarta.persistence.EntityManager
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@SpringBootTest(properties = ["spring.jpa.properties.hibernate.generate_statistics=true"])
@Import(TestcontainersConfiguration::class)
class DocumentListingNPlusOneTest {

    @Autowired
    private lateinit var service: DocumentReviewService

    @Autowired
    private lateinit var reviewRepository: DocumentReviewRepository

    @Autowired
    private lateinit var findingRepository: DocumentFindingRepository

    @Autowired
    private lateinit var profileRepository: AnalysisProfileRepository

    @Autowired
    private lateinit var entityManager: EntityManager

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Test
    @Transactional
    fun `listing five reviews with findings stays within four queries`() {
        val profileId = profileRepository.findAll()
            .first { it.documentType == DocumentType.LEASE_AMENDMENT && it.channel == AnalysisChannel.WEB }
            .id!!
        val reviewIds = (1..5).map { UUID.fromString("00000000-0000-0000-0000-00000000000$it") }
        val reviews = reviewIds.mapIndexed { index, id ->
            val time = Instant.parse("2026-01-0${index + 1}T10:00:00Z")
            DocumentReviewEntity(
                id = id,
                documentType = DocumentType.LEASE_AMENDMENT,
                channel = AnalysisChannel.WEB,
                status = ReviewStatus.COMPLETED,
                sourceSha256 = SourceDigest.sha256Hex("fictional document $index"),
                submittedAt = time,
                completedAt = time,
                analysisProfileId = profileId,
            )
        }
        reviewRepository.saveAll(reviews)
        findingRepository.saveAll(
            reviewIds.flatMap { id ->
                listOf(
                    DocumentFindingEntity(
                        documentId = id,
                        position = 0,
                        ruleCode = "AMOUNT_WORDS_MISMATCH",
                        severity = FindingSeverity.ERROR,
                        startOffset = 10,
                        endOffset = 20,
                        excerpt = "masked excerpt",
                        message = "first finding",
                        suggestions = listOf("first suggestion"),
                    ),
                    DocumentFindingEntity(
                        documentId = id,
                        position = 1,
                        ruleCode = "CITATION_INCOMPLETE",
                        severity = FindingSeverity.WARNING,
                        startOffset = 30,
                        endOffset = 40,
                        excerpt = "second excerpt",
                        message = "second finding",
                        suggestions = listOf("second suggestion", "third suggestion"),
                    ),
                )
            },
        )
        entityManager.flush()
        entityManager.clear()
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        assertTrue(statistics.isStatisticsEnabled)
        statistics.clear()

        val page = service.list(0, 20)

        val queryCount = statistics.prepareStatementCount
        assertTrue(
            queryCount <= 4,
            "Listing 5 documents with their findings must use at most 4 SQL statements, but used $queryCount",
        )
        assertEquals(5, page.totalElements)
        assertEquals(1, page.totalPages)
        assertEquals(reviewIds.reversed(), page.items.map { it.id })
        assertTrue(page.items.all { it.findings.size == 2 })
        assertTrue(page.items.all { it.findings.map { finding -> finding.suggestions } == listOf(
            listOf("first suggestion"),
            listOf("second suggestion", "third suggestion"),
        ) })
        assertTrue(page.items.all { it.severityCounts.error == 1 && it.severityCounts.warning == 1 })
    }
}
