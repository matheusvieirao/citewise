package io.github.matheusvieirao.citewise.notifications

import io.github.matheusvieirao.citewise.config.NotificationProperties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant

enum class NotificationDeliveryOutcome {
    SENT,
    RETRY_SCHEDULED,
    FAILED,
}

data class NotificationDispatchResult(
    val outboxId: Long,
    val outcome: NotificationDeliveryOutcome,
    val attempts: Int,
    val nextAvailableAt: Instant? = null,
)

@Service
class NotificationOutboxDispatcher(
    private val outbox: NotificationOutboxRepository,
    private val mailGateway: MailGateway,
    private val properties: NotificationProperties,
) {
    private val log = LoggerFactory.getLogger(NotificationOutboxDispatcher::class.java)

    @Transactional
    fun dispatchNextDue(now: Instant): NotificationDispatchResult? {
        val message = outbox.findNextPendingForUpdate(now) ?: return null
        val outboxId = requireNotNull(message.id)
        message.attempts += 1
        message.updatedAt = now
        val failure = try {
            mailGateway.send(
                MailMessage(
                    fromAddress = properties.fromAddress,
                    recipient = message.recipientEmail,
                    subject = message.subject,
                    body = message.body,
                ),
            )
            null
        } catch (exception: Exception) {
            exception
        }
        if (failure == null) {
            message.status = NotificationDeliveryStatus.SENT
            message.sentAt = now
            message.lastErrorClass = null
            message.lastErrorMessage = null
            log.info("notification_outbox_sent outboxId={} documentId={}", outboxId, message.documentId)
            return NotificationDispatchResult(outboxId, NotificationDeliveryOutcome.SENT, message.attempts)
        }

        message.lastErrorClass = failure.javaClass.name.take(ERROR_CLASS_LIMIT)
        message.lastErrorMessage = (failure.message ?: failure.javaClass.simpleName)
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(ERROR_MESSAGE_LIMIT)
        if (message.attempts >= message.maxAttempts) {
            message.status = NotificationDeliveryStatus.FAILED
            log.warn(
                "notification_outbox_failed outboxId={} documentId={} attempts={} errorClass={}",
                outboxId,
                message.documentId,
                message.attempts,
                message.lastErrorClass,
            )
            return NotificationDispatchResult(outboxId, NotificationDeliveryOutcome.FAILED, message.attempts)
        }

        val next = now.plus(backoffFor(message.attempts))
        message.status = NotificationDeliveryStatus.PENDING
        message.availableAt = next
        log.warn(
            "notification_outbox_retry outboxId={} documentId={} attempts={} nextAvailableAt={} errorClass={}",
            outboxId,
            message.documentId,
            message.attempts,
            next,
            message.lastErrorClass,
        )
        return NotificationDispatchResult(
            outboxId = outboxId,
            outcome = NotificationDeliveryOutcome.RETRY_SCHEDULED,
            attempts = message.attempts,
            nextAvailableAt = next,
        )
    }

    internal fun backoffFor(attempt: Int): Duration {
        val cap = properties.maxBackoff.toMillis()
        var delay = properties.initialBackoff.toMillis().coerceAtMost(cap)
        repeat((attempt - 1).coerceAtLeast(0).coerceAtMost(30)) {
            if (delay < cap) delay = (delay * 2).coerceAtMost(cap)
        }
        return Duration.ofMillis(delay)
    }

    private companion object {
        const val ERROR_CLASS_LIMIT = 255
        const val ERROR_MESSAGE_LIMIT = 1000
    }
}
