package com.offlineqr.notepad

import com.offlineqr.notepad.data.NotepadFormatter
import com.offlineqr.notepad.data.ScannedEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotepadFormatterTest {

    @Test
    fun formatSerialNotepad_assignsSequentialNumbers() {
        val entries = listOf(
            ScannedEntry(serial = 1, content = "https://example.com/first"),
            ScannedEntry(serial = 2, content = "https://example.com/second"),
            ScannedEntry(serial = 3, content = "8901234567890")
        )

        val expected = """
            1. https://example.com/first
            2. https://example.com/second
            3. 8901234567890
        """.trimIndent()

        assertEquals(expected, NotepadFormatter.formatSerialNotepad(entries))
    }

    @Test
    fun parseSerialNotepad_reindexesGapsAndPlainLines() {
        val raw = """
            1. https://site-a.com
            5. https://site-b.com
            https://site-c.com
        """.trimIndent()

        val parsed = NotepadFormatter.parseSerialNotepad(raw)
        assertEquals(3, parsed.size)
        assertEquals(1, parsed[0].serial)
        assertEquals("https://site-a.com", parsed[0].content)
        assertEquals(2, parsed[1].serial)
        assertEquals("https://site-b.com", parsed[1].content)
        assertEquals(3, parsed[2].serial)
        assertEquals("https://site-c.com", parsed[2].content)
    }

    @Test
    fun normalizeContent_flattensMultilineQrToSingleSerialLine() {
        val multiline = "Line 1\nLine 2\r\nLine 3"
        assertEquals("Line 1 | Line 2 | Line 3", NotepadFormatter.normalizeContent(multiline))
    }

    @Test
    fun toBengaliDigits_convertsAllDigits() {
        assertEquals("১২৩৪৫৬৭৮৯০", NotepadFormatter.toBengaliDigits(1234567890))
    }

    @Test
    fun isWebLink_detectsUrlsCorrectly() {
        assertTrue(NotepadFormatter.isWebLink("https://google.com"))
        assertTrue(NotepadFormatter.isWebLink("http://example.org/test"))
        assertTrue(NotepadFormatter.isWebLink("www.bangladesh.gov.bd"))
        assertFalse(NotepadFormatter.isWebLink("8901234567890"))
    }
}
