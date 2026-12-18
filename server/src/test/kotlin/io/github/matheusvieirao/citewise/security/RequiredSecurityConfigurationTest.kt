package io.github.matheusvieirao.citewise.security

import io.github.matheusvieirao.citewise.config.SecurityProperties
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration

class RequiredSecurityConfigurationTest {

    private val runner = ApplicationContextRunner()
        .withUserConfiguration(PropertiesConfiguration::class.java)

    @Test
    fun `missing issuer URI makes the context fail fast`() {
        runner
            .withPropertyValues("citewise.security.jwk-set-uri=http://localhost:8081/realms/citewise/protocol/openid-connect/certs")
            .run { context ->
                assertNotNull(context.startupFailure)
                assertTrue(
                    causeChain(context.startupFailure).contains("citewise.security.issuer-uri"),
                    "Failure should name the missing property; actual: ${causeChain(context.startupFailure)}",
                )
            }
    }

    @Test
    fun `blank or non-http JWK URI makes the context fail fast`() {
        runner
            .withPropertyValues(
                "citewise.security.issuer-uri=http://localhost:8081/realms/citewise",
                "citewise.security.jwk-set-uri=not-a-url",
            )
            .run { context ->
                assertNotNull(context.startupFailure)
                assertTrue(
                    causeChain(context.startupFailure).contains("citewise.security.jwk-set-uri"),
                    "Failure should name the invalid property; actual: ${causeChain(context.startupFailure)}",
                )
            }
    }

    @Test
    fun `both required security URLs allow the properties context to start`() {
        runner
            .withPropertyValues(
                "citewise.security.issuer-uri=http://localhost:8081/realms/citewise",
                "citewise.security.jwk-set-uri=http://localhost:8081/realms/citewise/protocol/openid-connect/certs",
            )
            .run { context ->
                assertNull(context.startupFailure)
                val properties = context.getBean(SecurityProperties::class.java)
                assertTrue(properties.issuerUri.endsWith("/realms/citewise"))
                assertTrue(properties.jwkSetUri.endsWith("/protocol/openid-connect/certs"))
            }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SecurityProperties::class)
    class PropertiesConfiguration

    private fun causeChain(failure: Throwable?): String =
        generateSequence(failure) { it.cause }
            .joinToString(separator = " | ") { "${it.javaClass.name}: ${it.message}" }
}
