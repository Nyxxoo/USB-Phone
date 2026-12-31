package com.volty.drive.shizuku

import android.content.Context
import android.widget.Toast
import rikka.shizuku.Shizuku

object ShizukuShell {
    private const val REQUEST_CODE = 6101

    fun isBinderAlive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun permissionState(): String = try {
        if (!Shizuku.pingBinder()) "Shizuku is not running or binder is unavailable."
        else when (Shizuku.checkSelfPermission()) {
            android.content.pm.PackageManager.PERMISSION_GRANTED -> "Shizuku permission: granted"
            else -> "Shizuku permission: not granted"
        }
    } catch (e: Throwable) {
        "Shizuku unavailable: ${e.javaClass.simpleName}"
    }

    fun uid(): String = try {
        if (!Shizuku.pingBinder()) "Unavailable" else Shizuku.getUid().toString()
    } catch (e: Throwable) { "Unavailable (${e.javaClass.simpleName})" }

    fun requestPermission(context: Context) {
        try {
            if (!Shizuku.pingBinder()) {
                Toast.makeText(context, "Start Shizuku first, then retry.", Toast.LENGTH_LONG).show()
                return
            }
            if (Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(context, "Shizuku permission already granted.", Toast.LENGTH_SHORT).show()
            } else {
                Shizuku.requestPermission(REQUEST_CODE)
            }
        } catch (e: Throwable) {
            Toast.makeText(context, "Shizuku error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun diagnostics(): String = buildString {
        appendLine(permissionState())
        appendLine("Shizuku UID: ${uid()}")
        appendLine("Shell command execution is not enabled in this build.")
        appendLine("UMS check: app intentionally does not write to /config/usb_gadget.")
    }
}
