package io.github.matheusvieirao.citewise.review

import io.github.matheusvieirao.citewise.catalog.DatabaseRuleCatalog
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.FindingResponse
import io.github.matheusvieirao.citewise.contract.FindingSeverity
import io.github.matheusvieirao.citewise.contract.PageResponse
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.contract.SeverityCounts
import io.github.matheusvieirao.citewise.error.ResourceNotFoundException
import io.github.matheusvieirao.citewise.rules.AnalysisEngine
import io.github.matheusvieirao.citewise.rules.AnalysisProfileProvider
import io.github.matheusvieirao.citewise.rules.parser.DocumentParser
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

@Service
class DocumentReviewService(
    private val parser: DocumentParser,
    private val profiles: AnalysisProfileProvider,
    private val engine: AnalysisEngine,
    private val catalog: DatabaseRuleCatalog,
    private val clock: Clock,
    private val documentReviews: DocumentReviewRepository,
    private val documentFindings: DocumentFindingRepository,
) {
    @Transactional
    fun review(request: DocumentSubmissionRequest): DocumentReviewResponse {
        val now = clock.instant()
        val id = UUID.randomUUID()
        val document = parser.parse(request)
        val profile = profiles.require(request.documentType, AnalysisChannel.WEB)
        val findings = engine.analyze(document, profile, catalog.snapshot())
        val responses = findings.mapIndexed { position, finding ->
            DocumentFindingEntity(
                documentId = id,
                position = position,
                ruleCode = finding.code.name,
                severity = finding.severity,
                startOffset = finding.start,
                endOffset = finding.end,
                excerpt = finding.excerpt,
                message = finding.message,
                suggestions = finding.suggestions,
            )
        }
        val review = DocumentReviewEntity(
            id = id,
            documentType = request.documentType,
            channel = AnalysisChannel.WEB,
            status = ReviewStatus.COMPLETED,
            sourceSha256 = SourceDigest.sha256Hex(request.text),
            propertyName = request.metadata?.propertyName?.takeIf { it.isNotBlank() },
            reportingPeriodStart = request.metadata?.reportingPeriod?.start,
            reportingPeriodEnd = request.metadata?.reportingPeriod?.end,
            submittedAt = now,
            completedAt = now,
            analysisProfileId = requireNotNull(profile.id) { "Analysis profile must be loaded from the database" },
        )
        documentReviews.save(review)
        documentFindings.saveAll(responses)
        return toResponse(review, responses)
    }

    @Transactional(readOnly = true)
    fun findById(id: UUID): DocumentReviewResponse {
        val review = documentReviews.findById(id)
            .orElseThrow { ResourceNotFoundException("Document $id was not found.") }
        val findings = documentFindings.findAllByDocumentIdOrderByPositionAsc(id)
        return toResponse(review, findings)
    }

    /**
     * Stage 3 starts with the straightforward Spring Data page plus a findings
     * lookup per document. The N+1 test exposes the extra queries; the next
     * commit changes this to a bounded-query page flow.
     */
    @Transactional(readOnly = true)
    fun list(page: Int, size: Int): PageResponse<DocumentReviewResponse> {
        require(page >= 0) { "page must be greater than or equal to zero" }
        require(size in 1..MAX_PAGE_SIZE) { "size must be between 1 and $MAX_PAGE_SIZE" }
        val pageable = PageRequest.of(
            page,
            size,
            Sort.by(Sort.Order.desc("submittedAt"), Sort.Order.desc("id")),
        )
        val result = documentReviews.findAll(pageable)
        val items = result.content.map { review ->
            val findings = documentFindings.findAllByDocumentIdOrderByPositionAsc(review.id)
            toResponse(review, findings)
        }
        return PageResponse(
            items = items,
            page = result.number,
            size = result.size,
            totalElements = result.totalElements,
            totalPages = result.totalPages,
        )
    }

    private fun toResponse(
        review: DocumentReviewEntity,
        findings: List<DocumentFindingEntity>,
    ): DocumentReviewResponse = DocumentReviewResponse(
        id = review.id,
        documentType = review.documentType,
        status = review.status,
        submittedAt = review.submittedAt,
        completedAt = review.completedAt,
        findings = findings.sortedBy { it.position }.map { finding ->
            FindingResponse(
                code = finding.ruleCode,
                severity = finding.severity,
                start = finding.startOffset,
                end = finding.endOffset,
                excerpt = finding.excerpt,
                message = finding.message,
                suggestions = finding.suggestions,
            )
        },
        severityCounts = SeverityCounts(
            error = findings.count { it.severity == FindingSeverity.ERROR },
            warning = findings.count { it.severity == FindingSeverity.WARNING },
            info = findings.count { it.severity == FindingSeverity.INFO },
        ),
    )

    companion object {
        const val MAX_PAGE_SIZE = 100
    }
}
