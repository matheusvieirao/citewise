package io.github.matheusvieirao.citewise.review

import jakarta.persistence.AttributeConverter
import jakarta.persistence.Converter
import tools.jackson.databind.json.JsonMapper

/**
 * Stores suggestions as a compact JSON string in the finding row. Keeping the
 * list in the same row avoids an extra collection query (and its N+1 risk)
 * while preserving ordering.
 */
@Converter
class StringListJsonConverter : AttributeConverter<List<String>, String> {
    override fun convertToDatabaseColumn(attribute: List<String>?): String {
        if (attribute.isNullOrEmpty()) return "[]"
        return MAPPER.writeValueAsString(attribute)
    }

    override fun convertToEntityAttribute(dbData: String?): List<String> {
        if (dbData.isNullOrBlank()) return emptyList()
        val decoded = MAPPER.readValue(dbData, Array<String>::class.java) ?: return emptyList()
        return decoded.toList()
    }

    private companion object {
        val MAPPER: JsonMapper = JsonMapper.builder().build()
    }
}
