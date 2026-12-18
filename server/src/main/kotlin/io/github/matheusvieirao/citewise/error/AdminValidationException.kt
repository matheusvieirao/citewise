package io.github.matheusvieirao.citewise.error

class AdminValidationException(
    val violations: List<FieldViolation>,
) : RuntimeException("One or more request fields are invalid.")
