package io.github.matheusvieirao.citewise.security

import io.github.matheusvieirao.citewise.TestcontainersConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.HttpMethod
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.test.web.servlet.request.RequestPostProcessor
import org.springframework.web.bind.annotation.RequestMethod
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerMapping
import org.springframework.web.servlet.mvc.method.RequestMappingInfo
import tools.jackson.databind.json.JsonMapper

/**
 * Discovers every handler-backed endpoint (MVC controllers and Actuator) and
 * probes it without a token. A new endpoint under an unclassified path makes
 * this test fail; a new endpoint under a granted prefix is probed too, so an
 * accidentally public rule would fail the 401/403 expectations.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration::class)
class EndpointAccessMatrixTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Autowired
    private lateinit var handlerMappings: List<HandlerMapping>

    @Test
    fun `every registered endpoint requires authentication except explicit public allow-list`() {
        val endpoints = discoveredEndpoints()
        assertRepresentativeEndpointsWereDiscovered(endpoints)
        assertTrue(endpoints.any { accessTier(it.path) == AccessTier.PUBLIC })
        assertTrue(endpoints.any { accessTier(it.path) == AccessTier.USER })
        assertTrue(endpoints.any { accessTier(it.path) == AccessTier.ADMIN })
        assertTrue(endpoints.any { accessTier(it.path) == AccessTier.MACHINE })

        for (endpoint in endpoints) {
            val response = mockMvc.perform(requestFor(endpoint)).andReturn().response
            if (accessTier(endpoint.path) == AccessTier.PUBLIC) {
                assertNotEquals(401, response.status, "${endpoint.method} ${endpoint.path} is explicitly public")
                assertNotEquals(403, response.status, "${endpoint.method} ${endpoint.path} is explicitly public")
            } else {
                assertEquals(
                    401,
                    response.status,
                    "${endpoint.method} ${endpoint.path} must reject an unauthenticated request",
                )
                assertTrue(
                    response.contentType.orEmpty().startsWith("application/problem+json"),
                    "${endpoint.method} ${endpoint.path} must use Problem Details",
                )
                val body = jsonMapper.readValue(response.contentAsByteArray, Map::class.java) as Map<*, *>
                assertEquals("UNAUTHENTICATED", body["code"], "${endpoint.method} ${endpoint.path} problem code")
            }
        }
    }

    @Test
    fun `a wrong role gets 403 on every protected registered endpoint`() {
        val endpoints = discoveredEndpoints()
        assertRepresentativeEndpointsWereDiscovered(endpoints)

        for (endpoint in endpoints) {
            for (wrongPrincipal in wrongPrincipalsFor(accessTier(endpoint.path))) {
                val response = mockMvc.perform(requestFor(endpoint).with(wrongPrincipal)).andReturn().response
                assertEquals(
                    403,
                    response.status,
                    "${endpoint.method} ${endpoint.path} accepted a wrong-role or wrong-scope principal",
                )
                assertTrue(
                    response.contentType.orEmpty().startsWith("application/problem+json"),
                    "${endpoint.method} ${endpoint.path} must use Problem Details for 403",
                )
                val body = jsonMapper.readValue(response.contentAsByteArray, Map::class.java) as Map<*, *>
                assertEquals("ACCESS_DENIED", body["code"], "${endpoint.method} ${endpoint.path} problem code")
            }
        }
    }

    @Test
    fun `an unknown endpoint path is rejected by the policy classifier instead of silently passing`() {
        val exception = assertThrows(AssertionError::class.java) {
            accessTier("/api/v1/unclassified-probe")
        }
        assertTrue(exception.message.orEmpty().contains("Unclassified endpoint"))
    }

    private fun discoveredEndpoints(): List<Endpoint> {
        val endpoints = linkedSetOf<Endpoint>()
        for (mapping in handlerMappings) {
            val getter = mapping.javaClass.methods.firstOrNull {
                it.name == "getHandlerMethods" && it.parameterCount == 0
            } ?: continue
            @Suppress("UNCHECKED_CAST")
            val handlerMethods = getter.invoke(mapping) as? Map<RequestMappingInfo, HandlerMethod> ?: continue
            for ((info, handler) in handlerMethods) {
                if (handler.beanType.name.endsWith("BasicErrorController")) continue
                if (info.patternValues.any { it == "/error" }) continue
                val methods = info.methodsCondition.methods
                if (methods.isEmpty()) {
                    throw AssertionError("Endpoint mapping without an explicit HTTP method: $info")
                }
                for (pattern in info.patternValues) {
                    val path = concretePath(pattern)
                    for (method in methods) {
                        endpoints += Endpoint(method, path)
                    }
                }
            }
        }
        return endpoints.sortedWith(compareBy({ it.path }, { it.method.name }))
    }

    private fun assertRepresentativeEndpointsWereDiscovered(endpoints: List<Endpoint>) {
        assertTrue(endpoints.any { it.method == RequestMethod.POST && it.path == "/api/v1/documents" })
        assertTrue(endpoints.any { it.method == RequestMethod.GET && it.path == "/api/v1/documents/1" })
        assertTrue(endpoints.any { it.method == RequestMethod.PUT && it.path == "/api/v1/admin/analysis-profiles/1" })
        assertTrue(endpoints.any { it.method == RequestMethod.POST && it.path == "/api/v1/batch/documents" })
        assertTrue(endpoints.any { it.method == RequestMethod.GET && it.path == "/api/v1/batch/documents/1" })
        assertTrue(endpoints.any { it.path == "/v3/api-docs" })
        assertTrue(endpoints.any { it.path == "/actuator/health" })
        assertTrue(endpoints.any { it.path == "/actuator" })
    }

    private fun wrongPrincipalsFor(tier: AccessTier): List<RequestPostProcessor> = when (tier) {
        AccessTier.PUBLIC -> emptyList()
        AccessTier.USER -> listOf(batchJwt())
        AccessTier.ADMIN -> listOf(analystJwt(), batchJwt())
        AccessTier.MACHINE -> listOf(analystJwt(), adminJwt())
    }

    private fun accessTier(path: String): AccessTier = when {
        path == "/actuator/health" || path.startsWith("/actuator/health/") -> AccessTier.PUBLIC
        path == "/v3/api-docs" || path == "/v3/api-docs.yaml" ||
            path.startsWith("/v3/api-docs/") || path == "/swagger-ui.html" ||
            path.startsWith("/swagger-ui/") || path.startsWith("/webjars/") -> AccessTier.PUBLIC

        path == "/actuator" || path.startsWith("/actuator/") -> AccessTier.ADMIN
        path.startsWith("/api/v1/admin/") -> AccessTier.ADMIN
        path.startsWith("/api/v1/batch/") -> AccessTier.MACHINE
        path == "/api/v1/documents" || path.startsWith("/api/v1/documents/") -> AccessTier.USER
        else -> throw AssertionError(
            "Unclassified endpoint $path. Add it to the security policy and this deny-by-default matrix.",
        )
    }

    private fun requestFor(endpoint: Endpoint) =
        request(HttpMethod.valueOf(endpoint.method.name), endpoint.path)

    private fun concretePath(pattern: String): String = pattern
        .replace("/**", "/probe")
        .replace(Regex("\\{\\*[^}]+}"), "probe")
        .replace(Regex("\\{[^}]+}"), "1")

    private data class Endpoint(val method: RequestMethod, val path: String)

    private enum class AccessTier {
        PUBLIC,
        USER,
        ADMIN,
        MACHINE,
    }
}
