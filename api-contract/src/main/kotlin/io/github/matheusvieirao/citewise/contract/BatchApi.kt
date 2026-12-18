package io.github.matheusvieirao.citewise.contract

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import java.time.Instant
import java.util.UUID

enum class DeadLetterStatus {
    OPEN,
    REPROCESSED,
    DISCARDED,
}

data class DeadLetterResponse(
    val id: Long,
    val documentId: UUID,
    val attempts: Int,
    val errorClass: String,
    val errorMessage: String,
    val createdAt: Instant,
    val status: DeadLetterStatus,
    val resolvedAt: Instant? = null,
    val discardReason: String? = null,
)

data class ReprocessDeadLettersRequest(
    @field:NotEmpty(message = "ids must contain at least one dead letter")
    @field:Size(max = 100, message = "ids must contain at most 100 dead letters")
    val ids: List<@Positive(message = "each dead letter id must be positive") Long>,
)

data class DiscardDeadLetterRequest(
    @field:NotBlank(message = "reason must not be blank")
    @field:Size(max = 500, message = "reason must contain at most 500 characters")
    val reason: String,
)
