package io.github.matheusvieirao.citewise.error

import jakarta.servlet.http.HttpServletRequest
import jakarta.validation.ConstraintViolationException
import org.slf4j.LoggerFactory
import org.springframework.beans.TypeMismatchException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatusCode
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.HttpMediaTypeNotAcceptableException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.ErrorResponseException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingRequestHeaderException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.ServletRequestBindingException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.ServletWebRequest
import org.springframework.web.context.request.WebRequest
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.servlet.NoHandlerFoundException
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler
import org.springframework.web.servlet.resource.NoResourceFoundException

@RestControllerAdvice
class ApiExceptionHandler : ResponseEntityExceptionHandler() {

    private val log = LoggerFactory.getLogger(ApiExceptionHandler::class.java)

    @ExceptionHandler(RequestBodyTooLargeException::class)
    fun handleRequestBodyTooLarge(request: HttpServletRequest): ResponseEntity<Any> =
        problemResponse(
            kind = ProblemKind.REQUEST_TOO_LARGE,
            instance = request.requestURI,
            detail = "The request body exceeds the configured size limit.",
        )

    @ExceptionHandler(ConstraintViolationException::class)
    fun handleConstraintViolation(
        exception: ConstraintViolationException,
        request: HttpServletRequest,
    ): ResponseEntity<Any> {
        val errors = exception.constraintViolations.map {
            FieldViolation(field = it.propertyPath.toString(), message = it.message ?: "Invalid value")
        }
        return problemResponse(
            kind = ProblemKind.VALIDATION_FAILED,
            instance = request.requestURI,
            detail = "One or more request fields are invalid.",
            errors = errors,
        )
    }

    @ExceptionHandler(ResourceNotFoundException::class)
    fun handleResourceNotFound(
        exception: ResourceNotFoundException,
        request: HttpServletRequest,
    ): ResponseEntity<Any> = problemResponse(
        kind = ProblemKind.RESOURCE_NOT_FOUND,
        instance = request.requestURI,
        detail = exception.message ?: "No resource exists at this path.",
    )

    @ExceptionHandler(ResourceConflictException::class)
    fun handleResourceConflict(
        exception: ResourceConflictException,
        request: HttpServletRequest,
    ): ResponseEntity<Any> = problemResponse(
        kind = ProblemKind.RESOURCE_CONFLICT,
        instance = request.requestURI,
        detail = exception.message ?: "The resource conflicts with existing data.",
    )

    @ExceptionHandler(AdminValidationException::class)
    fun handleAdminValidation(
        exception: AdminValidationException,
        request: HttpServletRequest,
    ): ResponseEntity<Any> = problemResponse(
        kind = ProblemKind.VALIDATION_FAILED,
        instance = request.requestURI,
        detail = "One or more request fields are invalid.",
        errors = exception.violations,
    )

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(exception: Exception, request: HttpServletRequest): ResponseEntity<Any> {
        log.error(
            "Unhandled exception type={} method={} path={}",
            exception.javaClass.name,
            request.method,
            request.requestURI,
        )
        return problemResponse(
            kind = ProblemKind.INTERNAL_ERROR,
            instance = request.requestURI,
            detail = "An unexpected error occurred.",
        )
    }

    override fun handleExceptionInternal(
        exception: Exception,
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        val path = (request as? ServletWebRequest)?.request?.requestURI ?: "/"
        val kind = problemKindFor(exception, statusCode)
        val errors = fieldViolationsFor(exception)
        return problemResponse(
            kind = kind,
            instance = path,
            detail = detailFor(kind),
            errors = errors,
            extraHeaders = headers,
        )
    }

    private fun problemKindFor(exception: Exception, statusCode: HttpStatusCode): ProblemKind =
        when (exception) {
            is MethodArgumentNotValidException,
            is HandlerMethodValidationException,
            is MissingServletRequestParameterException,
            is ServletRequestBindingException,
            is TypeMismatchException,
            -> ProblemKind.VALIDATION_FAILED

            is HttpMessageNotReadableException -> ProblemKind.MALFORMED_REQUEST
            is NoResourceFoundException,
            is NoHandlerFoundException,
            -> ProblemKind.RESOURCE_NOT_FOUND

            is HttpRequestMethodNotSupportedException -> ProblemKind.METHOD_NOT_ALLOWED
            is HttpMediaTypeNotSupportedException -> ProblemKind.UNSUPPORTED_MEDIA_TYPE
            is HttpMediaTypeNotAcceptableException -> ProblemKind.NOT_ACCEPTABLE
            is ErrorResponseException -> when (statusCode.value()) {
                400 -> ProblemKind.BAD_REQUEST
                404 -> ProblemKind.RESOURCE_NOT_FOUND
                405 -> ProblemKind.METHOD_NOT_ALLOWED
                406 -> ProblemKind.NOT_ACCEPTABLE
                413 -> ProblemKind.REQUEST_TOO_LARGE
                415 -> ProblemKind.UNSUPPORTED_MEDIA_TYPE
                else -> if (statusCode.is5xxServerError) ProblemKind.INTERNAL_ERROR else ProblemKind.BAD_REQUEST
            }

            else -> if (statusCode.is5xxServerError) ProblemKind.INTERNAL_ERROR else ProblemKind.BAD_REQUEST
        }

    private fun detailFor(kind: ProblemKind): String =
        when (kind) {
            ProblemKind.VALIDATION_FAILED -> "One or more request fields are invalid."
            ProblemKind.MALFORMED_REQUEST -> "The request body is missing, malformed, or contains a value of the wrong type."
            ProblemKind.BAD_REQUEST -> "The request could not be processed."
            ProblemKind.UNAUTHENTICATED -> "Authentication is required to access this resource."
            ProblemKind.ACCESS_DENIED -> "The authenticated principal does not have the required authority."
            ProblemKind.RESOURCE_NOT_FOUND -> "No resource exists at this path."
            ProblemKind.METHOD_NOT_ALLOWED -> "The HTTP method is not supported for this endpoint."
            ProblemKind.NOT_ACCEPTABLE -> "The requested response media type is not available."
            ProblemKind.REQUEST_TOO_LARGE -> "The request body exceeds the configured size limit."
            ProblemKind.UNSUPPORTED_MEDIA_TYPE -> "The request media type is not supported. Use application/json."
            ProblemKind.RESOURCE_CONFLICT -> "The request conflicts with existing data."
            ProblemKind.INTERNAL_ERROR -> "An unexpected error occurred."
        }

    private fun fieldViolationsFor(exception: Exception): List<FieldViolation>? =
        when (exception) {
            is MethodArgumentNotValidException -> exception.bindingResult.fieldErrors.map {
                FieldViolation(field = it.field, message = it.defaultMessage ?: "Invalid value")
            }

            is MissingServletRequestParameterException -> listOf(
                FieldViolation(field = exception.parameterName, message = "Required request parameter is missing."),
            )

            is MissingRequestHeaderException -> listOf(
                FieldViolation(field = exception.headerName, message = "Required request header is missing."),
            )

            is TypeMismatchException -> listOf(
                FieldViolation(field = exception.propertyName ?: "request", message = "Value has the wrong type."),
            )

            is ServletRequestBindingException -> listOf(
                FieldViolation(field = "request", message = "Required request data is missing or invalid."),
            )

            else -> null
        }
}
