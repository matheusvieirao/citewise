package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.config.SourceProtectionProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Base64
import java.util.UUID

class SourceTextCipherTest {

    private val documentId = UUID.fromString("d0000000-0000-0000-0000-000000000001")
    private val cipher = SourceTextCipher(
        SourceProtectionProperties(Base64.getEncoder().encodeToString(ByteArray(32) { 7 })),
    )

    @Test
    fun `round trip decrypts the exact source for the same document`() {
        val plaintext = "HEADER\nTenant: Zephyrine Marigold\nBODY\nCPF 529.982.247-24"
        val envelope = cipher.encrypt(plaintext, documentId)

        assertFalse(envelope.contains("Zephyrine"))
        assertFalse(envelope.contains("529.982.247-24"))
        assertEquals(plaintext, cipher.decrypt(envelope, documentId))
        assertTrue(envelope.startsWith("v1."))
    }

    @Test
    fun `tampered ciphertext and wrong document id are rejected`() {
        val envelope = cipher.encrypt("fictional source", documentId)
        val parts = envelope.split('.')
        val ciphertext = Base64.getUrlDecoder().decode(parts[2])
        ciphertext[0] = (ciphertext[0].toInt() xor 1).toByte()
        val tampered = "v1.${parts[1]}.${Base64.getUrlEncoder().withoutPadding().encodeToString(ciphertext)}"

        assertThrows(SourceProtectionException::class.java) { cipher.decrypt(tampered, documentId) }
        assertThrows(SourceProtectionException::class.java) {
            cipher.decrypt(envelope, UUID.fromString("d0000000-0000-0000-0000-000000000002"))
        }
    }

    @Test
    fun `malformed envelopes fail with a safe message`() {
        val exception = assertThrows(SourceProtectionException::class.java) {
            cipher.decrypt("not-an-envelope-sensitive-text", documentId)
        }
        assertFalse(exception.message.orEmpty().contains("sensitive-text"))
    }

    @Test
    fun `encryption key must decode to 32 bytes`() {
        val invalidKey = SourceProtectionProperties(Base64.getEncoder().encodeToString(ByteArray(16) { 1 }))
        assertThrows(IllegalArgumentException::class.java) { SourceTextCipher(invalidKey) }
    }
}
