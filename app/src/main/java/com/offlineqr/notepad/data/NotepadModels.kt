package com.offlineqr.notepad.data

data class ScannedEntry(
    val serial: Int,
    val content: String,
    val formatLabel: String = "QR/বারকোড",
    val savedAtMillis: Long = System.currentTimeMillis()
)

enum class SaveStatus {
    SAVED,
    DUPLICATE_SKIPPED,
    EMPTY_IGNORED
}

data class SaveResult(
    val status: SaveStatus,
    val entry: ScannedEntry? = null,
    val syncedToPublicDocuments: Boolean = false
)

object NotepadFormatter {
    private val serialPrefixRegex = Regex("^\\s*\\d+[.)\\-:]\\s+")

    /**
     * Normalizes scanned text onto a single clean line so each serial entry
     * stays strictly on one line inside the notepad .txt file.
     */
    fun normalizeContent(raw: String): String {
        return raw
            .trim()
            .replace("\r\n", " | ")
            .replace("\n", " | ")
            .replace("\r", " | ")
    }

    /**
     * Formats entries serially inside a single notepad text document:
     * 1. https://example.com/first
     * 2. https://example.com/second
     */
    fun formatSerialNotepad(entries: List<ScannedEntry>): String {
        if (entries.isEmpty()) return ""
        return entries.mapIndexed { index, entry ->
            "${index + 1}. ${normalizeContent(entry.content)}"
        }.joinToString(separator = "\n")
    }

    /**
     * Parses a serial-numbered notepad .txt file back into sequentially numbered entries.
     */
    fun parseSerialNotepad(rawText: String): List<ScannedEntry> {
        if (rawText.isBlank()) return emptyList()
        val now = System.currentTimeMillis()
        return rawText
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line -> line.replaceFirst(serialPrefixRegex, "").trim() }
            .filter { it.isNotEmpty() }
            .mapIndexed { index, value ->
                ScannedEntry(
                    serial = index + 1,
                    content = value,
                    savedAtMillis = now
                )
            }
            .toList()
    }

    fun toBengaliDigits(number: Int): String {
        val bengali = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
        return number.toString().map { ch ->
            if (ch in '0'..'9') bengali[ch - '0'] else ch
        }.joinToString("")
    }

    fun isWebLink(text: String): Boolean {
        val trimmed = text.trim().lowercase()
        return trimmed.startsWith("http://") ||
            trimmed.startsWith("https://") ||
            trimmed.startsWith("www.")
    }
}
