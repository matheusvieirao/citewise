package io.github.matheusvieirao.citewise.config

import jakarta.validation.constraints.Min
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.validation.annotation.Validated

@Validated
@ConfigurationProperties(prefix = "citewise.http")
data class HttpProperties(
    @field:Min(1)
    val maxRequestBytes: Int = 262_144,
)
