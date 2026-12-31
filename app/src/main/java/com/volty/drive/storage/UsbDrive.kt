package com.volty.drive.storage

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import androidx.documentfile.provider.DocumentFile

class UsbDrive(private val context: Context) {
    fun removableVolumes(): List<String> {
        val manager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        return manager.storageVolumes
            .filter { it.isRemovable && it.state == Environment.MEDIA_MOUNTED }
            .map { volume ->
                if (android.os.Build.VERSION.SDK_INT >= 30) volume.directory?.absolutePath ?: "Removable USB volume mounted"
                else "Removable USB volume mounted"
            }
    }

    fun saveTree(uri: android.net.Uri) {
        context.getSharedPreferences("volty_drive", Context.MODE_PRIVATE)
            .edit().putString("tree_uri", uri.toString()).apply()
    }

    fun savedTree(): DocumentFile? {
        val raw = context.getSharedPreferences("volty_drive", Context.MODE_PRIVATE)
            .getString("tree_uri", null) ?: return null
        return runCatching { DocumentFile.fromTreeUri(context, android.net.Uri.parse(raw)) }.getOrNull()
    }
}
