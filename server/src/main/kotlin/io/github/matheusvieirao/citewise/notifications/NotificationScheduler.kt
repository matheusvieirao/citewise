package io.github.matheusvieirao.citewise.notifications

import io.github.matheusvieirao.citewise.config.NotificationProperties
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Clock

@Component
@ConditionalOnProperty(
    prefix = "citewise.scheduling",
    name = ["enabled"],
    havingValue = "true",
    matchIfMissing = true,
)
class NotificationScheduler(
    private val dispatcher: NotificationOutboxDispatcher,
    private val properties: NotificationProperties,
    private val clock: Clock,
) {
    @Scheduled(
        fixedDelayString = "\${citewise.notifications.dispatch-interval-ms:2000}",
        initialDelayString = "\${citewise.notifications.dispatch-interval-ms:2000}",
    )
    fun drainOutbox() {
        var dispatched = 0
        while (dispatched < properties.maxMessagesPerTick) {
            dispatcher.dispatchNextDue(clock.instant()) ?: break
            dispatched += 1
        }
    }
}
