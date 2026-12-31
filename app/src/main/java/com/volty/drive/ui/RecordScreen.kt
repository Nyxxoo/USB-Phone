package com.volty.drive.ui

import android.content.Context
import android.media.MediaPlayer
import android.widget.LinearLayout
import com.volty.drive.audio.Recordings

fun RecordScreen(context: Context, onStart: () -> Unit, onStop: () -> Unit): LinearLayout = screen(context).apply {
    addView(title(context, "Playback recording"))
    addView(body(context, "Captures playback only from apps that allow Android Audio Playback Capture. Calls, DRM-protected audio, and apps that block capture may be silent. The app excludes its own playback capture. Output is AAC in .m4a, not MP3."))
    addView(action(context, "START RECORDING") { onStart() })
    addView(action(context, "STOP RECORDING") { onStop() })
    addView(title(context, "Recent recordings"))
    val files = Recordings.list(context)
    if (files.isEmpty()) addView(body(context, "No recordings yet."))
    files.forEach { file ->
        addView(body(context, "${file.name} • ${file.length()} bytes"))
        addView(action(context, "PLAY") {
            runCatching {
                val player = MediaPlayer()
                player.setDataSource(file.absolutePath)
                player.setOnCompletionListener { it.release() }
                player.setOnErrorListener { mp, _, _ -> mp.release(); true }
                player.prepare()
                player.start()
            }.onFailure {
                android.widget.Toast.makeText(context, "Playback failed: ${it.message}", android.widget.Toast.LENGTH_LONG).show()
            }
        })
    }
}
