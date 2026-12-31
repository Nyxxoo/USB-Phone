package com.volty.drive.storage

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile

/**
 * Removable-volume detection plus SAF access to whatever folder the user granted.
 * No MANAGE_EXTERNAL_STORAGE and no direct file paths on the stick: everything
 * goes through the DocumentsProvider the system picker returned.
 */
class UsbDrive(private val context: Context) {

    data class Entry(
        val name: String,
        val size: Long,
        val modified: Long,
        val isDir: Boolean,
        val uri: Uri
    )

    private val prefs
        get() = context.getSharedPreferences("volty_drive", Context.MODE_PRIVATE)

    fun removableVolumes(): List<String> {
        val manager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            ?: return emptyList()
        return manager.storageVolumes
            .filter { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
            .map { volume ->
                val label = runCatching { volume.getDescription(context) }.getOrNull() ?: "Removable volume"
                val path = if (Build.VERSION.SDK_INT >= 30) volume.directory?.absolutePath else null
                if (path != null) "$label ($path)" else label
            }
    }

    // ---- granted tree -------------------------------------------------------

    fun saveTree(uri: Uri) {
        prefs.edit().putString("tree_uri", uri.toString()).apply()
    }

    fun savedTree(): DocumentFile? {
        val raw = prefs.getString("tree_uri", null) ?: return null
        return runCatching { DocumentFile.fromTreeUri(context, Uri.parse(raw)) }.getOrNull()
    }

    // ---- recording target ---------------------------------------------------

    fun saveRecordFolder(uri: Uri) {
        prefs.edit().putString("record_folder_uri", uri.toString()).apply()
    }

    fun recordFolder(): Uri? {
        val raw = prefs.getString("record_folder_uri", null) ?: return null
        return runCatching { Uri.parse(raw) }.getOrNull()
    }

    fun recordFolderLabel(): String? {
        val uri = recordFolder() ?: return null
        return displayName(uri) ?: uri.toString()
    }

    fun clearRecordFolder() {
        prefs.edit().remove("record_folder_uri").apply()
    }

    // ---- listing ------------------------------------------------------------

    /** Children of any folder inside the granted tree, directories first. */
    fun children(folder: Uri): List<Entry> {
        val tree = savedTree()?.uri ?: return emptyList()
        val documentId = runCatching { DocumentsContract.getDocumentId(folder) }.getOrNull()
            ?: return emptyList()
        val childrenUri = runCatching {
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
        }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Entry>()
        runCatching {
            context.contentResolver.query(childrenUri, PROJECTION, null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && out.size < MAX_ENTRIES) {
                    val id = cursor.getString(0) ?: continue
                    val mime = cursor.getString(2)
                    out += Entry(
                        name = cursor.getString(1) ?: id,
                        size = if (cursor.isNull(3)) 0L else cursor.getLong(3),
                        modified = if (cursor.isNull(4)) 0L else cursor.getLong(4),
                        isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                        uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    )
                }
            }
        }
        return out.sortedWith(compareByDescending<Entry> { it.isDir }.thenBy { it.name.lowercase() })
    }

    fun displayName(uri: Uri): String? = queryString(uri, DocumentsContract.Document.COLUMN_DISPLAY_NAME)

    fun sizeOf(uri: Uri): Long = try {
        context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L }
            ?: 0L
    } catch (_: Throwable) {
        0L
    }

    fun createRecordingFile(folder: Uri, name: String): Uri? = runCatching {
        DocumentsContract.createDocument(context.contentResolver, folder, "audio/mp4", name)
    }.getOrNull()

    fun deleteDocument(uri: Uri): Boolean = runCatching {
        DocumentsContract.deleteDocument(context.contentResolver, uri)
    }.getOrDefault(false)

    private fun queryString(uri: Uri, column: String): String? = try {
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
        }
    } catch (_: Throwable) {
        null
    }

    private companion object {
        const val MAX_ENTRIES = 300
        val PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
    }
}
