package io.github.matheusvieirao.citewise.review

import io.github.matheusvieirao.citewise.contract.FindingResolution
import io.github.matheusvieirao.citewise.contract.FindingResponse
import io.github.matheusvieirao.citewise.error.AdminValidationException
import io.github.matheusvieirao.citewise.error.FieldViolation
import io.github.matheusvieirao.citewise.error.ResourceConflictException
import io.github.matheusvieirao.citewise.error.ResourceNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.UUID

@Service
class DocumentFindingResolutionService(
    private val findings: DocumentFindingRepository,
    private val clock: Clock,
) {
    @Transactional
    fun ignore(documentId: UUID, findingId: Long, resolvedBy: String): FindingResponse {
        val finding = lockedFinding(documentId, findingId)
        if (finding.resolution == FindingResolution.IGNORED) return findingResponse(finding)
        if (finding.resolution != FindingResolution.OPEN) {
            throw ResourceConflictException("Finding $findingId was already resolved as ${finding.resolution}.")
        }
        finding.resolution = FindingResolution.IGNORED
        finding.resolvedAt = clock.instant()
        finding.resolvedBy = resolvedBy
        finding.appliedSuggestion = null
        findings.saveAndFlush(finding)
        return findingResponse(finding)
    }

    @Transactional
    fun applySuggestion(
        documentId: UUID,
        findingId: Long,
        suggestionIndex: Int,
        resolvedBy: String,
    ): FindingResponse {
        val finding = lockedFinding(documentId, findingId)
        val suggestion = finding.suggestions.getOrNull(suggestionIndex)
            ?: throw AdminValidationException(
                listOf(
                    FieldViolation(
                        "suggestionIndex",
                        "suggestionIndex does not identify a suggestion for finding $findingId.",
                    ),
                ),
            )
        if (finding.resolution == FindingResolution.APPLIED && finding.appliedSuggestion == suggestion) {
            return findingResponse(finding)
        }
        if (finding.resolution != FindingResolution.OPEN) {
            throw ResourceConflictException("Finding $findingId was already resolved as ${finding.resolution}.")
        }
        finding.resolution = FindingResolution.APPLIED
        finding.resolvedAt = clock.instant()
        finding.resolvedBy = resolvedBy
        finding.appliedSuggestion = suggestion
        findings.saveAndFlush(finding)
        return findingResponse(finding)
    }

    private fun lockedFinding(documentId: UUID, findingId: Long): DocumentFindingEntity =
        findings.findByIdAndDocumentId(findingId, documentId)
            ?: throw ResourceNotFoundException("Finding $findingId was not found in document $documentId.")
}
