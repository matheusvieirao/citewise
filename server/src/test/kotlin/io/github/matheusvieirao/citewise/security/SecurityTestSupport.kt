package io.github.matheusvieirao.citewise.security

import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.web.servlet.request.RequestPostProcessor

fun analystJwt(): RequestPostProcessor =
    jwt().authorities(SimpleGrantedAuthority("ROLE_ANALYST"))

fun adminJwt(): RequestPostProcessor =
    jwt().authorities(SimpleGrantedAuthority("ROLE_ADMIN"))

fun batchJwt(clientId: String = "citewise-batch"): RequestPostProcessor =
    jwt()
        .jwt { jwtBuilder -> jwtBuilder.claim("azp", clientId) }
        .authorities(SimpleGrantedAuthority("SCOPE_documents:submit"))

fun authenticatedWithoutAuthorities(): RequestPostProcessor = jwt()
