package io.github.matheusvieirao.citewise.rules

import io.github.matheusvieirao.citewise.contract.FindingSeverity

/**
 * Every finding code is also a rule identifier for analysis profiles and
 * notification subscriptions.
 */
enum class RuleCode(
    val defaultSeverity: FindingSeverity,
    val summary: String,
) {
    AMOUNT_WORDS_MISMATCH(
        FindingSeverity.ERROR,
        "Numeric amount disagrees with the amount in words that follows it.",
    ),
    INVALID_TAX_ID(
        FindingSeverity.ERROR,
        "CPF or CNPJ fails check-digit validation, including alphanumeric CNPJ.",
    ),
    MISSING_REQUIRED_FIELD(
        FindingSeverity.ERROR,
        "A type-specific required HEADER field is absent or blank.",
    ),
    INVALID_DATE(
        FindingSeverity.ERROR,
        "Date is impossible or outside the HEADER reporting period.",
    ),
    CITATION_NOT_FOUND(
        FindingSeverity.ERROR,
        "Cited NHR clause does not exist in the catalog.",
    ),
    CITATION_REPEALED(
        FindingSeverity.WARNING,
        "Cited NHR clause is repealed; a replacement is suggested.",
    ),
    CITATION_INCOMPLETE(
        FindingSeverity.WARNING,
        "Citation omits part of its path; up to three catalog candidates are suggested.",
    ),
    HEADER_INCONSISTENCY(
        FindingSeverity.WARNING,
        "HEADER property or reporting period differs from SIGNATURES or request metadata.",
    ),
}
