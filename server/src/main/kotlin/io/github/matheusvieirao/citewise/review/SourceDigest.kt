package io.github.matheusvieirao.citewise.review

import java.security.MessageDigest
import java.util.HexFormat

object SourceDigest {
    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return HexFormat.of().formatHex(digest)
    }
}
