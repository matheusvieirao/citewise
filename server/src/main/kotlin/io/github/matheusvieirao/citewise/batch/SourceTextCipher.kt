package io.github.matheusvieirao.citewise.batch

import io.github.matheusvieirao.citewise.config.SourceProtectionProperties
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM envelope for the short-lived BATCH source column. The document id
 * is authenticated as AAD so a ciphertext cannot be moved to another review.
 * The plaintext only exists in request/worker memory.
 */
@Component
class SourceTextCipher(
    properties: SourceProtectionProperties,
) {
    private val key: SecretKeySpec
    private val random = SecureRandom()

    init {
        val decoded = try {
            Base64.getDecoder().decode(properties.encryptionKey.trim())
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("citewise.source-protection.encryption-key must be base64")
        }
        require(decoded.size == KEY_BYTES) {
            "citewise.source-protection.encryption-key must decode to $KEY_BYTES bytes"
        }
        key = SecretKeySpec(decoded, "AES")
    }

    fun encrypt(plaintext: String, documentId: UUID): String {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(aad(documentId))
            val plaintextBytes = plaintext.toByteArray(StandardCharsets.UTF_8)
            val ciphertext = try {
                cipher.doFinal(plaintextBytes)
            } finally {
                plaintextBytes.fill(0)
            }
            return "$VERSION.${encode(iv)}.${encode(ciphertext)}"
        } catch (exception: GeneralSecurityException) {
            throw IllegalStateException("Could not encrypt the source text.", exception)
        }
    }

    fun decrypt(envelope: String, documentId: UUID): String {
        val parts = envelope.split('.')
        if (parts.size != 3 || parts[0] != VERSION) {
            throw SourceProtectionException("Encrypted source is malformed.")
        }
        val iv = decode(parts[1]) ?: throw SourceProtectionException("Encrypted source is malformed.")
        val ciphertext = decode(parts[2]) ?: throw SourceProtectionException("Encrypted source is malformed.")
        if (iv.size != IV_BYTES || ciphertext.isEmpty()) {
            throw SourceProtectionException("Encrypted source is malformed.")
        }
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(aad(documentId))
            val plaintextBytes = cipher.doFinal(ciphertext)
            try {
                return String(plaintextBytes, StandardCharsets.UTF_8)
            } finally {
                plaintextBytes.fill(0)
            }
        } catch (_: GeneralSecurityException) {
            throw SourceProtectionException("Encrypted source could not be decrypted.")
        }
    }

    private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun decode(value: String): ByteArray? =
        try {
            Base64.getUrlDecoder().decode(value)
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun aad(documentId: UUID): ByteArray = "citewise:source:v1:$documentId".toByteArray(StandardCharsets.UTF_8)

    private companion object {
        const val VERSION = "v1"
        const val KEY_BYTES = 32
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

class SourceProtectionException(message: String) : RuntimeException(message)
