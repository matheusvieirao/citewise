package io.github.matheusvieirao.citewise.review

import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.FindingResponse
import io.github.matheusvieirao.citewise.contract.FindingSeverity
import io.github.matheusvieirao.citewise.contract.SeverityCounts
import io.github.matheusvieirao.citewise.rules.Finding
import java.util.UUID

internal fun findingEntities(documentId: UUID, findings: List<Finding>): List<DocumentFindingEntity> =
    findings.mapIndexed { position, finding ->
        DocumentFindingEntity(
            documentId = documentId,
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

internal fun documentReviewResponse(
    review: DocumentReviewEntity,
    findings: List<DocumentFindingEntity>,
): DocumentReviewResponse = DocumentReviewResponse(
    id = review.id,
    documentType = review.documentType,
    status = review.status,
    submittedAt = review.submittedAt,
    completedAt = review.completedAt,
    findings = findings.sortedBy { it.position }.map { findingResponse(it) },
    severityCounts = SeverityCounts(
        error = findings.count { it.severity == FindingSeverity.ERROR },
        warning = findings.count { it.severity == FindingSeverity.WARNING },
        info = findings.count { it.severity == FindingSeverity.INFO },
    ),
)

internal fun findingResponse(finding: DocumentFindingEntity): FindingResponse =
    FindingResponse(
        id = requireNotNull(finding.id) { "Finding must be persisted before it is mapped" },
        code = finding.ruleCode,
        severity = finding.severity,
        start = finding.startOffset,
        end = finding.endOffset,
        excerpt = finding.excerpt,
        message = finding.message,
        suggestions = finding.suggestions,
        resolution = finding.resolution,
        resolvedAt = finding.resolvedAt,
        resolvedBy = finding.resolvedBy,
        appliedSuggestion = finding.appliedSuggestion,
    )
