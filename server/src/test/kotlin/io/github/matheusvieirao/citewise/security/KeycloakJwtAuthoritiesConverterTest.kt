package io.github.matheusvieirao.citewise.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.security.oauth2.jwt.Jwt

class KeycloakJwtAuthoritiesConverterTest {

    private val converter = KeycloakJwtAuthoritiesConverter()

    @Test
    fun `scopes become SCOPE authorities and realm roles become ROLE authorities`() {
        val jwt = jwt(
            claims = mapOf(
                "scope" to "documents:submit",
                "realm_access" to mapOf("roles" to listOf("ANALYST", "ADMIN")),
            ),
        )

        assertEquals(
            setOf("SCOPE_documents:submit", "ROLE_ANALYST", "ROLE_ADMIN"),
            converter.convert(jwt).map { it.authority }.filterNotNull().toSet(),
        )
    }

    @Test
    fun `a machine scope alone does not create a user role authority`() {
        val authorities = converter.convert(
            jwt(claims = mapOf("scope" to "documents:submit")),
        ).map { it.authority }.filterNotNull().toSet()

        assertEquals(setOf("SCOPE_documents:submit"), authorities)
        assertTrue(authorities.none { it.startsWith("ROLE_") })
    }

    @Test
    fun `a user realm role alone does not create the machine scope`() {
        val authorities = converter.convert(
            jwt(claims = mapOf("realm_access" to mapOf("roles" to listOf("ANALYST")))),
        ).map { it.authority }.filterNotNull().toSet()

        assertEquals(setOf("ROLE_ANALYST"), authorities)
        assertTrue(authorities.none { it.startsWith("SCOPE_") })
    }

    @Test
    fun `unexpected realm access shapes are ignored without throwing`() {
        val malformedRoles = jwt(claims = mapOf("realm_access" to mapOf("roles" to "ANALYST")))
        val malformedRealm = jwt(claims = mapOf("realm_access" to "not-an-object"))

        assertTrue(converter.convert(malformedRoles).isEmpty())
        assertTrue(converter.convert(malformedRealm).isEmpty())
    }

    private fun jwt(claims: Map<String, Any>): Jwt =
        Jwt.withTokenValue("synthetic-token")
            .header("alg", "RS256")
            .subject("synthetic-user")
            .apply { claims.forEach { (name, value) -> claim(name, value) } }
            .build()
}
