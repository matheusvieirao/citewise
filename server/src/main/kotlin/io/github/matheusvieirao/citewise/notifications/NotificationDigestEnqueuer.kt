package io.github.matheusvieirao.citewise.notifications

import io.github.matheusvieirao.citewise.config.NotificationProperties
import io.github.matheusvieirao.citewise.review.DocumentFindingEntity
import io.github.matheusvieirao.citewise.review.DocumentReviewEntity
import io.github.matheusvieirao.citewise.rules.RuleCode
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

@Service
class NotificationDigestEnqueuer(
    private val subscriptions: NotificationSubscriptionRepository,
    private val recipientGroups: RecipientGroupRepository,
    private val outbox: NotificationOutboxRepository,
    private val digestBuilder: NotificationDigestBuilder,
    private val properties: NotificationProperties,
    private val clock: Clock,
) {

    /**
     * Runs inside the review-completion transaction. One outbox row is inserted
     * per recipient group whose trigger rules produced at least one finding;
     * the body snapshots only that group's visible rule findings.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun enqueueFor(review: DocumentReviewEntity, findings: List<DocumentFindingEntity>) {
        val allSubscriptions = subscriptions.findAll()
        if (allSubscriptions.isEmpty()) return

        val presentCodes = findings.mapNotNull { finding ->
            runCatching { RuleCode.valueOf(finding.ruleCode) }.getOrNull()
        }.toSet()
        val alreadyQueuedGroups = outbox.findAllByDocumentId(review.id).map { it.recipientGroupId }.toSet()
        val groupsById = recipientGroups.findAllById(allSubscriptions.map { it.recipientGroupId }.distinct())
            .associateBy { requireNotNull(it.id) }
        val now = clock.instant()

        for ((groupId, groupSubscriptions) in allSubscriptions.groupBy { it.recipientGroupId }) {
            if (groupId in alreadyQueuedGroups) continue
            if (groupSubscriptions.none { it.triggerEmail && it.ruleCode in presentCodes }) continue
            val group = groupsById[groupId] ?: continue
            val visibleCodes = groupSubscriptions
                .filter { it.visible && it.ruleCode in presentCodes }
                .map { it.ruleCode }
                .toSet()
            val digest = digestBuilder.build(review, findings, visibleCodes)
            outbox.save(
                NotificationOutboxEntity(
                    documentId = review.id,
                    recipientGroupId = groupId,
                    recipientEmail = group.emailAddress,
                    recipientGroupName = group.name,
                    subject = digest.subject,
                    body = digest.body,
                    status = NotificationDeliveryStatus.PENDING,
                    attempts = 0,
                    maxAttempts = properties.maxAttempts,
                    availableAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
        }
    }
}
