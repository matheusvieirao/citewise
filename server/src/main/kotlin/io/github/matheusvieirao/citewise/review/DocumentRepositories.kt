package io.github.matheusvieirao.citewise.review

import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface DocumentReviewRepository : JpaRepository<DocumentReviewEntity, UUID>

interface DocumentFindingRepository : JpaRepository<DocumentFindingEntity, Long> {
    fun findAllByDocumentIdOrderByPositionAsc(documentId: UUID): List<DocumentFindingEntity>

    fun findAllByDocumentIdIn(documentIds: Collection<UUID>): List<DocumentFindingEntity>
}
