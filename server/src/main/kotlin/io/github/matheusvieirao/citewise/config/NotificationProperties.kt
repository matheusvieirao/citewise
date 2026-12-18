package io.github.matheusvieirao.citewise.config

import jakarta.validation.constraints.Email
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.time.Duration

@Validated
@ConfigurationProperties(prefix = "citewise.notifications")
data class NotificationProperties(
    @field:NotBlank(message = "citewise.notifications.from-address is required")
    @field:Email(message = "citewise.notifications.from-address must be a valid e-mail address")
    val fromAddress: String = "no-reply@citewise.example.invalid",
    @field:Min(1)
    val maxAttempts: Int = 5,
    val initialBackoff: Duration = Duration.ofSeconds(2),
    val maxBackoff: Duration = Duration.ofMinutes(1),
    @field:Min(1)
    val dispatchIntervalMs: Long = 2_000,
    @field:Min(1)
    val maxMessagesPerTick: Int = 100,
) {
    init {
        require(initialBackoff > Duration.ZERO) { "citewise.notifications.initial-backoff must be positive" }
        require(maxBackoff >= initialBackoff) {
            "citewise.notifications.max-backoff must not be smaller than initial-backoff"
        }
    }
}
