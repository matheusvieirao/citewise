package io.github.matheusvieirao.citewise.security

import org.springframework.core.convert.converter.Converter
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter

/**
 * Combines OAuth2 scopes (for machine clients) with Keycloak realm roles (for
 * people). A role is never inferred from a scope and a scope is never inferred
 * from a role: the two families of authority stay separate.
 */
class KeycloakJwtAuthoritiesConverter : Converter<Jwt, Collection<GrantedAuthority>> {
    private val scopeConverter = JwtGrantedAuthoritiesConverter()

    override fun convert(jwt: Jwt): Collection<GrantedAuthority> {
        val authorities = LinkedHashSet<GrantedAuthority>()
        authorities.addAll(scopeConverter.convert(jwt).orEmpty())

        val realmAccess = jwt.getClaim<Any>("realm_access") as? Map<*, *>
        val roles = realmAccess?.get("roles") as? Collection<*>
        roles
            ?.filterIsInstance<String>()
            ?.filter { it.isNotBlank() }
            ?.forEach { authorities.add(SimpleGrantedAuthority("ROLE_$it")) }

        return authorities
    }
}
