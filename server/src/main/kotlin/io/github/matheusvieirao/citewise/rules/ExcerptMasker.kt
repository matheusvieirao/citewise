package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.rules.impl.TaxIdentifiers
import io.github.matheusvieirao.citewise.rules.parser.ParsedDocument
import io.github.matheusvieirao.citewise.rules.parser.ParsedField

object ExcerptMasker {
    const val MAX_EXCERPT_LENGTH: Int = 120
    private val WHITESPACE = Regex("\\s+")
    private val PERSON_NAME_FIELD_KEYS = setOf(
        "tenant",
        "recipient",
        "resident",
        "submitted by",
        "prepared by",
    )

    fun excerpt(document: ParsedDocument, start: Int, end: Int): String {
        if (start == end) return ""
        val raw = document.text.substring(start, end)
        return sanitize(raw, sensitiveNames(document))
    }

    fun sanitize(raw: String, sensitiveNames: List<String> = emptyList()): String {
        var masked = raw.replace(WHITESPACE, " ").trim()
        masked = maskTaxIds(masked)
        for (name in sensitiveNames.sortedByDescending { it.length }) {
            if (name.length >= 3) {
                masked = masked.replace(name, "[PERSON]", ignoreCase = true)
            }
        }
        return if (masked.length <= MAX_EXCERPT_LENGTH) {
            masked
        } else {
            masked.take(MAX_EXCERPT_LENGTH - 3).trimEnd() + "..."
        }
    }

    private fun maskTaxIds(value: String): String {
        val candidates = TaxIdentifiers.findCandidates(value)
        if (candidates.isEmpty()) return value
        return buildString {
            var cursor = 0
            for (candidate in candidates) {
                append(value, cursor, candidate.start)
                append(TaxIdentifiers.mask(candidate.raw))
                cursor = candidate.end
            }
            append(value, cursor, value.length)
        }
    }

    private fun sensitiveNames(document: ParsedDocument): List<String> =
        (document.headerFields + document.signatureFields)
            .filter { it.key in PERSON_NAME_FIELD_KEYS }
            .mapNotNull(ParsedField::value)
            .distinct()
}
