package io.github.matheusvieirao.citewise.notifications

import io.github.matheusvieirao.citewise.contract.CreateSubscriptionRequest
import io.github.matheusvieirao.citewise.contract.RecipientGroupRequest
import io.github.matheusvieirao.citewise.contract.RecipientGroupResponse
import io.github.matheusvieirao.citewise.contract.SubscriptionResponse
import io.github.matheusvieirao.citewise.contract.UpdateSubscriptionRequest
import io.github.matheusvieirao.citewise.error.AdminValidationException
import io.github.matheusvieirao.citewise.error.FieldViolation
import io.github.matheusvieirao.citewise.error.ResourceConflictException
import io.github.matheusvieirao.citewise.error.ResourceNotFoundException
import io.github.matheusvieirao.citewise.rules.RuleCode
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.util.Locale

@Service
class NotificationSubscriptionAdminService(
    private val groups: RecipientGroupRepository,
    private val subscriptions: NotificationSubscriptionRepository,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun listGroups(): List<RecipientGroupResponse> =
        groups.findAll(Sort.by("id")).map { it.toResponse() }

    @Transactional
    fun createGroup(request: RecipientGroupRequest): RecipientGroupResponse {
        val now = clock.instant()
        val name = request.name.trim()
        val email = request.emailAddress.trim().lowercase(Locale.ROOT)
        ensureGroupUnique(name, email, excludingId = null)
        val saved = groups.saveAndFlush(
            RecipientGroupEntity(
                name = name,
                emailAddress = email,
                createdAt = now,
                updatedAt = now,
            ),
        )
        return saved.toResponse()
    }

    @Transactional
    fun updateGroup(id: Long, request: RecipientGroupRequest): RecipientGroupResponse {
        val group = groups.findById(id)
            .orElseThrow { ResourceNotFoundException("Recipient group $id was not found.") }
        val name = request.name.trim()
        val email = request.emailAddress.trim().lowercase(Locale.ROOT)
        ensureGroupUnique(name, email, excludingId = id)
        group.name = name
        group.emailAddress = email
        group.updatedAt = clock.instant()
        groups.saveAndFlush(group)
        return group.toResponse()
    }

    @Transactional(readOnly = true)
    fun listSubscriptions(): List<SubscriptionResponse> {
        val all = subscriptions.findAll(Sort.by("id"))
        val groupsById = groups.findAllById(all.map { it.recipientGroupId }.distinct()).associateBy { it.id }
        return all.map { it.toResponse(groupsById[it.recipientGroupId]) }
    }

    @Transactional
    fun createSubscription(request: CreateSubscriptionRequest): SubscriptionResponse {
        val group = groups.findById(request.recipientGroupId)
            .orElseThrow { ResourceNotFoundException("Recipient group ${request.recipientGroupId} was not found.") }
        val ruleCode = parseRuleCode(request.ruleCode)
        if (subscriptions.existsByRecipientGroupIdAndRuleCode(request.recipientGroupId, ruleCode)) {
            throw ResourceConflictException(
                "Recipient group ${request.recipientGroupId} already subscribes to $ruleCode.",
            )
        }
        val now = clock.instant()
        val saved = subscriptions.saveAndFlush(
            NotificationSubscriptionEntity(
                recipientGroupId = request.recipientGroupId,
                ruleCode = ruleCode,
                triggerEmail = request.trigger,
                visible = request.visible,
                createdAt = now,
                updatedAt = now,
            ),
        )
        return saved.toResponse(group)
    }

    @Transactional
    fun updateSubscription(id: Long, request: UpdateSubscriptionRequest): SubscriptionResponse {
        val subscription = subscriptions.findById(id)
            .orElseThrow { ResourceNotFoundException("Subscription $id was not found.") }
        subscription.triggerEmail = request.trigger
        subscription.visible = request.visible
        subscription.updatedAt = clock.instant()
        subscriptions.saveAndFlush(subscription)
        val group = groups.findById(subscription.recipientGroupId).orElse(null)
        return subscription.toResponse(group)
    }

    @Transactional
    fun deleteSubscription(id: Long) {
        val subscription = subscriptions.findById(id)
            .orElseThrow { ResourceNotFoundException("Subscription $id was not found.") }
        subscriptions.delete(subscription)
    }

    private fun ensureGroupUnique(name: String, email: String, excludingId: Long?) {
        groups.findByNameIgnoreCase(name)?.takeIf { it.id != excludingId }?.let {
            throw ResourceConflictException("A recipient group named '${it.name}' already exists.")
        }
        groups.findByEmailAddressIgnoreCase(email)?.takeIf { it.id != excludingId }?.let {
            throw ResourceConflictException("A recipient group with this e-mail address already exists.")
        }
    }

    private fun parseRuleCode(value: String): RuleCode =
        try {
            RuleCode.valueOf(value.trim().uppercase(Locale.ROOT))
        } catch (_: IllegalArgumentException) {
            throw AdminValidationException(listOf(FieldViolation("ruleCode", "Unknown rule code.")))
        }

    private fun RecipientGroupEntity.toResponse(): RecipientGroupResponse =
        RecipientGroupResponse(id = requireNotNull(id), name = name, emailAddress = emailAddress)

    private fun NotificationSubscriptionEntity.toResponse(group: RecipientGroupEntity?): SubscriptionResponse =
        SubscriptionResponse(
            id = requireNotNull(id),
            recipientGroupId = recipientGroupId,
            recipientGroupName = group?.name ?: "",
            ruleCode = ruleCode.name,
            trigger = triggerEmail,
            visible = visible,
        )
}
