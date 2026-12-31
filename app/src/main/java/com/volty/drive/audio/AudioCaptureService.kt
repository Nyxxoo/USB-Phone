package com.volty.drive.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.volty.drive.MainActivity
import com.volty.drive.storage.UsbDrive
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Foreground service that records app playback audio into an AAC/M4A file.
 *
 * Order matters on Android 14: the service must be in the foreground with
 * FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION *before* getMediaProjection() is called.
 */
class AudioCaptureService : Service() {

    private class MuxerState {
        var started = false
        var trackIndex = -1
    }

    private class Target(
        val display: String,
        val file: File?,
        val uri: Uri?,
        val descriptor: ParcelFileDescriptor?
    )

    private val stopping = AtomicBoolean(false)
    private val started = AtomicBoolean(false)

    @Volatile private var worker: Thread? = null
    @Volatile private var projection: MediaProjection? = null
    @Volatile private var recorder: AudioRecord? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture("Stopped from the notification.")
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val resultData = projectionData(intent)
        if (resultCode == 0 || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)

        // Guard against a second START while a capture thread is alive.
        if (!started.compareAndSet(false, true)) {
            CaptureState.lastMessage = "A recording is already running."
            return START_NOT_STICKY
        }

        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mediaProjection = manager.getMediaProjection(resultCode, resultData)
                ?: error("MediaProjection was not granted")
            projection = mediaProjection
            mediaProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopCapture("Screen/audio consent was withdrawn.")
                }
            }, Handler(mainLooper))
            startWorker(mediaProjection)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to start capture", e)
            CaptureState.lastMessage = "Could not start recording: ${e.message}"
            started.set(false)
            runCatching { projection?.stop() }
            projection = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun projectionData(intent: Intent?): Intent? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA) as? Intent
        }

    private fun startWorker(mediaProjection: MediaProjection) {
        stopping.set(false)
        val muxerState = MuxerState()
        worker = thread(name = "VOLTY-AudioCapture") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            var codec: MediaCodec? = null
            var muxer: MediaMuxer? = null
            var target: Target? = null
            var failure: String? = null
            try {
                val audioFormat = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
                val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()

                val minBuffer = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuffer <= 0) error("AudioRecord does not support 44.1 kHz stereo 16-bit (code $minBuffer)")
                val bufferSize = minBuffer * 2

                val audioRecord = AudioRecord.Builder()
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(bufferSize)
                    .setAudioPlaybackCaptureConfig(captureConfig)
                    .build()
                recorder = audioRecord
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) error("AudioRecord initialization failed")

                val mediaFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, CHANNELS).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 128000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, bufferSize)
                }
                val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                codec = encoder
                encoder.configure(mediaFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                encoder.start()

                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val opened = openTarget("VOLTY_$stamp.m4a")
                target = opened
                val output = if (opened.descriptor != null) {
                    MediaMuxer(opened.descriptor.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                } else {
                    MediaMuxer(opened.file!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                }
                muxer = output

                audioRecord.startRecording()
                CaptureState.recording = true
                CaptureState.startedAtElapsed = SystemClock.elapsedRealtime()
                CaptureState.level = 0f
                CaptureState.lastMessage = "Recording to ${opened.display}"

                val pcm = ByteArray(bufferSize)
                val info = MediaCodec.BufferInfo()
                var inputPtsUs = 0L
                val bytesPerSecond = SAMPLE_RATE.toLong() * CHANNELS * (BITS_PER_SAMPLE / 8)

                while (!stopping.get()) {
                    val read = audioRecord.read(pcm, 0, pcm.size)
                    if (read < 0) {
                        failure = "Audio read failed (code $read)."
                        break
                    }
                    if (read == 0) continue
                    CaptureState.level = levelOf(pcm, read)
                    val inputIndex = encoder.dequeueInputBuffer(10000)
                    if (inputIndex >= 0) {
                        val input = encoder.getInputBuffer(inputIndex)
                        if (input != null) {
                            input.clear()
                            val count = minOf(read, input.remaining())
                            input.put(pcm, 0, count)
                            encoder.queueInputBuffer(inputIndex, 0, count, inputPtsUs, 0)
                            inputPtsUs += count * 1_000_000L / bytesPerSecond
                        } else {
                            encoder.queueInputBuffer(inputIndex, 0, 0, inputPtsUs, 0)
                        }
                    }
                    drainEncoder(encoder, output, info, muxerState, false)
                }

                // Clean end of stream so the last frames and the moov atom are written.
                runCatching { audioRecord.stop() }
                val eosIndex = encoder.dequeueInputBuffer(200000)
                if (eosIndex >= 0) {
                    encoder.queueInputBuffer(eosIndex, 0, 0, inputPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                }
                drainEncoder(encoder, output, info, muxerState, true)
            } catch (e: Exception) {
                failure = e.message ?: e.javaClass.simpleName
                Log.e(TAG, "Capture failed", e)
            } finally {
                CaptureState.recording = false
                CaptureState.level = 0f
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                recorder = null
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                if (muxerState.started) runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
                runCatching { target?.descriptor?.close() }
                if (!muxerState.started && failure == null) failure = "the encoder produced no audio"
                target?.let { finishTarget(it, failure) }
                runCatching { mediaProjection.stop() }
                projection = null
                started.set(false)
                stopSelf()
            }
        }
    }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        info: MediaCodec.BufferInfo,
        state: MuxerState,
        endOfStream: Boolean
    ) {
        var idle = 0
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (endOfStream) 10000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    idle++
                    if (idle > 100) return
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!state.started) {
                        state.trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        state.started = true
                    }
                }
                index >= 0 -> {
                    idle = 0
                    val buffer = codec.getOutputBuffer(index)
                    if (buffer != null && info.size > 0 && state.started) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(state.trackIndex, buffer, info)
                    }
                    val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(index, false)
                    if (isEos) return
                }
                else -> return
            }
        }
    }

    /** Writes into the folder the user picked on the stick, else the private folder. */
    private fun openTarget(fileName: String): Target {
        val drive = UsbDrive(this)
        val folder = drive.recordFolder()
        if (folder != null) {
            val created = drive.createRecordingFile(folder, fileName)
            if (created != null) {
                val descriptor = runCatching { contentResolver.openFileDescriptor(created, "rw") }.getOrNull()
                if (descriptor != null) {
                    return Target(drive.displayName(created) ?: fileName, null, created, descriptor)
                }
                drive.deleteDocument(created)
            }
            CaptureState.lastMessage = "USB folder is not writable, using the app's private folder."
        }
        val file = File(Recordings.directory(this), fileName)
        return Target(fileName, file, null, null)
    }

    private fun finishTarget(target: Target, failure: String?) {
        val size = when {
            target.uri != null -> UsbDrive(this).sizeOf(target.uri)
            target.file != null -> target.file.length()
            else -> 0L
        }
        if (size <= 0L) {
            if (target.uri != null) UsbDrive(this).deleteDocument(target.uri) else target.file?.delete()
            CaptureState.lastMessage = failure ?: "Stopped with no audio captured; the empty file was removed."
            return
        }
        val kilobytes = size / 1024
        CaptureState.lastMessage = buildString {
            append("Saved ")
            append(target.display)
            append(" (")
            append(kilobytes)
            append(" KB)")
            if (failure != null) {
                append(": ")
                append(failure)
            }
        }
    }

    private fun levelOf(pcm: ByteArray, count: Int): Float {
        var sum = 0.0
        var i = 0
        while (i + 1 < count) {
            val sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort()
            sum += sample.toDouble() * sample.toDouble()
            i += 2
        }
        val samples = (count / 2).coerceAtLeast(1)
        val rms = sqrt(sum / samples)
        return (rms / 8000.0).coerceIn(0.0, 1.0).toFloat()
    }

    private fun stopCapture(reason: String? = null) {
        if (reason != null) CaptureState.lastMessage = reason
        stopping.set(true)
        // Unblocks a pending read() so the capture thread can finish cleanly.
        runCatching { recorder?.stop() }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "VOLTY recording", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, AudioCaptureService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this, 22, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val launchIntent = PendingIntent.getActivity(
            this, 23, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("VOLTY-Drive is recording")
            .setContentText("Capturing permitted app playback as AAC/M4A")
            .setContentIntent(launchIntent)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause, "Stop", stopPending).build())
            .build()
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VOLTY"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        private const val CHANNEL_ID = "volty_recording"
        private const val NOTIFICATION_ID = 3401
        private const val ACTION_STOP = "com.volty.drive.STOP_RECORDING"
        private const val SAMPLE_RATE = 44100
        private const val CHANNELS = 2
        private const val BITS_PER_SAMPLE = 16
    }
}
