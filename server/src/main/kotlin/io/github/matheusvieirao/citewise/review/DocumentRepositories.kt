package io.github.matheusvieirao.citewise.review

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import java.util.UUID

interface DocumentReviewRepository : JpaRepository<DocumentReviewEntity, UUID>

interface DocumentFindingRepository : JpaRepository<DocumentFindingEntity, Long> {
    fun findAllByDocumentIdOrderByPositionAsc(documentId: UUID): List<DocumentFindingEntity>

    fun findAllByDocumentIdIn(documentIds: Collection<UUID>): List<DocumentFindingEntity>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    fun findByIdAndDocumentId(id: Long, documentId: UUID): DocumentFindingEntity?
}
