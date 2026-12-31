package com.volty.drive.ui

import android.content.Context
import android.net.Uri
import android.widget.LinearLayout
import com.volty.drive.storage.UsbDrive
import java.text.DateFormat
import java.util.Date

fun DriveScreen(
    context: Context,
    volumes: List<String>,
    folderUri: Uri?,
    folderLabel: String,
    entries: List<UsbDrive.Entry>,
    recordTargetLabel: String?,
    onUp: () -> Unit,
    onOpen: (Uri) -> Unit,
    onChooseFolder: () -> Unit,
    onUseHere: () -> Unit,
    onRefresh: () -> Unit
): LinearLayout = screen(context).apply {
    addView(title(context, "USB drive & folders"))
    addView(
        body(
            context,
            if (volumes.isEmpty()) "No mounted removable volume found. Connect a USB drive with an OTG adapter."
            else "Volumes:\n" + volumes.joinToString("\n")
        )
    )
    addView(
        body(
            context,
            "Recording target: " + (recordTargetLabel ?: "not set, recordings go to the app's private folder")
        )
    )
    addView(action(context, "CHOOSE USB FOLDER") { onChooseFolder() })
    addView(action(context, "REFRESH") { onRefresh() })

    if (folderUri == null) {
        addView(body(context, "No folder selected yet. Pick the USB drive's folder in the system picker to grant persistent access."))
        return@apply
    }

    addView(title(context, folderLabel))
    addView(action(context, "USE THIS FOLDER FOR RECORDING") { onUseHere() })
    addView(action(context, "GO UP") { onUp() })

    if (entries.isEmpty()) addView(body(context, "This folder is empty or not accessible."))
    entries.forEach { entry ->
        val kind = if (entry.isDir) "Folder" else "File"
        val size = if (entry.isDir) "" else " • ${entry.size} bytes"
        val modified = if (entry.modified > 0) {
            " • " + DateFormat.getDateTimeInstance().format(Date(entry.modified))
        } else {
            ""
        }
        val label = "$kind • ${entry.name}$size$modified"
        if (entry.isDir) {
            addView(action(context, label) { onOpen(entry.uri) })
        } else {
            addView(body(context, label))
        }
    }
}
