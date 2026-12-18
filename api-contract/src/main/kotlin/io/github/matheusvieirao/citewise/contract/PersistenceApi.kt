package io.github.matheusvieirao.citewise.contract

import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size

data class PageResponse<T>(
    val items: List<T>,
    val page: Int,
    val size: Int,
    val totalElements: Long,
    val totalPages: Int,
)

enum class RulebookStatus {
    ACTIVE,
    REPEALED,
}

data class EnabledRuleResponse(
    val code: String,
    val severityOverride: FindingSeverity? = null,
)

data class AnalysisProfileResponse(
    val id: Long,
    val name: String,
    val documentType: DocumentType,
    val channel: AnalysisChannel,
    val enabledRules: List<EnabledRuleResponse>,
)

data class EnabledRuleUpdate(
    @field:NotBlank(message = "code must not be blank")
    val code: String,
    val severityOverride: FindingSeverity? = null,
)

data class UpdateAnalysisProfileRequest(
    val enabledRules: List<@Valid EnabledRuleUpdate>,
)

data class NhrClauseRefDto(
    @field:Min(value = 1, message = "article must be at least 1")
    val article: Int,
    @field:Min(value = 1, message = "paragraph must be at least 1")
    val paragraph: Int? = null,
    @field:Size(max = 8, message = "item must contain at most 8 characters")
    @field:Pattern(regexp = "[IVXLCDMivxlcdm]+|[0-9]+", message = "item must be a Roman numeral or a number")
    val item: String? = null,
)

data class NhrClauseResponse(
    val id: Long,
    val article: Int,
    val paragraph: Int? = null,
    val item: String? = null,
    val status: RulebookStatus,
    val replacedBy: NhrClauseRefDto? = null,
)

data class CreateNhrClauseRequest(
    @field:Min(value = 1, message = "article must be at least 1")
    val article: Int,
    @field:Min(value = 1, message = "paragraph must be at least 1")
    val paragraph: Int? = null,
    @field:Size(max = 8, message = "item must contain at most 8 characters")
    @field:Pattern(regexp = "[IVXLCDMivxlcdm]+|[0-9]+", message = "item must be a Roman numeral or a number")
    val item: String? = null,
    val status: RulebookStatus,
    @field:Valid
    val replacedBy: NhrClauseRefDto? = null,
)

data class UpdateNhrClauseRequest(
    val status: RulebookStatus,
    @field:Valid
    val replacedBy: NhrClauseRefDto? = null,
)
