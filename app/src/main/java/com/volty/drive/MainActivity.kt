package com.volty.drive

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import com.volty.drive.audio.AudioCaptureService
import com.volty.drive.audio.Recording
import com.volty.drive.shizuku.ShizukuShell
import com.volty.drive.storage.UsbDrive
import com.volty.drive.ui.DiagScreen
import com.volty.drive.ui.DriveScreen
import com.volty.drive.ui.HomeScreen
import com.volty.drive.ui.RecordScreen

class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var drive: UsbDrive
    private val projectionRequest = 900
    private val permissionRequest = 901
    private val treeRequest = 902
    private val folderStack = ArrayDeque<Uri>()
    private var screenName = "HOME"
    private var player: MediaPlayer? = null

    private val shizukuObserver: () -> Unit = {
        if (screenName == "HOME") showHome()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0A0E19.toInt()
        window.navigationBarColor = 0xFF0A0E19.toInt()
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0A0E19.toInt())
        }
        setContentView(root)
        drive = UsbDrive(this)
        ShizukuShell.init(this)
        ShizukuShell.addObserver(shizukuObserver)
        showHome()
    }

    override fun onResume() {
        super.onResume()
        if (screenName == "HOME") showHome()
    }

    override fun onDestroy() {
        ShizukuShell.removeObserver(shizukuObserver)
        ShizukuShell.release()
        player?.let { runCatching { it.release() } }
        player = null
        super.onDestroy()
    }

    private fun render(name: String, content: LinearLayout) {
        screenName = name
        root.removeAllViews()
        val header = TextView(this).apply {
            text = "VOLTY  /  $name"
            textSize = 20f
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(20, 22, 20, 14)
        }
        root.addView(header)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(4, 4, 4, 10)
        }
        listOf("Home", "Drive", "Record", "Diagnostics").forEach { label ->
            nav.addView(Button(this).apply {
                text = label
                textSize = 10f
                setOnClickListener {
                    when (label) {
                        "Home" -> showHome()
                        "Drive" -> showDrive()
                        "Record" -> showRecord()
                        else -> showDiagnostics()
                    }
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav)
    }

    private fun showHome(): Unit = render(
        "HOME",
        HomeScreen(
            this,
            onDrive = { showDrive() },
            onRecord = { showRecord() },
            onDiagnostics = { showDiagnostics() },
            onRefresh = { showHome() }
        )
    )

    private fun showDrive() {
        if (folderStack.isEmpty()) {
            val saved = drive.savedTree()
            if (saved != null) folderStack.addLast(saved.uri)
        }
        val current = folderStack.lastOrNull()
        val entries = if (current != null) drive.children(current) else emptyList()
        render(
            "DRIVE",
            DriveScreen(
                this,
                volumes = drive.removableVolumes(),
                folderUri = current,
                folderLabel = if (current != null) (drive.displayName(current) ?: current.toString()) else "",
                entries = entries,
                recordTargetLabel = drive.recordFolderLabel(),
                onUp = {
                    if (folderStack.size > 1) folderStack.removeLast()
                    showDrive()
                },
                onOpen = { uri ->
                    folderStack.addLast(uri)
                    showDrive()
                },
                onChooseFolder = {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                                or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                        )
                    }
                    startActivityForResult(intent, treeRequest)
                },
                onUseHere = {
                    if (current == null) {
                        Toast.makeText(this, "Choose a folder first.", Toast.LENGTH_SHORT).show()
                    } else {
                        drive.saveRecordFolder(current)
                        Toast.makeText(this, "Recordings will be written to this folder.", Toast.LENGTH_SHORT).show()
                        showDrive()
                    }
                },
                onRefresh = { showDrive() }
            )
        )
    }

    private fun showRecord(): Unit = render(
        "RECORD",
        RecordScreen(
            this,
            onStart = { requestCapture() },
            onStop = { stopService(Intent(this, AudioCaptureService::class.java)) },
            onRefresh = { showRecord() },
            onPlay = { recording -> play(recording) }
        )
    )

    private fun showDiagnostics(): Unit = render("DIAGNOSTICS", DiagScreen(this))

    private fun play(recording: Recording) {
        runCatching {
            player?.let { runCatching { it.release() } }
            val mediaPlayer = MediaPlayer()
            val uri = recording.uri
            if (uri != null) {
                mediaPlayer.setDataSource(this, uri)
            } else {
                mediaPlayer.setDataSource(recording.path)
            }
            mediaPlayer.setOnCompletionListener { finished ->
                runCatching { finished.release() }
                if (player === finished) player = null
            }
            mediaPlayer.setOnErrorListener { failed, _, _ ->
                runCatching { failed.release() }
                if (player === failed) player = null
                true
            }
            mediaPlayer.prepare()
            mediaPlayer.start()
            player = mediaPlayer
        }.onFailure {
            Toast.makeText(this, "Playback failed: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestCapture() {
        val missing = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            missing += Manifest.permission.RECORD_AUDIO
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            missing += Manifest.permission.POST_NOTIFICATIONS
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), permissionRequest)
            return
        }
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), projectionRequest)
    }

    @Deprecated("Uses the activity result API available on every supported version")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            projectionRequest -> {
                if (resultCode == RESULT_OK && data != null) {
                    val service = Intent(this, AudioCaptureService::class.java).apply {
                        putExtra(AudioCaptureService.EXTRA_RESULT_CODE, resultCode)
                        putExtra(AudioCaptureService.EXTRA_RESULT_DATA, data)
                    }
                    startForegroundService(service)
                } else {
                    Toast.makeText(this, "Screen/audio capture consent was not granted.", Toast.LENGTH_LONG).show()
                }
            }

            treeRequest -> {
                val returned = data
                val uri = returned?.data
                if (resultCode == RESULT_OK && returned != null && uri != null) {
                    try {
                        val flags = returned.flags and (
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            )
                        contentResolver.takePersistableUriPermission(uri, flags)
                        drive.saveTree(uri)
                        folderStack.clear()
                        showDrive()
                        Toast.makeText(this, "Folder access saved.", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Could not save folder access: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    @Deprecated("Kept for the permission flow on every supported version")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == permissionRequest) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                requestCapture()
            } else {
                Toast.makeText(this, "Required permission was denied.", Toast.LENGTH_LONG).show()
            }
        }
    }
}
