package com.volty.drive.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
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
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import com.volty.drive.MainActivity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class AudioCaptureService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        private const val CHANNEL_ID = "volty_recording"
        private const val NOTIFICATION_ID = 3401
        private const val ACTION_STOP = "com.volty.drive.STOP_RECORDING"
    }

    private val stopping = AtomicBoolean(false)
    @Volatile private var worker: Thread? = null
    @Volatile private var projection: MediaProjection? = null
    @Volatile private var recorder: AudioRecord? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            return START_NOT_STICKY
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val resultData = if (Build.VERSION.SDK_INT >= 33)
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") (intent?.getParcelableExtra(EXTRA_RESULT_DATA) as? Intent)

        if (resultCode == 0 || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        createChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else startForeground(NOTIFICATION_ID, notification)

        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopCapture() }
            }, android.os.Handler(mainLooper))
            startWorker(projection ?: error("Projection unavailable"))
        } catch (e: Exception) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            android.util.Log.e("VOLTY", "Unable to start capture", e)
        }
        return START_NOT_STICKY
    }

    private fun startWorker(mediaProjection: MediaProjection) {
        stopping.set(false)
        worker = thread(name = "VOLTY-AudioCapture") {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            var codec: MediaCodec? = null
            var muxer: MediaMuxer? = null
            var muxerStarted = false
            var trackIndex = -1
            var output: File? = null
            try {
                val format = AudioFormat.Builder()
                    .setSampleRate(44100)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
                val config = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                val minBuffer = AudioRecord.getMinBufferSize(44100, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
                if (minBuffer <= 0) error("AudioRecord buffer configuration unsupported: $minBuffer")
                val bufferSize = minBuffer * 2
                val audioRecord = AudioRecord.Builder()
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferSize)
                    .setAudioPlaybackCaptureConfig(config)
                    .build()
                recorder = audioRecord
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) error("AudioRecord initialization failed")

                val mediaFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 44100, 2).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 128000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, bufferSize)
                }
                codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                codec!!.configure(mediaFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec!!.start()

                val dir = Recordings.directory(this)
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                output = File(dir, "VOLTY_$stamp.m4a")
                muxer = MediaMuxer(output!!.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

                audioRecord.startRecording()
                val pcm = ByteArray(bufferSize)
                val info = MediaCodec.BufferInfo()
                var inputPtsUs = 0L
                val bytesPerSecond = 44100L * 2L * 2L
                while (!stopping.get()) {
                    val read = audioRecord.read(pcm, 0, pcm.size)
                    if (read < 0) error("AudioRecord read failed: $read")
                    if (read == 0) continue
                    var inputIndex = codec!!.dequeueInputBuffer(10000)
                    if (inputIndex >= 0) {
                        val input = codec!!.getInputBuffer(inputIndex) ?: error("Encoder input buffer unavailable")
                        input.clear()
                        input.put(pcm, 0, read)
                        val pts = inputPtsUs
                        inputPtsUs += read * 1_000_000L / bytesPerSecond
                        codec!!.queueInputBuffer(inputIndex, 0, read, pts, 0)
                    }
                    drainEncoder(codec!!, muxer!!, info, false, onMuxerStarted = { index ->
                        trackIndex = index
                        muxerStarted = true
                    }, isMuxerStarted = { muxerStarted }, track = { trackIndex })
                }
                audioRecord.stop()
                val inputIndex = codec!!.dequeueInputBuffer(10000)
                if (inputIndex >= 0) codec!!.queueInputBuffer(inputIndex, 0, 0, inputPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                drainEncoder(codec!!, muxer!!, info, true, onMuxerStarted = { index ->
                    trackIndex = index
                    muxerStarted = true
                }, isMuxerStarted = { muxerStarted }, track = { trackIndex })
            } catch (e: Exception) {
                android.util.Log.e("VOLTY", "Capture failed", e)
                output?.takeIf { it.exists() && it.length() == 0L }?.delete()
            } finally {
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                recorder = null
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                if (muxerStarted) runCatching { muxer?.stop() }
                runCatching { muxer?.release() }
                stopSelf()
            }
        }
    }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        info: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onMuxerStarted: (Int) -> Unit,
        isMuxerStarted: () -> Boolean,
        track: () -> Int
    ) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (endOfStream) 10000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> return
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (isMuxerStarted()) error("Encoder output format changed twice")
                    onMuxerStarted(muxer.addTrack(codec.outputFormat))
                    muxer.start()
                }
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index) ?: error("Encoder output buffer unavailable")
                    if (info.size > 0 && isMuxerStarted()) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(track(), buffer, info)
                    }
                    val eos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(index, false)
                    if (eos) return
                }
            }
        }
    }

    private fun stopCapture() {
        if (stopping.compareAndSet(false, true)) {
            runCatching { recorder?.stop() }
        }
        if (worker == null) stopSelf()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "VOLTY recording", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, AudioCaptureService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 22, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        val launchIntent = PendingIntent.getActivity(this, 23, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("VOLTY-Drive is recording")
            .setContentText("Capturing permitted app playback as AAC/M4A")
            .setContentIntent(launchIntent)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause, "Stop", stopPending).build())
            .build()
    }

    override fun onDestroy() {
        stopCapture()
        runCatching { projection?.stop() }
        projection = null
        super.onDestroy()
    }
}
