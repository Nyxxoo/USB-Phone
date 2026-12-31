package com.volty.drive.ui

import android.content.Context
import android.widget.LinearLayout
import com.volty.drive.shizuku.ShizukuShell
import com.volty.drive.storage.UsbDrive

fun HomeScreen(context: Context, onDrive: () -> Unit, onRecord: () -> Unit, onDiagnostics: () -> Unit): LinearLayout =
    screen(context).apply {
        addView(title(context, "Audio capture & USB storage"))
        addView(body(context, ShizukuShell.permissionState()))
        addView(action(context, "Request Shizuku permission") { ShizukuShell.requestPermission(context) })
        val volumes = UsbDrive(context).removableVolumes()
        addView(body(context, if (volumes.isEmpty()) "USB storage: no removable volume detected." else "USB storage detected:\n" + volumes.joinToString("\n")))
        addView(body(context, "This phone cannot expose an ordinary app folder as a USB Mass Storage drive without privileged root/kernel support. Use MTP or a real OTG flash drive."))
        addView(action(context, "OPEN DRIVE") { onDrive() })
        addView(action(context, "OPEN RECORDER") { onRecord() })
        addView(action(context, "DIAGNOSTICS") { onDiagnostics() })
    }
