package io.github.matheusvieirao.citewise.security

import org.springframework.security.oauth2.jwt.Jwt

/** The Keycloak client that owns this machine token; used to scope idempotency keys. */
fun Jwt.batchClientId(): String =
    getClaimAsString("azp")?.takeIf { it.isNotBlank() }
        ?: subject?.takeIf { it.isNotBlank() }
        ?: "unknown-batch-client"
