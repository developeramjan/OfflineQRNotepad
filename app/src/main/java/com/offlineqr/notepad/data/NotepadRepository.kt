package com.offlineqr.notepad.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class NotepadRepository(private val context: Context) {

    companion object {
        const val NOTEPAD_FILE_NAME = "QR_Saved_Links.txt"
        const val PUBLIC_FOLDER_NAME = "OfflineQRNotepad"
        private const val PREFS_NAME = "offline_qr_notepad_prefs"
        private const val KEY_AUTO_SAVE = "auto_save_enabled"
        private const val KEY_SKIP_DUPLICATES = "skip_duplicates_enabled"
        private const val KEY_SOUND_VIBRATE = "feedback_enabled"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val internalDir = File(context.filesDir, "notepad").apply { mkdirs() }
    private val internalFile = File(internalDir, NOTEPAD_FILE_NAME)

    private val _entries = MutableStateFlow<List<ScannedEntry>>(emptyList())
    val entries: StateFlow<List<ScannedEntry>> = _entries.asStateFlow()

    private val _notepadText = MutableStateFlow("")
    val notepadText: StateFlow<String> = _notepadText.asStateFlow()

    private val _autoSaveEnabled = MutableStateFlow(prefs.getBoolean(KEY_AUTO_SAVE, true))
    val autoSaveEnabled: StateFlow<Boolean> = _autoSaveEnabled.asStateFlow()

    private val _skipDuplicatesEnabled = MutableStateFlow(prefs.getBoolean(KEY_SKIP_DUPLICATES, true))
    val skipDuplicatesEnabled: StateFlow<Boolean> = _skipDuplicatesEnabled.asStateFlow()

    private val _feedbackEnabled = MutableStateFlow(prefs.getBoolean(KEY_SOUND_VIBRATE, true))
    val feedbackEnabled: StateFlow<Boolean> = _feedbackEnabled.asStateFlow()

    private val _lastSyncedPublicPath = MutableStateFlow(
        "Documents/$PUBLIC_FOLDER_NAME/$NOTEPAD_FILE_NAME"
    )
    val lastSyncedPublicPath: StateFlow<String> = _lastSyncedPublicPath.asStateFlow()

    init {
        loadFromDisk()
    }

    fun setAutoSave(enabled: Boolean) {
        _autoSaveEnabled.value = enabled
        prefs.edit().putBoolean(KEY_AUTO_SAVE, enabled).apply()
    }

    fun setSkipDuplicates(enabled: Boolean) {
        _skipDuplicatesEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SKIP_DUPLICATES, enabled).apply()
    }

    fun setFeedbackEnabled(enabled: Boolean) {
        _feedbackEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SOUND_VIBRATE, enabled).apply()
    }

    @Synchronized
    fun loadFromDisk() {
        val raw = if (internalFile.exists()) {
            internalFile.readText(Charsets.UTF_8)
        } else {
            ""
        }
        val parsed = NotepadFormatter.parseSerialNotepad(raw)
        _entries.value = parsed
        _notepadText.value = NotepadFormatter.formatSerialNotepad(parsed)
    }

    @Synchronized
    fun addEntry(rawContent: String, formatLabel: String = "QR/বারকোড"): SaveResult {
        val normalized = NotepadFormatter.normalizeContent(rawContent)
        if (normalized.isEmpty()) {
            return SaveResult(SaveStatus.EMPTY_IGNORED)
        }

        val current = _entries.value
        if (_skipDuplicatesEnabled.value) {
            val existing = current.firstOrNull { it.content.equals(normalized, ignoreCase = false) }
            if (existing != null) {
                return SaveResult(
                    status = SaveStatus.DUPLICATE_SKIPPED,
                    entry = existing,
                    syncedToPublicDocuments = true
                )
            }
        }

        val nextSerial = current.size + 1
        val newEntry = ScannedEntry(
            serial = nextSerial,
            content = normalized,
            formatLabel = formatLabel,
            savedAtMillis = System.currentTimeMillis()
        )
        val updated = current + newEntry
        val synced = persistAll(updated)
        return SaveResult(
            status = SaveStatus.SAVED,
            entry = newEntry,
            syncedToPublicDocuments = synced
        )
    }

    @Synchronized
    fun deleteBySerial(serial: Int): Boolean {
        val updated = _entries.value
            .filterNot { it.serial == serial }
            .mapIndexed { idx, item -> item.copy(serial = idx + 1) }
        return persistAll(updated)
    }

    @Synchronized
    fun updateFromRawNotepad(rawText: String): Boolean {
        val parsed = NotepadFormatter.parseSerialNotepad(rawText)
        return persistAll(parsed)
    }

    @Synchronized
    fun clearAll(): Boolean {
        return persistAll(emptyList())
    }

    @Synchronized
    fun syncToPhoneNotepad(): Boolean {
        val text = _notepadText.value
        internalFile.writeText(text, Charsets.UTF_8)
        return writeToPublicDocuments(text)
    }

    fun exportToCustomUri(uri: Uri): Boolean {
        return try {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(_notepadText.value.toByteArray(Charsets.UTF_8))
                out.flush()
            } != null
        } catch (_: Exception) {
            false
        }
    }

    fun getShareableNotepadUri(): Uri {
        if (!internalFile.exists()) {
            internalFile.writeText(_notepadText.value, Charsets.UTF_8)
        }
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            internalFile
        )
    }

    fun getInternalFilePath(): String = internalFile.absolutePath

    private fun persistAll(updatedEntries: List<ScannedEntry>): Boolean {
        val reindexed = updatedEntries.mapIndexed { index, item ->
            item.copy(serial = index + 1)
        }
        val formatted = NotepadFormatter.formatSerialNotepad(reindexed)
        _entries.value = reindexed
        _notepadText.value = formatted

        internalFile.writeText(formatted, Charsets.UTF_8)
        return writeToPublicDocuments(formatted)
    }

    /**
     * Mirrors the serial-wise notepad .txt file directly to the phone's public
     * Documents/OfflineQRNotepad/QR_Saved_Links.txt folder so the user can open it
     * later with any File Manager or Notepad app completely offline.
     */
    private fun writeToPublicDocuments(content: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val relativePath = "${Environment.DIRECTORY_DOCUMENTS}/$PUBLIC_FOLDER_NAME/"

                val existingUri = findExistingMediaStoreFile(collection, relativePath, NOTEPAD_FILE_NAME)
                val wroteExisting = if (existingUri != null) {
                    try {
                        resolver.openOutputStream(existingUri, "wt")?.use { out ->
                            out.write(content.toByteArray(Charsets.UTF_8))
                            out.flush()
                        } != null
                    } catch (_: Exception) {
                        false
                    }
                } else {
                    false
                }

                if (!wroteExisting) {
                    val insertedUri = resolver.insert(
                        collection,
                        ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, NOTEPAD_FILE_NAME)
                            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                        }
                    ) ?: return false

                    resolver.openOutputStream(insertedUri, "wt")?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                }
                _lastSyncedPublicPath.value = "Documents/$PUBLIC_FOLDER_NAME/$NOTEPAD_FILE_NAME"
                true
            } else {
                @Suppress("DEPRECATION")
                val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                val appDir = File(docsDir, PUBLIC_FOLDER_NAME)
                if (!appDir.exists()) appDir.mkdirs()
                val outFile = File(appDir, NOTEPAD_FILE_NAME)
                outFile.writeText(content, Charsets.UTF_8)
                _lastSyncedPublicPath.value = outFile.absolutePath
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun findExistingMediaStoreFile(
        collection: Uri,
        relativePath: String,
        fileName: String
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        val args = arrayOf(fileName, relativePath)
        context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(0)
                return ContentUris.withAppendedId(collection, id)
            }
        }
        return null
    }
}
