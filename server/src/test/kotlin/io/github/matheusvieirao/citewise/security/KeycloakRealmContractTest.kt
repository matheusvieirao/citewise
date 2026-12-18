package io.github.matheusvieirao.citewise.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path

class KeycloakRealmContractTest {
    private val realm: JsonNode = JsonMapper.builder().build().readTree(
        Files.readString(Path.of(System.getProperty("citewise.project.root"), "keycloak", "citewise-realm.json")),
    )

    private val webClient: JsonNode =
        realm.path("clients").single { it.path("clientId").asString() == "citewise-cli" }

    @Test
    fun `public web client enables PKCE and the localhost redirects`() {
        assertTrue(webClient.path("publicClient").asBoolean())
        assertTrue(webClient.path("standardFlowEnabled").asBoolean())
        assertEquals("S256", webClient.path("attributes").path("pkce.code.challenge.method").asString())
        assertTrue(webClient.path("redirectUris").values().any { it.asString() == "http://localhost:5173/*" })
        assertTrue(webClient.path("webOrigins").values().any { it.asString() == "http://localhost:5173" })
        assertEquals(
            "http://localhost:5173/*",
            webClient.path("attributes").path("post.logout.redirect.uris").asString(),
        )
    }

    @Test
    fun `default basic and profile scopes supply access-token subject and preferred username`() {
        val defaults = webClient.path("defaultClientScopes").values().map { it.asString() }
        assertTrue(defaults.containsAll(listOf("basic", "profile")), "Defaults were $defaults")

        val scopesByName = realm.path("clientScopes").values().associateBy { it.path("name").asString() }
        val subMapper = scopesByName.getValue("basic").path("protocolMappers")
            .single { it.path("protocolMapper").asString() == "oidc-sub-mapper" }
        assertTrue(subMapper.path("config").path("access.token.claim").asBoolean())

        val usernameMapper = scopesByName.getValue("profile").path("protocolMappers")
            .single { it.path("config").path("claim.name").asString() == "preferred_username" }
        assertEquals("username", usernameMapper.path("config").path("user.attribute").asString())
        assertTrue(usernameMapper.path("config").path("access.token.claim").asBoolean())
    }
}
