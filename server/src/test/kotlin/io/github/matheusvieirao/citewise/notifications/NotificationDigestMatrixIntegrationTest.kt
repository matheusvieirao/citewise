package io.github.matheusvieirao.citewise.notifications

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import io.github.matheusvieirao.citewise.admin.AdminAnalysisProfileService
import io.github.matheusvieirao.citewise.batch.BatchSubmissionService
import io.github.matheusvieirao.citewise.batch.BatchTestData
import io.github.matheusvieirao.citewise.batch.DocumentJobWorker
import io.github.matheusvieirao.citewise.batch.DocumentJobRepository
import io.github.matheusvieirao.citewise.batch.JobOutcome
import io.github.matheusvieirao.citewise.config.NotificationProperties
import io.github.matheusvieirao.citewise.contract.CreateSubscriptionRequest
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.contract.EnabledRuleUpdate
import io.github.matheusvieirao.citewise.contract.AnalysisChannel
import io.github.matheusvieirao.citewise.contract.RecipientGroupRequest
import io.github.matheusvieirao.citewise.contract.ReviewStatus
import io.github.matheusvieirao.citewise.contract.UpdateAnalysisProfileRequest
import io.github.matheusvieirao.citewise.review.DocumentReviewRepository
import io.github.matheusvieirao.citewise.review.DocumentReviewService
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Clock

@SpringBootTest
@Import(TestcontainersConfiguration::class, CapturingMailConfiguration::class)
class NotificationDigestMatrixIntegrationTest {

    @Autowired
    private lateinit var reviewService: DocumentReviewService

    @Autowired
    private lateinit var analysisProfiles: AdminAnalysisProfileService

    @Autowired
    private lateinit var admin: NotificationSubscriptionAdminService

    @Autowired
    private lateinit var outbox: NotificationOutboxRepository

    @Autowired
    private lateinit var dispatcher: NotificationOutboxDispatcher

    @Autowired
    private lateinit var capturingMail: CapturingMailGateway

    @Autowired
    private lateinit var notificationProperties: NotificationProperties

    @Autowired
    private lateinit var submissionService: BatchSubmissionService

    @Autowired
    private lateinit var worker: DocumentJobWorker

    @Autowired
    private lateinit var jobs: DocumentJobRepository

    @Autowired
    private lateinit var reviews: DocumentReviewRepository

    @Autowired
    private lateinit var clock: Clock

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @BeforeEach
    @AfterEach
    fun clean() {
        BatchTestData.clean(jdbcTemplate)
        capturingMail.reset()
    }

    @Test
    fun `trigger and visible flags combine independently into one digest per document per group`() {
        val both = group("Both flags", "both@northwind.example")
        subscribe(both, "INVALID_TAX_ID", trigger = true, visible = true)
        subscribe(both, "CITATION_INCOMPLETE", trigger = true, visible = true)

        val triggerHidden = group("Hidden trigger", "hidden-trigger@northwind.example")
        subscribe(triggerHidden, "INVALID_TAX_ID", trigger = true, visible = false)

        val visibleOnly = group("Visible only", "visible-only@northwind.example")
        subscribe(visibleOnly, "CITATION_INCOMPLETE", trigger = false, visible = true)

        val mixed = group("Mixed flags", "mixed@northwind.example")
        subscribe(mixed, "MISSING_REQUIRED_FIELD", trigger = true, visible = false)
        subscribe(mixed, "CITATION_INCOMPLETE", trigger = false, visible = true)

        val neither = group("Neither flag", "neither@northwind.example")
        subscribe(neither, "HEADER_INCONSISTENCY", trigger = false, visible = false)

        val request = multiFindingRequest()
        val reviewed = reviewService.review(request)
        assertEquals(
            setOf("INVALID_TAX_ID", "MISSING_REQUIRED_FIELD", "CITATION_INCOMPLETE", "HEADER_INCONSISTENCY"),
            reviewed.findings.map { it.code }.toSet(),
        )

        val queued = outbox.findAll().sortedBy { it.id }
        assertEquals(setOf(both, triggerHidden, mixed), queued.map { it.recipientGroupId }.toSet())
        assertEquals(3, queued.size, "one digest per document per triggered group, not per finding")
        assertTrue(queued.all { it.status == NotificationDeliveryStatus.PENDING })

        val bothRow = queued.single { it.recipientGroupId == both }
        assertTrue(bothRow.body.contains("INVALID_TAX_ID"))
        assertTrue(bothRow.body.contains("CITATION_INCOMPLETE"))
        assertTrue(bothRow.body.contains("§3, item II"))
        assertFalse(bothRow.body.contains("529.982.247-24"))
        assertTrue(bothRow.body.contains("***.***.***-**"))

        val hiddenRow = queued.single { it.recipientGroupId == triggerHidden }
        assertFalse(hiddenRow.body.contains("INVALID_TAX_ID"))
        assertFalse(hiddenRow.body.contains("MISSING_REQUIRED_FIELD"))
        assertFalse(hiddenRow.body.contains("529.982.247-24"))
        assertTrue(hiddenRow.body.contains("No findings from this review are visible to your group."))

        val mixedRow = queued.single { it.recipientGroupId == mixed }
        assertTrue(mixedRow.body.contains("CITATION_INCOMPLETE"))
        assertFalse(mixedRow.body.contains("MISSING_REQUIRED_FIELD"))
        assertFalse(mixedRow.body.contains("INVALID_TAX_ID"))

        val sent = dispatchAll()
        assertEquals(3, sent)
        assertEquals(3, capturingMail.messages.size)
        assertEquals(
            setOf(
                "both@northwind.example",
                "hidden-trigger@northwind.example",
                "mixed@northwind.example",
            ),
            capturingMail.messages.map { it.recipient }.toSet(),
        )
        assertTrue(capturingMail.messages.all { it.fromAddress == notificationProperties.fromAddress })
        assertTrue(capturingMail.messages.all { it.subject.startsWith("Citewise digest: RESIDENT_NOTICE") })
        assertTrue(outbox.findAll().all {
            it.status == NotificationDeliveryStatus.SENT && it.attempts == 1 && it.sentAt != null
        })
    }

    @Test
    fun `BATCH completion enqueues for a subscription while a dead-lettered failure does not`() {
        val successGroup = group("Batch success", "batch-success@northwind.example")
        subscribe(successGroup, "CITATION_INCOMPLETE", trigger = true, visible = true)
        val successId = submissionService.submit(
            "citewise-batch",
            "notify-batch-success",
            multiFindingRequest(),
        ).response.id
        assertEquals(0L, outbox.count())

        val due = jobs.findByDocumentId(successId)!!.availableAt
        val outcome = worker.processNextDue(due)!!
        assertEquals(JobOutcome.SUCCEEDED, outcome.outcome)
        val queued = outbox.findAllByDocumentId(successId)
        assertEquals(1, queued.size)
        assertEquals(successGroup, queued.single().recipientGroupId)
        assertTrue(queued.single().body.contains("CITATION_INCOMPLETE"))
        assertEquals(1, dispatchAll())
        assertEquals(listOf("batch-success@northwind.example"), capturingMail.messages.map { it.recipient })

        val failureGroup = group("Batch failure", "batch-failure@northwind.example")
        subscribe(failureGroup, "INVALID_TAX_ID", trigger = true, visible = true)
        val failureId = submissionService.submit(
            "citewise-batch",
            "notify-batch-failure",
            multiFindingRequest(),
        ).response.id
        val review = reviews.findById(failureId).orElseThrow()
        review.sourceCiphertext = "v1.broken.broken"
        reviews.saveAndFlush(review)
        var now = jobs.findByDocumentId(failureId)!!.availableAt
        var result: io.github.matheusvieirao.citewise.batch.JobProcessingResult
        do {
            result = worker.processNextDue(now)!!
            if (result.outcome == JobOutcome.RETRY_SCHEDULED) now = result.nextAvailableAt!!
        } while (result.outcome != JobOutcome.DEAD_LETTERED)
        assertEquals(0, outbox.findAllByDocumentId(failureId).size)
        assertEquals(ReviewStatus.FAILED, reviews.findById(failureId).orElseThrow().status)
    }

    @Test
    fun `an SMTP failure keeps the digest pending with backoff and a later attempt sends it once`() {
        val group = group("Retry mailbox", "retry@northwind.example")
        subscribe(group, "INVALID_TAX_ID", trigger = true, visible = true)
        reviewService.review(multiFindingRequest())
        val message = outbox.findAll().single()
        assertEquals(NotificationDeliveryStatus.PENDING, message.status)

        capturingMail.failure = IllegalStateException("local SMTP unavailable")
        val now = clock.instant()
        val failed = dispatcher.dispatchNextDue(now)!!
        assertEquals(NotificationDeliveryOutcome.RETRY_SCHEDULED, failed.outcome)
        assertEquals(1, failed.attempts)
        assertEquals(now.plus(notificationProperties.initialBackoff), failed.nextAvailableAt)
        assertNull(dispatcher.dispatchNextDue(now))
        val pending = outbox.findById(requireNotNull(message.id)).orElseThrow()
        assertEquals(NotificationDeliveryStatus.PENDING, pending.status)
        assertEquals(1, pending.attempts)
        assertEquals(IllegalStateException::class.java.name, pending.lastErrorClass)
        assertEquals("local SMTP unavailable", pending.lastErrorMessage)
        assertTrue(capturingMail.messages.isEmpty())

        capturingMail.failure = null
        val succeeded = dispatcher.dispatchNextDue(failed.nextAvailableAt!!)!!
        assertEquals(NotificationDeliveryOutcome.SENT, succeeded.outcome)
        assertEquals(2, succeeded.attempts)
        assertEquals(1, capturingMail.messages.size)
        val sent = outbox.findById(requireNotNull(message.id)).orElseThrow()
        assertEquals(NotificationDeliveryStatus.SENT, sent.status)
        assertEquals(2, sent.attempts)
        assertNotNull(sent.sentAt)
        assertNull(sent.lastErrorClass)
        assertNull(sent.lastErrorMessage)
        assertNull(dispatcher.dispatchNextDue(clock.instant().plusSeconds(5)))
    }

    @Test
    fun `a rule disabled in the analysis profile does not run or send even when subscribed`() {
        val group = group("Profile gate", "profile-gate@northwind.example")
        subscribe(group, "INVALID_TAX_ID", trigger = true, visible = true)
        val profile = analysisProfiles.list().single {
            it.documentType == DocumentType.RESIDENT_NOTICE && it.channel == AnalysisChannel.WEB
        }
        val original = profile.enabledRules.map { EnabledRuleUpdate(it.code, it.severityOverride) }
        try {
            analysisProfiles.update(
                profile.id,
                UpdateAnalysisProfileRequest(original.filterNot { it.code == "INVALID_TAX_ID" }),
            )
            val reviewed = reviewService.review(multiFindingRequest())
            assertFalse(reviewed.findings.any { it.code == "INVALID_TAX_ID" })
            assertTrue(reviewed.findings.any { it.code == "CITATION_INCOMPLETE" })
            assertEquals(0L, outbox.count())
        } finally {
            analysisProfiles.update(profile.id, UpdateAnalysisProfileRequest(original))
        }
    }

    private fun group(name: String, email: String): Long =
        admin.createGroup(RecipientGroupRequest(name, email)).id

    private fun subscribe(groupId: Long, ruleCode: String, trigger: Boolean, visible: Boolean) {
        admin.createSubscription(
            CreateSubscriptionRequest(
                recipientGroupId = groupId,
                ruleCode = ruleCode,
                trigger = trigger,
                visible = visible,
            ),
        )
    }

    private fun dispatchAll(): Int {
        var count = 0
        while (dispatcher.dispatchNextDue(clock.instant()) != null) count += 1
        return count
    }

    private fun multiFindingRequest(): DocumentSubmissionRequest {
        val type = DocumentType.RESIDENT_NOTICE
        val base = Fixtures.cleanText(type)
        val text = base
            .replace("Notice Type: Inspection Notice", "Notice Type:     ")
            .replace(
                "This fictional notice explains an inspection and refers to NHR Art. 30, §1.",
                "This fictional notice cites CPF 529.982.247-24 and refers to NHR Art. 30, §1. See §3, item II.",
            )
        val metadata = Fixtures.cleanMetadata(type).copy(propertyName = "Northwind Residences - Other Property")
        return Fixtures.cleanRequest(type).copy(text = text, metadata = metadata)
    }
}
