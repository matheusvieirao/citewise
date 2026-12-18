package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.contract.DeadLetterStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

enum class JobStatus {
    PENDING,
    SUCCEEDED,
    DEAD_LETTERED,
    DISCARDED,
}

@Entity
@Table(name = "batch_submissions")
class BatchSubmissionEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "client_id", nullable = false, length = 128)
    var clientId: String = "",
    @Column(name = "idempotency_key", nullable = false, length = 128)
    var idempotencyKey: String = "",
    @Column(name = "request_sha256", nullable = false, length = 64)
    var requestSha256: String = "",
    @Column(name = "document_id", nullable = false, unique = true)
    var documentId: UUID = UUID.randomUUID(),
    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.EPOCH,
)

@Entity
@Table(name = "document_jobs")
class DocumentJobEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "document_id", nullable = false, unique = true)
    var documentId: UUID = UUID.randomUUID(),
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    var status: JobStatus = JobStatus.PENDING,
    @Column(name = "attempts", nullable = false)
    var attempts: Int = 0,
    @Column(name = "max_attempts", nullable = false)
    var maxAttempts: Int = 0,
    @Column(name = "available_at", nullable = false)
    var availableAt: Instant = Instant.EPOCH,
    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.EPOCH,
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.EPOCH,
    @Column(name = "finished_at")
    var finishedAt: Instant? = null,
    @Column(name = "last_error_class", length = 255)
    var lastErrorClass: String? = null,
    @Column(name = "last_error_message", length = 1000)
    var lastErrorMessage: String? = null,
)

@Entity
@Table(name = "dead_letters")
class DeadLetterEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "job_id", nullable = false)
    var jobId: Long = 0,
    @Column(name = "document_id", nullable = false)
    var documentId: UUID = UUID.randomUUID(),
    @Column(name = "attempts", nullable = false)
    var attempts: Int = 0,
    @Column(name = "error_class", nullable = false, length = 255)
    var errorClass: String = "",
    @Column(name = "error_message", nullable = false, length = 1000)
    var errorMessage: String = "",
    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.EPOCH,
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    var status: DeadLetterStatus = DeadLetterStatus.OPEN,
    @Column(name = "resolved_at")
    var resolvedAt: Instant? = null,
    @Column(name = "discard_reason", length = 500)
    var discardReason: String? = null,
)

@Entity
@Table(name = "reconciliation_runs")
class ReconciliationRunEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "started_at", nullable = false)
    var startedAt: Instant = Instant.EPOCH,
    @Column(name = "completed_at")
    var completedAt: Instant? = null,
    @Column(name = "cutoff", nullable = false)
    var cutoff: Instant = Instant.EPOCH,
    @Column(name = "scanned_count", nullable = false)
    var scannedCount: Int = 0,
    @Column(name = "re_enqueued_count", nullable = false)
    var reEnqueuedCount: Int = 0,
    @Column(name = "skipped_count", nullable = false)
    var skippedCount: Int = 0,
)

@Entity
@Table(name = "reconciliation_actions")
class ReconciliationActionEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "run_id", nullable = false)
    var runId: Long = 0,
    @Column(name = "document_id", nullable = false)
    var documentId: UUID = UUID.randomUUID(),
    @Column(name = "outcome", nullable = false, length = 24)
    var outcome: String = "",
    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.EPOCH,
)
