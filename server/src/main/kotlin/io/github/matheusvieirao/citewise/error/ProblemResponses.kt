package io.github.matheusvieirao.citewise.error

import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import java.net.URI

data class FieldViolation(
    val field: String,
    val message: String,
)

fun problemResponse(
    kind: ProblemKind,
    instance: String,
    detail: String,
    errors: List<FieldViolation>? = null,
    extraHeaders: HttpHeaders = HttpHeaders(),
): ResponseEntity<Any> {
    val problem = ProblemDetail.forStatusAndDetail(kind.status, detail)
    problem.type = kind.type
    problem.title = kind.title
    problem.instance = URI.create(instance)
    problem.setProperty("code", kind.code)
    if (!errors.isNullOrEmpty()) {
        problem.setProperty("errors", errors.sortedWith(compareBy(FieldViolation::field, FieldViolation::message)))
    }

    val headers = HttpHeaders().apply { putAll(extraHeaders) }
    headers.contentType = MediaType.APPLICATION_PROBLEM_JSON
    return ResponseEntity(problem, headers, kind.status)
}
