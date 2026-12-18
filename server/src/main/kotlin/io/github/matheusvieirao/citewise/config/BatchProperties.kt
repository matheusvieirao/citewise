package io.github.matheusvieirao.citewise.config

import jakarta.validation.constraints.Min
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated
import java.time.Duration

@Validated
@ConfigurationProperties(prefix = "citewise.batch")
data class BatchProperties(
    @field:Min(1)
    val maxAttempts: Int = 5,
    val initialBackoff: Duration = Duration.ofSeconds(2),
    val maxBackoff: Duration = Duration.ofMinutes(1),
    val sourceTtl: Duration = Duration.ofMinutes(30),
    @field:Min(1)
    val workerIntervalMs: Long = 2_000,
    @field:Min(1)
    val reconciliationIntervalMs: Long = 300_000,
    val reconciliationWindow: Duration = Duration.ofSeconds(60),
    @field:Min(1)
    val reconciliationBatchSize: Int = 100,
    @field:Min(1)
    val workerMaxJobsPerTick: Int = 100,
    val schedulingEnabled: Boolean = true,
) {
    init {
        require(initialBackoff > Duration.ZERO) { "citewise.batch.initial-backoff must be positive" }
        require(maxBackoff >= initialBackoff) { "citewise.batch.max-backoff must not be smaller than initial-backoff" }
        require(sourceTtl > Duration.ZERO) { "citewise.batch.source-ttl must be positive" }
        require(reconciliationWindow > Duration.ZERO) { "citewise.batch.reconciliation-window must be positive" }
    }
}
