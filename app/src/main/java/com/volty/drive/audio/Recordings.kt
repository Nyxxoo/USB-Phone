package com.volty.drive.audio

import android.content.Context
import java.io.File

object Recordings {
    fun directory(context: Context): File = File(context.getExternalFilesDir(null), "recordings").apply { mkdirs() }
    fun list(context: Context): List<File> = directory(context).listFiles()
        ?.filter { it.isFile && it.extension.equals("m4a", true) }
        ?.sortedByDescending { it.lastModified() } ?: emptyList()
}
