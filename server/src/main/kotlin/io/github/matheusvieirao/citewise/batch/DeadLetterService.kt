package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.contract.DeadLetterResponse
import io.github.matheusvieirao.citewise.contract.DeadLetterStatus
import io.github.matheusvieirao.citewise.contract.PageResponse
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.error.AdminValidationException
import io.github.matheusvieirao.citewise.error.FieldViolation
import io.github.matheusvieirao.citewise.error.ResourceConflictException
import io.github.matheusvieirao.citewise.error.ResourceNotFoundException
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant

@Service
class DeadLetterService(
    private val deadLetters: DeadLetterRepository,
    private val jobs: DocumentJobRepository,
    private val reviews: DocumentReviewRepository,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(DeadLetterService::class.java)

    @Transactional(readOnly = true)
    fun list(page: Int, size: Int): PageResponse<DeadLetterResponse> {
        require(page >= 0) { "page must be greater than or equal to zero" }
        require(size in 1..MAX_PAGE_SIZE) { "size must be between 1 and $MAX_PAGE_SIZE" }
        val result = deadLetters.findAll(
            PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))),
        )
        return PageResponse(
            items = result.content.map { it.toResponse() },
            page = result.number,
            size = result.size,
            totalElements = result.totalElements,
            totalPages = result.totalPages,
        )
    }

    @Transactional
    fun reprocess(id: Long): DeadLetterResponse =
        reprocessOne(id, clock.instant()).toResponse()

    @Transactional
    fun reprocessMany(ids: List<Long>): List<DeadLetterResponse> {
        if (ids.isEmpty() || ids.size > MAX_BULK_SIZE || ids.any { it <= 0 }) {
            throw AdminValidationException(
                listOf(FieldViolation("ids", "ids must contain between 1 and $MAX_BULK_SIZE positive dead letter ids.")),
            )
        }
        val now = clock.instant()
        return ids.distinct().map { reprocessOne(it, now).toResponse() }
    }

    @Transactional
    fun discard(id: Long, reason: String): DeadLetterResponse {
        val cleanedReason = reason.trim()
        if (cleanedReason.isEmpty() || cleanedReason.length > MAX_REASON_LENGTH) {
            throw AdminValidationException(
                listOf(
                    FieldViolation(
                        "reason",
                        "reason must contain between 1 and $MAX_REASON_LENGTH characters.",
                    ),
                ),
            )
        }
        val now = clock.instant()
        val letter = deadLetters.findByIdForUpdate(id)
            ?: throw ResourceNotFoundException("Dead letter $id was not found.")
        if (letter.status != DeadLetterStatus.OPEN) {
            throw ResourceConflictException("Dead letter $id is not OPEN.")
        }
        val job = jobs.findByDocumentIdForUpdate(letter.documentId)
            ?: throw ResourceConflictException("Dead letter $id has no job to discard.")
        val review = reviews.findById(letter.documentId)
            .orElseThrow { ResourceConflictException("Dead letter $id has no document.") }

        job.status = JobStatus.DISCARDED
        job.updatedAt = now
        job.finishedAt = now
        review.status = ReviewStatus.FAILED
        review.sourceCiphertext = null
        review.sourceExpiresAt = null
        letter.status = DeadLetterStatus.DISCARDED
        letter.resolvedAt = now
        letter.discardReason = cleanedReason
        log.info("dead_letter_discarded deadLetterId={} jobId={}", id, job.id)
        return letter.toResponse()
    }

    private fun reprocessOne(id: Long, now: Instant): DeadLetterEntity {
        val letter = deadLetters.findByIdForUpdate(id)
            ?: throw ResourceNotFoundException("Dead letter $id was not found.")
        if (letter.status != DeadLetterStatus.OPEN) {
            throw ResourceConflictException("Dead letter $id is not OPEN.")
        }
        val job = jobs.findByDocumentIdForUpdate(letter.documentId)
            ?: throw ResourceConflictException("Dead letter $id has no job to reprocess.")
        if (job.status != JobStatus.DEAD_LETTERED) {
            throw ResourceConflictException("Dead letter $id does not point to a dead-lettered job.")
        }
        val review = reviews.findById(letter.documentId)
            .orElseThrow { ResourceConflictException("Dead letter $id has no document.") }
        val expiresAt = review.sourceExpiresAt
        if (review.sourceCiphertext == null || expiresAt == null || !expiresAt.isAfter(now)) {
            throw ResourceConflictException("The encrypted source for dead letter $id is no longer available.")
        }

        job.status = JobStatus.PENDING
        job.attempts = 0
        job.availableAt = now
        job.updatedAt = now
        job.finishedAt = null
        job.lastErrorClass = null
        job.lastErrorMessage = null
        review.status = ReviewStatus.RECEIVED
        review.completedAt = null
        letter.status = DeadLetterStatus.REPROCESSED
        letter.resolvedAt = now
        log.info("dead_letter_reprocessed deadLetterId={} jobId={}", id, job.id)
        return letter
    }

    private fun DeadLetterEntity.toResponse(): DeadLetterResponse = DeadLetterResponse(
        id = requireNotNull(id),
        documentId = documentId,
        attempts = attempts,
        errorClass = errorClass,
        errorMessage = errorMessage,
        createdAt = createdAt,
        status = status,
        resolvedAt = resolvedAt,
        discardReason = discardReason,
    )

    companion object {
        const val MAX_PAGE_SIZE = 100
        const val MAX_BULK_SIZE = 100
        const val MAX_REASON_LENGTH = 500
    }
}
