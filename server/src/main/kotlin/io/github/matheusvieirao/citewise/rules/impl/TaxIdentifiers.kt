package io.github.matheusvieirao.citewise.rules.impl

import java.util.Locale

enum class TaxIdKind {
    CPF,
    CNPJ,
}

data class TaxIdCandidate(
    val kind: TaxIdKind,
    val start: Int,
    val end: Int,
    val raw: String,
)

/**
 * Detection and validation of fictional CPF/CNPJ values.
 *
 * Numeric CNPJ uses the traditional module-11 algorithm. For the alphanumeric
 * format, the first 12 positions accept 0-9 and A-Z. Each character is mapped
 * to its ASCII code minus 48 before the same module-11 calculation; both check
 * digits remain numeric. Official vector: 12.ABC.345/01DE-35.
 */
object TaxIdentifiers {
    private const val CNPJ_BASE = "[0-9A-Za-z]"
    private val CNPJ_REGEX = Regex(
        "(?<![0-9A-Za-z])(?:$CNPJ_BASE{2}\\.?$CNPJ_BASE{3}\\.?$CNPJ_BASE{3}/?$CNPJ_BASE{4}-?\\d{2})(?![0-9A-Za-z])",
    )
    private val CPF_REGEX = Regex(
        "(?<![0-9A-Za-z])(?:\\d{3}\\.?\\d{3}\\.?\\d{3}-?\\d{2})(?![0-9A-Za-z])",
    )
    private val CNPJ_FIRST_WEIGHTS = intArrayOf(5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2)
    private val CNPJ_SECOND_WEIGHTS = intArrayOf(6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2)

    fun findCandidates(text: String): List<TaxIdCandidate> {
        val found = mutableListOf<TaxIdCandidate>()
        CNPJ_REGEX.findAll(text).forEach {
            found += TaxIdCandidate(TaxIdKind.CNPJ, it.range.first, it.range.last + 1, it.value)
        }
        CPF_REGEX.findAll(text).forEach {
            found += TaxIdCandidate(TaxIdKind.CPF, it.range.first, it.range.last + 1, it.value)
        }
        val result = mutableListOf<TaxIdCandidate>()
        var lastEnd = -1
        for (candidate in found.sortedWith(compareBy<TaxIdCandidate>({ it.start }, { -(it.end - it.start) }))) {
            if (candidate.start >= lastEnd) {
                result += candidate
                lastEnd = candidate.end
            }
        }
        return result
    }

    fun isValid(raw: String): Boolean {
        val normalized = raw.filter { it.isLetterOrDigit() }.uppercase(Locale.ROOT)
        if (normalized.isEmpty()) return false
        if (normalized.toSet().size == 1) return false
        return when (normalized.length) {
            11 -> normalized.all { it.isDigit() } && isValidCpf(normalized)
            14 -> normalized.dropLast(2).all { it.isDigit() || it in 'A'..'Z' } &&
                normalized.takeLast(2).all { it.isDigit() } &&
                isValidCnpj(normalized)

            else -> false
        }
    }

    fun mask(raw: String): String = raw.map { if (it.isLetterOrDigit()) '*' else it }.joinToString("")

    private fun isValidCpf(digits: String): Boolean {
        val first = checkDigit(digits, intArrayOf(10, 9, 8, 7, 6, 5, 4, 3, 2), offset = 0)
        val second = checkDigit(digits, intArrayOf(11, 10, 9, 8, 7, 6, 5, 4, 3, 2), offset = 0)
        return digits[9].digitToInt() == first && digits[10].digitToInt() == second
    }

    private fun isValidCnpj(normalized: String): Boolean {
        val first = cnpjCheckDigit(normalized.substring(0, 12), CNPJ_FIRST_WEIGHTS)
        val second = cnpjCheckDigit(normalized.substring(0, 12) + first, CNPJ_SECOND_WEIGHTS)
        return normalized[12].digitToInt() == first && normalized[13].digitToInt() == second
    }

    private fun checkDigit(digits: String, weights: IntArray, offset: Int): Int {
        val sum = weights.indices.sumOf { digits[offset + it].digitToInt() * weights[it] }
        val remainder = sum % 11
        return if (remainder < 2) 0 else 11 - remainder
    }

    private fun cnpjCheckDigit(value: String, weights: IntArray): Int {
        val sum = weights.indices.sumOf { index ->
            (value[index].code - 48) * weights[index]
        }
        val remainder = sum % 11
        return if (remainder < 2) 0 else 11 - remainder
    }
}
