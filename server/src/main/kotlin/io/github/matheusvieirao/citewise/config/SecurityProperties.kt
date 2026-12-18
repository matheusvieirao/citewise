package io.github.matheusvieirao.citewise.config

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated

/**
 * Required OAuth2 Resource Server configuration. Both values are supplied as
 * environment variables in deployment; the empty defaults exist only so that
 * validation reports the missing property clearly and startup fails fast.
 */
@Validated
@ConfigurationProperties(prefix = "citewise.security")
data class SecurityProperties(
    @field:NotBlank(message = "citewise.security.issuer-uri is required")
    @field:Pattern(regexp = "^https?://.+", message = "citewise.security.issuer-uri must be an http(s) URL")
    val issuerUri: String = "",
    @field:NotBlank(message = "citewise.security.jwk-set-uri is required")
    @field:Pattern(regexp = "^https?://.+", message = "citewise.security.jwk-set-uri must be an http(s) URL")
    val jwkSetUri: String = "",
)
