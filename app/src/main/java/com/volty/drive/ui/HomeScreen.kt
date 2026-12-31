package com.volty.drive.ui

import android.content.Context
import android.widget.LinearLayout
import com.volty.drive.audio.CaptureState
import com.volty.drive.shizuku.ShizukuShell
import com.volty.drive.storage.UsbDrive

fun HomeScreen(
    context: Context,
    onDrive: () -> Unit,
    onRecord: () -> Unit,
    onDiagnostics: () -> Unit,
    onRefresh: () -> Unit
): LinearLayout = screen(context).apply {
    addView(title(context, "Audio capture & USB storage"))
    addView(body(context, ShizukuShell.statusText()))
    addView(action(context, "REQUEST SHIZUKU PERMISSION") { ShizukuShell.requestPermission(context) })
    addView(action(context, "REFRESH") { onRefresh() })

    val volumes = UsbDrive(context).removableVolumes()
    addView(
        body(
            context,
            if (volumes.isEmpty()) "USB storage: no removable volume detected."
            else "USB storage detected:\n" + volumes.joinToString("\n")
        )
    )
    val recordTarget = UsbDrive(context).recordFolderLabel()
    addView(
        body(
            context,
            "Recording target: " + (recordTarget ?: "not set, recordings go to the app's private folder")
        )
    )
    addView(
        body(
            context,
            "This phone cannot expose a folder as a USB Mass Storage drive: that needs root and kernel gadget support, "
                + "and Shizuku only has shell rights. Use MTP (File Transfer in the USB notification) or a real OTG flash drive."
        )
    )
    if (CaptureState.recording) addView(body(context, "A recording is running right now."))
    addView(action(context, "OPEN DRIVE") { onDrive() })
    addView(action(context, "OPEN RECORDER") { onRecord() })
    addView(action(context, "DIAGNOSTICS") { onDiagnostics() })
}
