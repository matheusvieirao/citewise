package io.github.matheusvieirao.citewise.review

import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@Entity
@Table(name = "document_reviews")
class DocumentReviewEntity(
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    var id: UUID = UUID.randomUUID(),
    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 32)
    var documentType: DocumentType = DocumentType.RESIDENT_NOTICE,
    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 16)
    var channel: AnalysisChannel = AnalysisChannel.WEB,
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    var status: ReviewStatus = ReviewStatus.RECEIVED,
    @Column(name = "source_sha256", nullable = false, length = 64)
    var sourceSha256: String = "",
    @Column(name = "property_name", length = 200)
    var propertyName: String? = null,
    @Column(name = "reporting_period_start")
    var reportingPeriodStart: LocalDate? = null,
    @Column(name = "reporting_period_end")
    var reportingPeriodEnd: LocalDate? = null,
    @Column(name = "submitted_at", nullable = false)
    var submittedAt: Instant = Instant.EPOCH,
    @Column(name = "completed_at")
    var completedAt: Instant? = null,
    @Column(name = "analysis_profile_id", nullable = false)
    var analysisProfileId: Long = 0,
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "source_ciphertext")
    var sourceCiphertext: String? = null,
    @Column(name = "source_expires_at")
    var sourceExpiresAt: Instant? = null,
)
