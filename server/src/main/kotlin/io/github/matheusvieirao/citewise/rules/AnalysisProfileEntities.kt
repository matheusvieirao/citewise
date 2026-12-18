package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.FindingSeverity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table

@Entity
@Table(name = "analysis_profiles")
class AnalysisProfileEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "name", nullable = false, length = 120)
    var name: String = "",
    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 32)
    var documentType: DocumentType = DocumentType.RESIDENT_NOTICE,
    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 16)
    var channel: AnalysisChannel = AnalysisChannel.WEB,
)

@Entity
@Table(name = "analysis_profile_rules")
class AnalysisProfileRuleEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "profile_id", nullable = false)
    var profileId: Long = 0,
    @Column(name = "rule_code", nullable = false, length = 64)
    var ruleCode: String = "",
    @Enumerated(EnumType.STRING)
    @Column(name = "severity_override", length = 16)
    var severityOverride: FindingSeverity? = null,
)

interface AnalysisProfileRepository : org.springframework.data.jpa.repository.JpaRepository<AnalysisProfileEntity, Long> {
    fun findByDocumentTypeAndChannel(
        documentType: DocumentType,
        channel: AnalysisChannel,
    ): AnalysisProfileEntity?
}

interface AnalysisProfileRuleRepository : org.springframework.data.jpa.repository.JpaRepository<AnalysisProfileRuleEntity, Long> {
    fun findAllByProfileIdOrderByRuleCodeAsc(profileId: Long): List<AnalysisProfileRuleEntity>

    fun findAllByProfileIdIn(profileIds: Collection<Long>): List<AnalysisProfileRuleEntity>

    fun deleteAllByProfileId(profileId: Long)
}
