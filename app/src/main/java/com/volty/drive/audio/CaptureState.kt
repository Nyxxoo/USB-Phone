package com.volty.drive.audio

/** Live recording state shared between the capture service and the UI. */
object CaptureState {
    @Volatile var recording: Boolean = false
    @Volatile var startedAtElapsed: Long = 0L
    @Volatile var level: Float = 0f
    @Volatile var lastMessage: String? = null
}
