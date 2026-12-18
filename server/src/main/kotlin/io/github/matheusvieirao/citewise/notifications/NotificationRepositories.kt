package io.github.matheusvieirao.citewise.notifications

import io.github.matheusvieirao.citewise.rules.RuleCode
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.util.UUID

interface RecipientGroupRepository : JpaRepository<RecipientGroupEntity, Long> {
    fun findByNameIgnoreCase(name: String): RecipientGroupEntity?

    fun findByEmailAddressIgnoreCase(emailAddress: String): RecipientGroupEntity?
}

interface NotificationSubscriptionRepository : JpaRepository<NotificationSubscriptionEntity, Long> {
    fun existsByRecipientGroupIdAndRuleCode(recipientGroupId: Long, ruleCode: RuleCode): Boolean
}

interface NotificationOutboxRepository : JpaRepository<NotificationOutboxEntity, Long> {
    @Query(
        value = """
            SELECT * FROM notification_outbox
            WHERE status = 'PENDING' AND available_at <= :now
            ORDER BY available_at ASC, id ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
        """,
        nativeQuery = true,
    )
    fun findNextPendingForUpdate(now: Instant): NotificationOutboxEntity?

    fun findAllByDocumentId(documentId: UUID): List<NotificationOutboxEntity>
}
