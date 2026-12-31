package com.volty.drive.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.volty.drive.audio.CaptureState
import com.volty.drive.audio.Recording
import com.volty.drive.audio.Recordings
import java.util.Locale

fun RecordScreen(
    context: Context,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: (Recording) -> Unit
): LinearLayout = screen(context).apply {
    addView(title(context, "Playback recording"))
    addView(
        body(
            context,
            "Captures playback only from apps that allow Android Audio Playback Capture. Calls, DRM-protected audio "
                + "and apps that block capture may be silent. Output is AAC in .m4a, not MP3."
        )
    )

    val status = TextView(context).apply {
        textSize = 17f
        setTextColor(0xFFFFFFFF.toInt())
        setPadding(0, 10, 0, 6)
    }
    val meter = TextView(context).apply {
        textSize = 15f
        setTextColor(0xFF78BEFF.toInt())
        setPadding(0, 0, 0, 10)
    }
    addView(status)
    addView(meter)

    val handler = Handler(Looper.getMainLooper())
    val tick = object : Runnable {
        override fun run() {
            if (CaptureState.recording) {
                val seconds = ((SystemClock.elapsedRealtime() - CaptureState.startedAtElapsed) / 1000L)
                status.text = String.format(Locale.US, "Recording %02d:%02d", seconds / 60, seconds % 60)
                val bars = (CaptureState.level * 24f).toInt().coerceIn(0, 24)
                meter.text = "\u25AE".repeat(bars) + "\u25AF".repeat(24 - bars)
            } else {
                status.text = "Not recording"
                meter.text = CaptureState.lastMessage ?: ""
            }
            handler.postDelayed(this, 200L)
        }
    }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {}

        override fun onViewDetachedFromWindow(v: View) {
            handler.removeCallbacksAndMessages(null)
        }
    })
    handler.post(tick)

    addView(action(context, "START RECORDING") { onStart() })
    addView(action(context, "STOP RECORDING") { onStop() })
    addView(action(context, "REFRESH LIST") { onRefresh() })

    addView(title(context, "Recent recordings"))
    val files = Recordings.list(context)
    if (files.isEmpty()) addView(body(context, "No recordings yet."))
    files.forEach { recording ->
        addView(body(context, "${recording.name} • ${recording.sizeBytes} bytes"))
        addView(action(context, "PLAY ${recording.name}") { onPlay(recording) })
    }
}
