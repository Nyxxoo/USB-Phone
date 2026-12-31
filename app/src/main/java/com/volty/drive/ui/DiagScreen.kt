package com.volty.drive.ui

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.LinearLayout
import android.widget.TextView
import com.volty.drive.shizuku.ShizukuShell

private val DIAGNOSTIC_COMMANDS = listOf(
    "id",
    "getprop ro.build.version.release",
    "dumpsys usb | head -40",
    "ls -l /config/usb_gadget"
)

fun DiagScreen(context: Context): LinearLayout = screen(context).apply {
    addView(title(context, "Diagnostics"))
    addView(body(context, "Android ${Build.VERSION.RELEASE} • API ${Build.VERSION.SDK_INT}"))
    addView(body(context, ShizukuShell.statusText() + "\nShizuku uid: " + ShizukuShell.uidText()))

    val output: TextView = body(context, "Running the shell checks through Shizuku…")
    addView(output)

    val handler = Handler(Looper.getMainLooper())
    Thread {
        val builder = StringBuilder()
        if (!ShizukuShell.permissionGranted()) {
            builder.append("Shizuku is not ready, so no command could run.\n")
        }
        for (command in DIAGNOSTIC_COMMANDS) {
            builder.append("\$ ").append(command).append('\n')
            builder.append(ShizukuShell.exec(command)).append('\n')
        }
        val text = builder.toString()
        handler.post { output.text = text }
    }.start()

    addView(
        body(
            context,
            "Why UMS is unavailable: the USB gadget is configured in /config/usb_gadget, which belongs to root and is "
                + "driven by the system USB stack. Shizuku runs as shell (uid 2000), so the `ls -l /config/usb_gadget` "
                + "check above comes back Permission denied. Some kernels also leave out the mass-storage function."
        )
    )
    addView(
        body(
            context,
            "Real alternatives: pick File Transfer (MTP) in the USB notification, or connect a physical USB flash drive "
                + "through an OTG adapter and record into its folder from the Drive screen."
        )
    )
}
