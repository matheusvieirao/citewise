package io.github.matheusvieirao.citewise.notifications

import io.github.matheusvieirao.citewise.rules.RuleCode
import jakarta.persistence.Column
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
@Table(name = "recipient_groups")
class RecipientGroupEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "name", nullable = false, unique = true, length = 120)
    var name: String = "",
    @Column(name = "email_address", nullable = false, unique = true, length = 254)
    var emailAddress: String = "",
    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.EPOCH,
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.EPOCH,
)

@Entity
@Table(name = "notification_subscriptions")
class NotificationSubscriptionEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "recipient_group_id", nullable = false)
    var recipientGroupId: Long = 0,
    @Enumerated(EnumType.STRING)
    @Column(name = "rule_code", nullable = false, length = 64)
    var ruleCode: RuleCode = RuleCode.AMOUNT_WORDS_MISMATCH,
    @Column(name = "trigger_email", nullable = false)
    var triggerEmail: Boolean = false,
    @Column(name = "visible", nullable = false)
    var visible: Boolean = false,
    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.EPOCH,
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.EPOCH,
)

enum class NotificationDeliveryStatus {
    PENDING,
    SENT,
    FAILED,
}

@Entity
@Table(name = "notification_outbox")
class NotificationOutboxEntity(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    var id: Long? = null,
    @Column(name = "document_id", nullable = false)
    var documentId: UUID = UUID.randomUUID(),
    @Column(name = "recipient_group_id", nullable = false)
    var recipientGroupId: Long = 0,
    @Column(name = "recipient_email", nullable = false, length = 254)
    var recipientEmail: String = "",
    @Column(name = "recipient_group_name", nullable = false, length = 120)
    var recipientGroupName: String = "",
    @Column(name = "subject", nullable = false, length = 255)
    var subject: String = "",
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(name = "body", nullable = false)
    var body: String = "",
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    var status: NotificationDeliveryStatus = NotificationDeliveryStatus.PENDING,
    @Column(name = "attempts", nullable = false)
    var attempts: Int = 0,
    @Column(name = "max_attempts", nullable = false)
    var maxAttempts: Int = 0,
    @Column(name = "available_at", nullable = false)
    var availableAt: Instant = Instant.EPOCH,
    @Column(name = "created_at", nullable = false)
    var createdAt: Instant = Instant.EPOCH,
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.EPOCH,
    @Column(name = "sent_at")
    var sentAt: Instant? = null,
    @Column(name = "last_error_class", length = 255)
    var lastErrorClass: String? = null,
    @Column(name = "last_error_message", length = 1000)
    var lastErrorMessage: String? = null,
)
