package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.config.SourceProtectionProperties
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration

class RequiredSourceProtectionConfigurationTest {

    private val runner = ApplicationContextRunner()
        .withUserConfiguration(PropertiesConfiguration::class.java)

    @Test
    fun `missing source encryption key fails context startup`() {
        runner.run { context ->
            assertNotNull(context.startupFailure)
        }
    }

    @Test
    fun `a configured key binds`() {
        runner
            .withPropertyValues("citewise.source-protection.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
            .run { context ->
                assertNull(context.startupFailure)
                assertNotNull(context.getBean(SourceProtectionProperties::class.java).encryptionKey)
            }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(SourceProtectionProperties::class)
    class PropertiesConfiguration
}
