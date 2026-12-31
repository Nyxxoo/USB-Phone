package com.volty.drive.ui

import android.content.Context
import android.os.Build
import android.widget.LinearLayout
import com.volty.drive.shizuku.ShizukuShell

fun DiagScreen(context: Context): LinearLayout = screen(context).apply {
    addView(title(context, "Diagnostics"))
    addView(body(context, "Android ${Build.VERSION.RELEASE} • API ${Build.VERSION.SDK_INT}"))
    addView(body(context, ShizukuShell.diagnostics()))
    addView(body(context, "Why UMS is unavailable: Android USB gadget configuration is privileged and controlled by system USB components. Shizuku normally runs as shell UID 2000, not root; SELinux blocks shell from configuring /config/usb_gadget. Some kernels also omit the mass-storage gadget function."))
    addView(body(context, "Real alternatives: (1) select File Transfer (MTP) from the USB notification, or (2) connect a physical USB flash drive through an OTG adapter."))
}
