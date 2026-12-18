package io.github.matheusvieirao.citewise.rules

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExcerptMaskerTest {

    @Test
    fun `sanitize masks formatted and alphanumeric tax IDs without changing punctuation`() {
        val value = ExcerptMasker.sanitize(
            "CPF 529.982.247-25 and CNPJ 12.ABC.345/01DE-35",
        )

        assertEquals("CPF ***.***.***-** and CNPJ **.***.***/****-**", value)
    }

    @Test
    fun `excerpt masks a sensitive person value taken from a header field`() {
        val text = Fixtures.cleanText(io.github.matheusvieirao.citewise.contract.DocumentType.LEASE_AMENDMENT)
        val document = Fixtures.parse(text, io.github.matheusvieirao.citewise.contract.DocumentType.LEASE_AMENDMENT)
        val start = text.lastIndexOf("Jordan Example")
        val end = start + "Jordan Example".length

        assertEquals("[PERSON]", ExcerptMasker.excerpt(document, start, end))
    }

    @Test
    fun `sanitize collapses whitespace and limits the result to 120 characters`() {
        val original = "line one\n\nline two " + "z".repeat(200)
        val value = ExcerptMasker.sanitize(original)

        assertEquals(120, value.length)
        assertTrue(value.endsWith("..."))
        assertFalse(value.contains("\n"))
    }
}
