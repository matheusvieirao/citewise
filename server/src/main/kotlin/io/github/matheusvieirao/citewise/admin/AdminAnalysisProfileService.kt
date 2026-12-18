package io.github.matheusvieirao.citewise.admin

import io.github.matheusvieirao.citewise.contract.AnalysisProfileResponse
import io.github.matheusvieirao.citewise.contract.EnabledRuleResponse
import io.github.matheusvieirao.citewise.contract.UpdateAnalysisProfileRequest
import io.github.matheusvieirao.citewise.error.AdminValidationException
import io.github.matheusvieirao.citewise.error.FieldViolation
import io.github.matheusvieirao.citewise.error.ResourceNotFoundException
import io.github.matheusvieirao.citewise.rules.AnalysisProfileEntity
import io.github.matheusvieirao.citewise.rules.AnalysisProfileRepository
import io.github.matheusvieirao.citewise.rules.AnalysisProfileRuleEntity
import io.github.matheusvieirao.citewise.rules.AnalysisProfileRuleRepository
import io.github.matheusvieirao.citewise.rules.RuleCode
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.Locale

@Service
class AdminAnalysisProfileService(
    private val profiles: AnalysisProfileRepository,
    private val rules: AnalysisProfileRuleRepository,
) {

    @Transactional(readOnly = true)
    fun list(): List<AnalysisProfileResponse> {
        val profileRows = profiles.findAll().sortedBy { it.id }
        val rulesByProfile = rules.findAllByProfileIdIn(profileRows.map { requireNotNull(it.id) }).groupBy { it.profileId }
        return profileRows.map { profile ->
            toResponse(profile, rulesByProfile[profile.id] ?: emptyList())
        }
    }

    @Transactional(readOnly = true)
    fun get(id: Long): AnalysisProfileResponse =
        toResponse(findProfile(id), rules.findAllByProfileIdOrderByRuleCodeAsc(id))

    @Transactional
    fun update(id: Long, request: UpdateAnalysisProfileRequest): AnalysisProfileResponse {
        val profile = findProfile(id)
        val validated = validateAndNormalize(request)
        val existing = rules.findAllByProfileIdOrderByRuleCodeAsc(id)
        rules.deleteAll(existing)
        rules.flush()
        rules.saveAll(
            validated.map { selected ->
                AnalysisProfileRuleEntity(
                    profileId = id,
                    ruleCode = selected.code.name,
                    severityOverride = selected.severityOverride,
                )
            },
        )
        rules.flush()
        return toResponse(profile, rules.findAllByProfileIdOrderByRuleCodeAsc(id))
    }

    private fun findProfile(id: Long): AnalysisProfileEntity =
        profiles.findById(id)
            .orElseThrow { ResourceNotFoundException("Analysis profile $id was not found.") }

    private fun validateAndNormalize(
        request: UpdateAnalysisProfileRequest,
    ): List<io.github.matheusvieirao.citewise.rules.EnabledRule> {
        val violations = mutableListOf<FieldViolation>()
        val seen = mutableSetOf<RuleCode>()
        val normalized = mutableListOf<io.github.matheusvieirao.citewise.rules.EnabledRule>()
        for ((index, update) in request.enabledRules.withIndex()) {
            val code = try {
                RuleCode.valueOf(update.code.trim().uppercase(Locale.ROOT))
            } catch (_: IllegalArgumentException) {
                violations += FieldViolation(
                    field = "enabledRules[$index].code",
                    message = "Unknown rule code.",
                )
                null
            }
            if (code != null) {
                if (!seen.add(code)) {
                    violations += FieldViolation(
                        field = "enabledRules[$index].code",
                        message = "Duplicate rule code.",
                    )
                } else {
                    normalized += io.github.matheusvieirao.citewise.rules.EnabledRule(
                        code = code,
                        severityOverride = update.severityOverride,
                    )
                }
            }
        }
        if (violations.isNotEmpty()) throw AdminValidationException(violations)
        return normalized.sortedBy { it.code.ordinal }
    }

    private fun toResponse(
        profile: AnalysisProfileEntity,
        ruleRows: List<AnalysisProfileRuleEntity>,
    ): AnalysisProfileResponse = AnalysisProfileResponse(
        id = requireNotNull(profile.id),
        name = profile.name,
        documentType = profile.documentType,
        channel = profile.channel,
        enabledRules = ruleRows
            .sortedBy { RuleCode.valueOf(it.ruleCode).ordinal }
            .map { EnabledRuleResponse(code = it.ruleCode, severityOverride = it.severityOverride) },
    )
}
