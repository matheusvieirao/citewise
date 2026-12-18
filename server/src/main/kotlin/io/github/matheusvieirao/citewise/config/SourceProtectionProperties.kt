package io.github.matheusvieirao.citewise.config

import jakarta.validation.constraints.NotBlank
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated

@Validated
@ConfigurationProperties(prefix = "citewise.source-protection")
data class SourceProtectionProperties(
    @field:NotBlank(message = "citewise.source-protection.encryption-key is required")
    val encryptionKey: String = "",
)
