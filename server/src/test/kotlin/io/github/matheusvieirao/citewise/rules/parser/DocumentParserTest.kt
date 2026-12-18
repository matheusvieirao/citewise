package io.github.matheusvieirao.citewise.rules.parser

import io.github.matheusvieirao.citewise.contract.DocumentType
import io.github.matheusvieirao.citewise.rules.Fixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DocumentParserTest {

    @Test
    fun `parses sections and keeps exact offsets in CRLF source`() {
        val text = "HEADER\r\n" +
            "Property: Northwind Residences\r\n" +
            "Recipient:   \r\n" +
            "Reporting Period: 2026-03-01 to 2026-03-31\r\n" +
            "BODY\r\n" +
            "A fictional notice for NHR Art. 30, §1.\r\n" +
            "SIGNATURES\r\n" +
            "Property: Northwind Residences\r\n"
        val document = Fixtures.parse(text, DocumentType.RESIDENT_NOTICE)

        assertEquals(setOf(DocumentSection.HEADER, DocumentSection.BODY, DocumentSection.SIGNATURES), document.sections.keys)
        val property = document.field(DocumentSection.HEADER, "Property")
        assertNotNull(property)
        assertEquals("Northwind Residences", property!!.value)
        assertEquals("Northwind Residences", text.substring(property.valueStart, property.valueEnd))
        assertNull(document.field(DocumentSection.HEADER, "Recipient"))
        assertEquals("Reporting Period", document.headerFields.first { it.key == "reporting period" }.label)
        val signatureProperty = document.field(DocumentSection.SIGNATURES, "property")
        assertNotNull(signatureProperty)
        assertEquals("Northwind Residences", text.substring(signatureProperty!!.valueStart, signatureProperty.valueEnd))
    }

    @Test
    fun `accepts case insensitive markers with optional trailing colons`() {
        val text = "header:\nProperty: Northwind Residences\nbody:\nText.\nsignatures:\nProperty: Northwind Residences\n"
        val document = Fixtures.parse(text)

        assertEquals(3, document.sections.size)
        assertEquals("Northwind Residences", document.field(DocumentSection.HEADER, "property")?.value)
        assertEquals("Northwind Residences", document.field(DocumentSection.SIGNATURES, "property")?.value)
    }

    @Test
    fun `empty document produces no sections and no fields`() {
        val document = Fixtures.parse("", DocumentType.LEASE_AMENDMENT)

        assertTrue(document.sections.isEmpty())
        assertTrue(document.headerFields.isEmpty())
        assertTrue(document.signatureFields.isEmpty())
    }

    @Test
    fun `text before the first marker and markers inside prose are ignored`() {
        val text = "Preamble without a section.\nHEADER\nProperty: Northwind Residences\n" +
            "BODY\nThis line says HEADER but is not a marker.\nSIGNATURES\nProperty: Northwind Residences\n"
        val document = Fixtures.parse(text)

        assertEquals("Northwind Residences", document.field(DocumentSection.HEADER, "Property")?.value)
        assertEquals(3, document.sections.size)
        assertTrue(document.sections[DocumentSection.BODY]!!.contentStart <= text.indexOf("This line"))
    }

    @Test
    fun `first non blank duplicate field wins`() {
        val text = "HEADER\nProperty:\nProperty:   \nProperty: Northwind Residences\n"
        val document = Fixtures.parse(text)

        assertEquals("Northwind Residences", document.field(DocumentSection.HEADER, "Property")?.value)
    }
}
