package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.catalog.DatabaseRuleCatalog
import io.github.matheusvieirao.citewise.config.BatchProperties
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DeadLetterStatus
import io.github.matheusvieirao.citewise.contract.DocumentMetadata
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.ReportingPeriod
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.notifications.NotificationDigestEnqueuer
import io.github.matheusvieirao.citewise.review.DocumentFindingRepository
import io.github.matheusvieirao.citewise.review.DocumentReviewEntity
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.review.findingEntities
import io.github.matheusvieirao.citewise.rules.AnalysisEngine
import io.github.matheusvieirao.citewise.rules.AnalysisProfileProvider
import io.github.matheusvieirao.citewise.rules.parser.DocumentParser
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant
import java.util.UUID

enum class JobOutcome {
    SUCCEEDED,
    RETRY_SCHEDULED,
    DEAD_LETTERED,
}

data class JobProcessingResult(
    val jobId: Long,
    val documentId: UUID,
    val outcome: JobOutcome,
    val attempts: Int,
    val nextAvailableAt: Instant? = null,
)

/**
 * Claims one job with SELECT ... FOR UPDATE SKIP LOCKED and keeps its row lock
 * until the transaction commits. A thrown analysis error is caught inside the
 * same transaction so the attempt, backoff (or dead letter) commit atomically.
 */
@Service
class DocumentJobWorker(
    private val jobs: DocumentJobRepository,
    private val deadLetters: DeadLetterRepository,
    private val reviews: DocumentReviewRepository,
    private val findings: DocumentFindingRepository,
    private val parser: DocumentParser,
    private val profiles: AnalysisProfileProvider,
    private val engine: AnalysisEngine,
    private val catalog: DatabaseRuleCatalog,
    private val cipher: SourceTextCipher,
    private val properties: BatchProperties,
    private val notifications: NotificationDigestEnqueuer,
) {
    private val log = LoggerFactory.getLogger(DocumentJobWorker::class.java)

    @Transactional
    fun processNextDue(now: Instant): JobProcessingResult? {
        val job = jobs.findNextDueForUpdate(now) ?: return null
        val jobId = requireNotNull(job.id)
        val documentId = job.documentId
        val review = reviews.findById(documentId)
            .orElseThrow { IllegalStateException("Job $jobId has no document $documentId") }
        job.attempts += 1
        job.updatedAt = now

        var sourceText: String? = null
        val analysis = try {
            val envelope = review.sourceCiphertext
                ?: throw SourceProtectionException("Encrypted source is no longer available.")
            val expiresAt = review.sourceExpiresAt
            if (expiresAt != null && !expiresAt.isAfter(now)) {
                throw SourceProtectionException("Encrypted source has expired.")
            }
            sourceText = cipher.decrypt(envelope, documentId)
            val request = DocumentSubmissionRequest(
                documentType = review.documentType,
                text = sourceText,
                metadata = metadataOf(review),
            )
            val parsed = parser.parse(request)
            val profile = profiles.require(review.documentType, AnalysisChannel.BATCH)
            val result = engine.analyze(parsed, profile, catalog.snapshot())
            review.analysisProfileId = requireNotNull(profile.id) { "Analysis profile must have an id" }
            findingEntities(documentId, result)
        } catch (exception: Exception) {
            return fail(job, review, now, exception, sourceText)
        }

        val savedFindings = findings.saveAll(analysis)
        review.status = ReviewStatus.COMPLETED
        review.completedAt = now
        review.sourceCiphertext = null
        review.sourceExpiresAt = null
        job.status = JobStatus.SUCCEEDED
        job.finishedAt = now
        job.lastErrorClass = null
        job.lastErrorMessage = null
        notifications.enqueueFor(review, savedFindings)
        log.info(
            "document_job_completed jobId={} documentId={} findings={}",
            jobId,
            documentId,
            savedFindings.size,
        )
        return JobProcessingResult(jobId, documentId, JobOutcome.SUCCEEDED, job.attempts)
    }

    private fun fail(
        job: DocumentJobEntity,
        review: DocumentReviewEntity,
        now: Instant,
        exception: Exception,
        sourceText: String?,
    ): JobProcessingResult {
        val jobId = requireNotNull(job.id)
        val documentId = job.documentId
        val errorClass = exception.javaClass.name.take(ERROR_CLASS_LIMIT)
        val errorMessage = safeMessage(exception, sourceText)
        job.lastErrorClass = errorClass
        job.lastErrorMessage = errorMessage
        job.updatedAt = now

        if (job.attempts >= job.maxAttempts) {
            job.status = JobStatus.DEAD_LETTERED
            job.finishedAt = now
            review.status = ReviewStatus.FAILED
            review.completedAt = now
            deadLetters.save(
                DeadLetterEntity(
                    jobId = jobId,
                    documentId = documentId,
                    attempts = job.attempts,
                    errorClass = errorClass,
                    errorMessage = errorMessage,
                    createdAt = now,
                    status = DeadLetterStatus.OPEN,
                ),
            )
            log.warn(
                "document_job_dead_lettered jobId={} documentId={} attempts={} errorClass={}",
                jobId,
                documentId,
                job.attempts,
                errorClass,
            )
            return JobProcessingResult(jobId, documentId, JobOutcome.DEAD_LETTERED, job.attempts)
        }

        val nextAvailableAt = now.plus(backoffFor(job.attempts))
        job.status = JobStatus.PENDING
        job.availableAt = nextAvailableAt
        review.status = ReviewStatus.RECEIVED
        log.warn(
            "document_job_retry_scheduled jobId={} documentId={} attempts={} nextAvailableAt={} errorClass={}",
            jobId,
            documentId,
            job.attempts,
            nextAvailableAt,
            errorClass,
        )
        return JobProcessingResult(
            jobId = jobId,
            documentId = documentId,
            outcome = JobOutcome.RETRY_SCHEDULED,
            attempts = job.attempts,
            nextAvailableAt = nextAvailableAt,
        )
    }

    internal fun backoffFor(attempt: Int): Duration {
        val cap = properties.maxBackoff.toMillis()
        var delay = properties.initialBackoff.toMillis().coerceAtMost(cap)
        repeat((attempt - 1).coerceAtLeast(0).coerceAtMost(30)) {
            if (delay < cap) delay = (delay * 2).coerceAtMost(cap)
        }
        return Duration.ofMillis(delay)
    }

    private fun metadataOf(review: DocumentReviewEntity): DocumentMetadata? {
        val start = review.reportingPeriodStart
        val end = review.reportingPeriodEnd
        val period = if (start != null && end != null) ReportingPeriod(start, end) else null
        return if (review.propertyName == null && period == null) {
            null
        } else {
            DocumentMetadata(propertyName = review.propertyName, reportingPeriod = period)
        }
    }

    private fun safeMessage(exception: Exception, sourceText: String?): String {
        var message = exception.message?.takeIf { it.isNotBlank() } ?: exception.javaClass.simpleName
        if (!sourceText.isNullOrEmpty()) {
            message = message.replace(sourceText, "[redacted]")
        }
        return message.replace(Regex("\\s+"), " ").trim().take(ERROR_MESSAGE_LIMIT)
    }

    private companion object {
        const val ERROR_CLASS_LIMIT = 255
        const val ERROR_MESSAGE_LIMIT = 1000
    }
}
