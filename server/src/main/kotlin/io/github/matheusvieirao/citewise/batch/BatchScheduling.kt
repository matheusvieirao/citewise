package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.config.BatchProperties
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Component
import java.time.Clock

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "citewise.batch", name = ["scheduling-enabled"], havingValue = "true", matchIfMissing = true)
class BatchSchedulingConfiguration

@Component
@ConditionalOnProperty(prefix = "citewise.batch", name = ["scheduling-enabled"], havingValue = "true", matchIfMissing = true)
class BatchScheduler(
    private val worker: DocumentJobWorker,
    private val sourceRetention: SourceRetentionService,
    private val reconciliation: ReconciliationService,
    private val properties: BatchProperties,
    private val clock: Clock,
) {
    @Scheduled(
        fixedDelayString = "\${citewise.batch.worker-interval-ms:2000}",
        initialDelayString = "\${citewise.batch.worker-interval-ms:2000}",
    )
    fun drainJobs() {
        val now = clock.instant()
        try {
            var processed = 0
            while (processed < properties.workerMaxJobsPerTick) {
                worker.processNextDue(now) ?: break
                processed += 1
            }
        } finally {
            sourceRetention.purgeExpired(clock.instant())
        }
    }

    @Scheduled(
        fixedDelayString = "\${citewise.batch.reconciliation-interval-ms:300000}",
        initialDelayString = "\${citewise.batch.reconciliation-interval-ms:300000}",
    )
    fun reconcile() {
        reconciliation.reconcile(clock.instant())
    }
}
