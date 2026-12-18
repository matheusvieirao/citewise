package io.github.matheusvieirao.citewise.batch

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.util.UUID

interface BatchSubmissionRepository : JpaRepository<BatchSubmissionEntity, Long> {
    fun findByClientIdAndIdempotencyKey(clientId: String, idempotencyKey: String): BatchSubmissionEntity?

    fun findByDocumentId(documentId: UUID): BatchSubmissionEntity?
}

interface DocumentJobRepository : JpaRepository<DocumentJobEntity, Long> {
    @Query(
        value = """
            SELECT * FROM document_jobs
            WHERE status = 'PENDING' AND available_at <= :now
            ORDER BY available_at ASC, id ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
        """,
        nativeQuery = true,
    )
    fun findNextDueForUpdate(now: Instant): DocumentJobEntity?

    fun findByDocumentId(documentId: UUID): DocumentJobEntity?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from DocumentJobEntity job where job.documentId = :documentId")
    fun findByDocumentIdForUpdate(documentId: UUID): DocumentJobEntity?
}

interface DeadLetterRepository : JpaRepository<DeadLetterEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select letter from DeadLetterEntity letter where letter.id = :id")
    fun findByIdForUpdate(id: Long): DeadLetterEntity?
}

interface ReconciliationRunRepository : JpaRepository<ReconciliationRunEntity, Long>

interface ReconciliationActionRepository : JpaRepository<ReconciliationActionEntity, Long>
