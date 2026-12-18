package io.github.matheusvieirao.citewise.review

import io.github.matheusvieirao.citewise.contract.FindingSeverity
import io.github.matheusvieirao.citewise.contract.FindingResolution
import jakarta.persistence.Column
import jakarta.persistence.Convert
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "document_findings")
class DocumentFindingEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "document_id", nullable = false)
    var documentId: UUID = UUID.randomUUID(),
    @Column(name = "position", nullable = false)
    var position: Int = 0,
    @Column(name = "rule_code", nullable = false, length = 64)
    var ruleCode: String = "",
    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 16)
    var severity: FindingSeverity = FindingSeverity.INFO,
    @Column(name = "start_offset", nullable = false)
    var startOffset: Int = 0,
    @Column(name = "end_offset", nullable = false)
    var endOffset: Int = 0,
    @Column(name = "excerpt", nullable = false, length = 120)
    var excerpt: String = "",
    @Column(name = "message", nullable = false, length = 1000)
    var message: String = "",
    @Convert(converter = StringListJsonConverter::class)
    @Column(name = "suggestions_json", nullable = false, length = 2000)
    var suggestions: List<String> = emptyList(),
    @Enumerated(EnumType.STRING)
    @Column(name = "resolution", nullable = false, length = 16)
    var resolution: FindingResolution = FindingResolution.OPEN,
    @Column(name = "resolved_at")
    var resolvedAt: Instant? = null,
    @Column(name = "resolved_by", length = 255)
    var resolvedBy: String? = null,
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "applied_suggestion")
    var appliedSuggestion: String? = null,
)
