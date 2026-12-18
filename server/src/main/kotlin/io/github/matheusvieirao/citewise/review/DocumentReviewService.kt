package io.github.matheusvieirao.citewise.review

import io.github.matheusvieirao.citewise.catalog.RuleCatalog
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.FindingResponse
import io.github.matheusvieirao.citewise.contract.FindingSeverity
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.contract.SeverityCounts
import io.github.matheusvieirao.citewise.rules.AnalysisEngine
import io.github.matheusvieirao.citewise.rules.AnalysisProfileProvider
import io.github.matheusvieirao.citewise.rules.parser.DocumentParser
import java.time.Clock
import java.util.UUID

class DocumentReviewService(
    private val parser: DocumentParser,
    private val profiles: AnalysisProfileProvider,
    private val engine: AnalysisEngine,
    private val catalog: RuleCatalog,
    private val clock: Clock,
) {
    /**
     * Synchronous WEB review for Stage 2. Nothing is persisted; Stage 3 adds
     * persistence and profile administration behind this same use case.
     */
    fun review(request: DocumentSubmissionRequest): DocumentReviewResponse {
        val now = clock.instant()
        val document = parser.parse(request)
        val profile = profiles.require(request.documentType, AnalysisChannel.WEB)
        val findings = engine.analyze(document, profile, catalog)
        val responses = findings.map {
            FindingResponse(
                code = it.code.name,
                severity = it.severity,
                start = it.start,
                end = it.end,
                excerpt = it.excerpt,
                message = it.message,
                suggestions = it.suggestions,
            )
        }
        return DocumentReviewResponse(
            id = UUID.randomUUID(),
            documentType = request.documentType,
            status = ReviewStatus.COMPLETED,
            submittedAt = now,
            completedAt = now,
            findings = responses,
            severityCounts = SeverityCounts(
                error = findings.count { it.severity == FindingSeverity.ERROR },
                warning = findings.count { it.severity == FindingSeverity.WARNING },
                info = findings.count { it.severity == FindingSeverity.INFO },
            ),
        )
    }
}
