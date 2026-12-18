package io.github.matheusvieirao.citewise.security

import io.github.matheusvieirao.citewise.error.ProblemKind
import io.github.matheusvieirao.citewise.error.problemResponse
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.security.web.AuthenticationEntryPoint
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper

@Component
class RestAuthenticationEntryPoint(
    private val writer: SecurityProblemWriter,
) : AuthenticationEntryPoint {
    override fun commence(
        request: HttpServletRequest,
        response: HttpServletResponse,
        authException: AuthenticationException,
    ) {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
        writer.write(response, ProblemKind.UNAUTHENTICATED, request.requestURI)
    }
}

@Component
class RestAccessDeniedHandler(
    private val writer: SecurityProblemWriter,
) : AccessDeniedHandler {
    override fun handle(
        request: HttpServletRequest,
        response: HttpServletResponse,
        accessDeniedException: AccessDeniedException,
    ) {
        writer.write(response, ProblemKind.ACCESS_DENIED, request.requestURI)
    }
}

@Component
class SecurityProblemWriter(
    private val jsonMapper: JsonMapper,
) {
    fun write(response: HttpServletResponse, kind: ProblemKind, instance: String) {
        val detail = when (kind) {
            ProblemKind.UNAUTHENTICATED -> "Authentication is required to access this resource."
            ProblemKind.ACCESS_DENIED -> "The authenticated principal does not have the required authority."
            else -> error("Not a security problem kind: $kind")
        }
        val entity = problemResponse(kind = kind, instance = instance, detail = detail)
        response.status = kind.status.value()
        response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
        response.characterEncoding = Charsets.UTF_8.name()
        response.writer.write(jsonMapper.writeValueAsString(entity.body))
    }
}
