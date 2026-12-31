package com.volty.drive.ui

import android.content.Context
import android.widget.LinearLayout
import com.volty.drive.storage.UsbDrive
import java.text.DateFormat
import java.util.Date

fun DriveScreen(context: Context, onChooseFolder: () -> Unit): LinearLayout = screen(context).apply {
    addView(title(context, "USB drive & folders"))
    val drive = UsbDrive(context)
    val volumes = drive.removableVolumes()
    addView(body(context, if (volumes.isEmpty()) "No mounted removable volume found. Connect a USB drive using an OTG adapter." else volumes.joinToString("\n")))
    addView(action(context, "CHOOSE USB FOLDER") { onChooseFolder() })
    val tree = drive.savedTree()
    if (tree == null) {
        addView(body(context, "No folder selected. Use the system folder picker to grant persistent access."))
    } else {
        addView(body(context, "Selected: ${tree.name ?: tree.uri}"))
        val rows = tree.listFiles().take(120).map { file ->
            val kind = if (file.isDirectory) "Folder" else "File"
            val size = if (file.isFile) " • ${file.length()} bytes" else ""
            val modified = if (file.lastModified() > 0) " • ${DateFormat.getDateTimeInstance().format(Date(file.lastModified()))}" else ""
            "$kind • ${file.name ?: "(unnamed)"}$size$modified"
        }
        addView(body(context, if (rows.isEmpty()) "Folder is empty or inaccessible." else rows.joinToString("\n")))
    }
}
