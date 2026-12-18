package io.github.matheusvieirao.citewise.contract

import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import jakarta.validation.constraints.Min
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

enum class DocumentType {
    LEASE_AMENDMENT,
    EXPENSE_REPORT,
    RESIDENT_NOTICE,
}

enum class FindingSeverity {
    ERROR,
    WARNING,
    INFO,
}

enum class AnalysisChannel {
    WEB,
    BATCH,
}

enum class ReviewStatus {
    RECEIVED,
    PROCESSING,
    COMPLETED,
    FAILED,
}

enum class FindingResolution {
    OPEN,
    IGNORED,
    APPLIED,
}

data class ReportingPeriod(
    val start: LocalDate,
    val end: LocalDate,
)

data class DocumentMetadata(
    @field:Size(max = 200, message = "propertyName must contain at most 200 characters")
    val propertyName: String? = null,
    @field:Valid
    val reportingPeriod: ReportingPeriod? = null,
)

data class DocumentSubmissionRequest(
    val documentType: DocumentType,
    @field:NotBlank(message = "text must not be blank")
    @field:Size(max = 200_000, message = "text must contain at most 200000 characters")
    val text: String,
    @field:Valid
    val metadata: DocumentMetadata? = null,
)

data class FindingResponse(
    val id: Long,
    val code: String,
    val severity: FindingSeverity,
    val start: Int,
    val end: Int,
    val excerpt: String,
    val message: String,
    val suggestions: List<String> = emptyList(),
    val resolution: FindingResolution = FindingResolution.OPEN,
    val resolvedAt: Instant? = null,
    val resolvedBy: String? = null,
    val appliedSuggestion: String? = null,
)

data class ApplySuggestionRequest(
    @field:Min(value = 0, message = "suggestionIndex must be zero or greater")
    val suggestionIndex: Int,
)

data class SeverityCounts(
    val error: Int,
    val warning: Int,
    val info: Int,
)

data class DocumentReviewResponse(
    val id: UUID,
    val documentType: DocumentType,
    val status: ReviewStatus,
    val submittedAt: Instant,
    val completedAt: Instant? = null,
    val findings: List<FindingResponse> = emptyList(),
    val severityCounts: SeverityCounts = SeverityCounts(error = 0, warning = 0, info = 0),
)
