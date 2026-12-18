package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.config.BatchProperties
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentReviewResponse
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.error.AdminValidationException
import io.github.matheusvieirao.citewise.error.FieldViolation
import io.github.matheusvieirao.citewise.error.ResourceConflictException
import io.github.matheusvieirao.citewise.error.ResourceNotFoundException
import io.github.matheusvieirao.citewise.review.DocumentFindingRepository
import io.github.matheusvieirao.citewise.review.DocumentReviewEntity
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.review.SourceDigest
import io.github.matheusvieirao.citewise.review.documentReviewResponse
import io.github.matheusvieirao.citewise.rules.AnalysisProfileProvider
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import tools.jackson.databind.json.JsonMapper
import java.time.Clock
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

data class BatchSubmissionResult(
    val response: DocumentReviewResponse,
    val replayed: Boolean,
)

@Service
class BatchSubmissionService(
    private val jdbcTemplate: JdbcTemplate,
    private val jsonMapper: JsonMapper,
    private val profiles: AnalysisProfileProvider,
    private val cipher: SourceTextCipher,
    private val properties: BatchProperties,
    private val documentReviews: DocumentReviewRepository,
    private val documentFindings: DocumentFindingRepository,
    private val documentJobs: DocumentJobRepository,
    private val submissions: BatchSubmissionRepository,
    private val clock: Clock,
) {

    /**
     * Reserves the client's idempotency key with an INSERT ... ON CONFLICT DO
     * NOTHING before writing anything else. The deferred idempotency FK is
     * checked at commit; a competing transaction waits, then observes the row.
     */
    @Transactional
    fun submit(
        clientId: String,
        idempotencyKey: String,
        request: DocumentSubmissionRequest,
    ): BatchSubmissionResult {
        val key = normalizeKey(idempotencyKey)
        val fingerprint = SourceDigest.sha256Hex(jsonMapper.writeValueAsString(request))
        val now = clock.instant()
        val documentId = UUID.randomUUID()
        val claimed = jdbcTemplate.update(
            """
            INSERT INTO batch_submissions (client_id, idempotency_key, request_sha256, document_id, created_at)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (client_id, idempotency_key) DO NOTHING
            """.trimIndent(),
            clientId,
            key,
            fingerprint,
            documentId,
            OffsetDateTime.ofInstant(now, ZoneOffset.UTC),
        )
        if (claimed == 0) {
            val existing = submissions.findByClientIdAndIdempotencyKey(clientId, key)
                ?: error("The idempotency claim disappeared for $clientId")
            if (existing.requestSha256 != fingerprint) {
                throw ResourceConflictException("Idempotency-Key was already used with a different request.")
            }
            val review = documentReviews.findById(existing.documentId)
                .orElseThrow { IllegalStateException("Idempotent submission has no document ${existing.documentId}") }
            val findings = documentFindings.findAllByDocumentIdOrderByPositionAsc(existing.documentId)
            return BatchSubmissionResult(documentReviewResponse(review, findings), replayed = true)
        }

        val profile = profiles.require(request.documentType, AnalysisChannel.BATCH)
        val review = DocumentReviewEntity(
            id = documentId,
            documentType = request.documentType,
            channel = AnalysisChannel.BATCH,
            status = ReviewStatus.RECEIVED,
            sourceSha256 = SourceDigest.sha256Hex(request.text),
            propertyName = request.metadata?.propertyName?.takeIf { it.isNotBlank() },
            reportingPeriodStart = request.metadata?.reportingPeriod?.start,
            reportingPeriodEnd = request.metadata?.reportingPeriod?.end,
            submittedAt = now,
            completedAt = null,
            analysisProfileId = requireNotNull(profile.id) { "Analysis profile must be loaded from the database" },
            sourceCiphertext = cipher.encrypt(request.text, documentId),
            sourceExpiresAt = now.plus(properties.sourceTtl),
        )
        documentReviews.saveAndFlush(review)
        documentJobs.save(
            DocumentJobEntity(
                documentId = documentId,
                status = JobStatus.PENDING,
                attempts = 0,
                maxAttempts = properties.maxAttempts,
                availableAt = now,
                createdAt = now,
                updatedAt = now,
            ),
        )
        return BatchSubmissionResult(documentReviewResponse(review, emptyList()), replayed = false)
    }

    @Transactional(readOnly = true)
    fun findForClient(clientId: String, id: UUID): DocumentReviewResponse {
        val submission = submissions.findByDocumentId(id)
        if (submission == null || submission.clientId != clientId) {
            throw ResourceNotFoundException("Batch document $id was not found.")
        }
        val review = documentReviews.findById(id)
            .orElseThrow { ResourceNotFoundException("Batch document $id was not found.") }
        val findings = documentFindings.findAllByDocumentIdOrderByPositionAsc(id)
        return documentReviewResponse(review, findings)
    }

    private fun normalizeKey(idempotencyKey: String): String {
        val key = idempotencyKey.trim()
        if (key.isEmpty() || key.length > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw AdminValidationException(
                listOf(
                    FieldViolation(
                        field = "Idempotency-Key",
                        message = "Idempotency-Key must contain between 1 and $MAX_IDEMPOTENCY_KEY_LENGTH characters.",
                    ),
                ),
            )
        }
        return key
    }

    private companion object {
        const val MAX_IDEMPOTENCY_KEY_LENGTH = 128
    }
}
