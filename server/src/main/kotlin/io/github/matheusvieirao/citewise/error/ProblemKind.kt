package io.github.matheusvieirao.citewise.error

import org.springframework.http.HttpStatus
import java.net.URI

enum class ProblemKind(
    val code: String,
    val type: URI,
    val title: String,
    val status: HttpStatus,
) {
    VALIDATION_FAILED(
        code = "VALIDATION_FAILED",
        type = URI.create("urn:citewise:problem:validation-failed"),
        title = "Request validation failed",
        status = HttpStatus.BAD_REQUEST,
    ),
    MALFORMED_REQUEST(
        code = "MALFORMED_REQUEST",
        type = URI.create("urn:citewise:problem:malformed-request"),
        title = "Malformed request",
        status = HttpStatus.BAD_REQUEST,
    ),
    BAD_REQUEST(
        code = "BAD_REQUEST",
        type = URI.create("urn:citewise:problem:bad-request"),
        title = "Bad request",
        status = HttpStatus.BAD_REQUEST,
    ),
    UNAUTHENTICATED(
        code = "UNAUTHENTICATED",
        type = URI.create("urn:citewise:problem:unauthenticated"),
        title = "Authentication required",
        status = HttpStatus.UNAUTHORIZED,
    ),
    ACCESS_DENIED(
        code = "ACCESS_DENIED",
        type = URI.create("urn:citewise:problem:access-denied"),
        title = "Access denied",
        status = HttpStatus.FORBIDDEN,
    ),
    RESOURCE_NOT_FOUND(
        code = "RESOURCE_NOT_FOUND",
        type = URI.create("urn:citewise:problem:resource-not-found"),
        title = "Resource not found",
        status = HttpStatus.NOT_FOUND,
    ),
    METHOD_NOT_ALLOWED(
        code = "METHOD_NOT_ALLOWED",
        type = URI.create("urn:citewise:problem:method-not-allowed"),
        title = "Method not allowed",
        status = HttpStatus.METHOD_NOT_ALLOWED,
    ),
    NOT_ACCEPTABLE(
        code = "NOT_ACCEPTABLE",
        type = URI.create("urn:citewise:problem:not-acceptable"),
        title = "Not acceptable",
        status = HttpStatus.NOT_ACCEPTABLE,
    ),
    REQUEST_TOO_LARGE(
        code = "REQUEST_TOO_LARGE",
        type = URI.create("urn:citewise:problem:request-too-large"),
        title = "Request body too large",
        status = HttpStatus.CONTENT_TOO_LARGE,
    ),
    UNSUPPORTED_MEDIA_TYPE(
        code = "UNSUPPORTED_MEDIA_TYPE",
        type = URI.create("urn:citewise:problem:unsupported-media-type"),
        title = "Unsupported media type",
        status = HttpStatus.UNSUPPORTED_MEDIA_TYPE,
    ),
    RESOURCE_CONFLICT(
        code = "RESOURCE_CONFLICT",
        type = URI.create("urn:citewise:problem:resource-conflict"),
        title = "Resource conflict",
        status = HttpStatus.CONFLICT,
    ),
    INTERNAL_ERROR(
        code = "INTERNAL_ERROR",
        type = URI.create("urn:citewise:problem:internal-error"),
        title = "Internal server error",
        status = HttpStatus.INTERNAL_SERVER_ERROR,
    ),
}
