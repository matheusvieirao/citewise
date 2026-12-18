package io.github.matheusvieirao.citewise.rules.parser

import io.github.matheusvieirao.citewise.contract.DocumentMetadata
import io.github.matheusvieirao.citewise.contract.DocumentSubmissionRequest
import io.github.matheusvieirao.citewise.contract.DocumentType
import java.util.Locale

enum class DocumentSection {
    HEADER,
    BODY,
    SIGNATURES,
}

data class SectionSpan(
    val contentStart: Int,
    val contentEnd: Int,
)

data class ParsedField(
    val key: String,
    val label: String,
    val value: String?,
    val valueStart: Int,
    val valueEnd: Int,
    val lineStart: Int,
    val lineEnd: Int,
)

data class ParsedDocument(
    val documentType: DocumentType,
    val text: String,
    val metadata: DocumentMetadata?,
    val sections: Map<DocumentSection, SectionSpan>,
    val headerFields: List<ParsedField>,
    val signatureFields: List<ParsedField>,
) {
    fun section(section: DocumentSection): SectionSpan? = sections[section]

    fun fields(section: DocumentSection): List<ParsedField> =
        when (section) {
            DocumentSection.HEADER -> headerFields
            DocumentSection.SIGNATURES -> signatureFields
            DocumentSection.BODY -> emptyList()
        }

    /**
     * Returns the first labelled field in the section with a non-blank value.
     */
    fun field(section: DocumentSection, key: String): ParsedField? {
        val normalized = normalizeFieldKey(key)
        return fields(section).firstOrNull { it.key == normalized && it.value != null }
    }
}

/**
 * Lenient, offset-preserving parser for the fictional plain-text format.
 *
 * Section markers are lines whose trimmed value is HEADER, BODY, or
 * SIGNATURES (an optional trailing colon is accepted). Labelled fields are
 * "Label: value" lines inside HEADER or SIGNATURES. The parser never rewrites
 * the source: every derived span refers to the original character offsets.
 */
class DocumentParser {

    fun parse(request: DocumentSubmissionRequest): ParsedDocument =
        parse(request.documentType, request.text, request.metadata)

    fun parse(
        documentType: DocumentType,
        text: String,
        metadata: DocumentMetadata? = null,
    ): ParsedDocument {
        val lines = scanLines(text)
        val markerLines = lines.mapIndexedNotNull { index, line ->
            sectionMarker(line.text)?.let { index to it }
        }
        val sections = linkedMapOf<DocumentSection, SectionSpan>()
        markerLines.forEachIndexed { markerIndex, (lineIndex, section) ->
            val nextMarkerLine = markerLines.getOrNull(markerIndex + 1)?.first
            val contentStart = lines[lineIndex].nextStart
            val contentEnd = nextMarkerLine?.let { lines[it].start } ?: text.length
            if (!sections.containsKey(section)) {
                sections[section] = SectionSpan(contentStart, contentEnd.coerceAtLeast(contentStart))
            }
        }

        val headerFields = parseFields(
            lines = lines,
            text = text,
            span = sections[DocumentSection.HEADER],
        )
        val signatureFields = parseFields(
            lines = lines,
            text = text,
            span = sections[DocumentSection.SIGNATURES],
        )
        return ParsedDocument(
            documentType = documentType,
            text = text,
            metadata = metadata,
            sections = sections,
            headerFields = headerFields,
            signatureFields = signatureFields,
        )
    }

    private fun parseFields(
        lines: List<SourceLine>,
        text: String,
        span: SectionSpan?,
    ): List<ParsedField> {
        if (span == null) return emptyList()
        return lines.mapNotNull { line ->
            if (line.start < span.contentStart || line.start >= span.contentEnd) return@mapNotNull null
            parseField(line, text)
        }
    }

    private fun parseField(line: SourceLine, text: String): ParsedField? {
        val colon = line.text.indexOf(':')
        if (colon <= 0) return null
        val label = line.text.substring(0, colon).trim()
        if (!label.matches(FIELD_LABEL)) return null

        val rawAfterColon = line.text.substring(colon + 1)
        val leading = rawAfterColon.indexOfFirst { !it.isWhitespace() }
        val rawValue = rawAfterColon.trim()
        val value = rawValue.ifEmpty { null }
        val valueStart: Int
        val valueEnd: Int
        if (leading >= 0) {
            valueStart = line.start + colon + 1 + leading
            valueEnd = valueStart + rawValue.length
        } else {
            valueStart = (line.start + line.text.length).coerceAtMost(text.length)
            valueEnd = valueStart
        }
        return ParsedField(
            key = normalizeFieldKey(label),
            label = label,
            value = value,
            valueStart = valueStart,
            valueEnd = valueEnd,
            lineStart = line.start,
            lineEnd = line.end,
        )
    }
}

private val FIELD_LABEL = Regex("[A-Za-z][A-Za-z0-9 /()&-]{0,48}")
private val WHITESPACE = Regex("\\s+")

internal fun normalizeFieldKey(label: String): String =
    label.trim().lowercase(Locale.ROOT).replace(WHITESPACE, " ")

private data class SourceLine(
    val start: Int,
    val end: Int,
    val nextStart: Int,
    val text: String,
)

private fun scanLines(text: String): List<SourceLine> {
    val lines = mutableListOf<SourceLine>()
    var index = 0
    while (index < text.length) {
        var contentEnd = index
        while (contentEnd < text.length && text[contentEnd] != '\n' && text[contentEnd] != '\r') {
            contentEnd++
        }
        var nextStart = contentEnd
        if (nextStart < text.length) {
            nextStart += if (text[nextStart] == '\r' && nextStart + 1 < text.length && text[nextStart + 1] == '\n') {
                2
            } else {
                1
            }
        }
        lines += SourceLine(
            start = index,
            end = contentEnd,
            nextStart = nextStart,
            text = text.substring(index, contentEnd),
        )
        index = nextStart
    }
    return lines
}

private fun sectionMarker(line: String): DocumentSection? {
    val normalized = line.trim().removeSuffix(":").trim()
    return DocumentSection.entries.firstOrNull { it.name.equals(normalized, ignoreCase = true) }
}
