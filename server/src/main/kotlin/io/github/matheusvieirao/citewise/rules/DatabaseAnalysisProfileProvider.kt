package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.DocumentType
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class DatabaseAnalysisProfileProvider(
    private val profiles: AnalysisProfileRepository,
    private val rules: AnalysisProfileRuleRepository,
) : AnalysisProfileProvider {

    @Transactional(readOnly = true)
    override fun find(documentType: DocumentType, channel: AnalysisChannel): AnalysisProfile? {
        val entity = profiles.findByDocumentTypeAndChannel(documentType, channel) ?: return null
        return toDomain(entity, rules.findAllByProfileIdOrderByRuleCodeAsc(requireNotNull(entity.id)))
    }

    @Transactional(readOnly = true)
    override fun all(): List<AnalysisProfile> {
        val allProfiles = profiles.findAll()
        val ids = allProfiles.map { requireNotNull(it.id) }
        val rulesByProfile = rules.findAllByProfileIdIn(ids).groupBy { it.profileId }
        return allProfiles
            .map { toDomain(it, rulesByProfile[it.id] ?: emptyList()) }
            .sortedWith(compareBy({ it.channel.ordinal }, { it.documentType.ordinal }, { it.name }))
    }

    private fun toDomain(
        entity: AnalysisProfileEntity,
        ruleRows: List<AnalysisProfileRuleEntity>,
    ): AnalysisProfile = AnalysisProfile(
        id = requireNotNull(entity.id),
        name = entity.name,
        documentType = entity.documentType,
        channel = entity.channel,
        enabledRules = ruleRows
            .map { EnabledRule(RuleCode.valueOf(it.ruleCode), it.severityOverride) }
            .sortedBy { it.code.ordinal },
    )
}
