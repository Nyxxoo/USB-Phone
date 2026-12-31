package com.volty.drive.audio

import android.content.Context
import android.net.Uri
import com.volty.drive.storage.UsbDrive
import java.io.File

/** One finished .m4a, either in the selected USB folder or in the private fallback folder. */
data class Recording(
    val name: String,
    val sizeBytes: Long,
    val modified: Long,
    val uri: Uri?,
    val path: String?
)

object Recordings {

    /** Fallback location when no USB folder is selected. */
    fun directory(context: Context): File =
        File(context.getExternalFilesDir(null), "recordings").apply { mkdirs() }

    fun list(context: Context): List<Recording> {
        val out = mutableListOf<Recording>()
        directory(context).listFiles()?.forEach { file ->
            if (file.isFile && file.extension.equals("m4a", true)) {
                out += Recording(file.name, file.length(), file.lastModified(), null, file.absolutePath)
            }
        }
        val drive = UsbDrive(context)
        val folder = drive.recordFolder()
        if (folder != null) {
            drive.children(folder).forEach { entry ->
                if (!entry.isDir && entry.name.endsWith(".m4a", true)) {
                    out += Recording(entry.name, entry.size, entry.modified, entry.uri, null)
                }
            }
        }
        return out.sortedByDescending { it.modified }
    }
}
