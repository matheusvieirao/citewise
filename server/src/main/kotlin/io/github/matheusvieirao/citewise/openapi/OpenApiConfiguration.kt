package io.github.matheusvieirao.citewise.openapi

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.servers.Server
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenApiConfiguration {

    @Bean
    fun citewiseOpenApi(): OpenAPI =
        OpenAPI()
            .info(
                Info()
                    .title("Citewise API")
                    .version("v1")
                    .description(
                        "Deterministic document review for the fictional Northwind Residences. " +
                            "All documents, people, and tax identifiers in examples are fictional.",
                    ),
            )
            .servers(listOf(Server().url("/").description("Current host")))
}
