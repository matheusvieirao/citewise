package io.github.matheusvieirao.citewise.notifications

import io.github.matheusvieirao.citewise.review.DocumentFindingEntity
import io.github.matheusvieirao.citewise.review.DocumentReviewEntity
import io.github.matheusvieirao.citewise.rules.RuleCode
import org.springframework.stereotype.Component

data class DigestContent(
    val subject: String,
    val body: String,
)

@Component
class NotificationDigestBuilder {
    fun build(
        review: DocumentReviewEntity,
        findings: List<DocumentFindingEntity>,
        visibleRuleCodes: Set<RuleCode>,
    ): DigestContent {
        val visible = findings
            .sortedBy { it.position }
            .filter { finding ->
                val code = runCatching { RuleCode.valueOf(finding.ruleCode) }.getOrNull()
                code != null && code in visibleRuleCodes
            }
        val subject = "Citewise digest: ${review.documentType} ${review.id}"
        val body = buildString {
            appendLine("Citewise review digest")
            appendLine()
            appendLine("Document type: ${review.documentType}")
            appendLine("Review ID: ${review.id}")
            review.propertyName?.let { appendLine("Property: $it") }
            appendLine("Submitted at: ${review.submittedAt}")
            review.completedAt?.let { appendLine("Completed at: $it") }
            appendLine()
            if (visible.isEmpty()) {
                appendLine("No findings from this review are visible to your group.")
            } else {
                appendLine("Visible findings:")
                for (finding in visible) {
                    appendLine("- [${finding.severity}] ${finding.ruleCode} (offset ${finding.startOffset}-${finding.endOffset})")
                    appendLine("  ${finding.message}")
                    appendLine("  Excerpt: ${finding.excerpt}")
                    if (finding.suggestions.isNotEmpty()) {
                        appendLine("  Suggestions: ${finding.suggestions.joinToString("; ")}")
                    }
                }
            }
        }
        return DigestContent(subject = subject, body = body.trimEnd() + "\n")
    }
}
