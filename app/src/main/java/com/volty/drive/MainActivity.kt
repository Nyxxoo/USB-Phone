package com.volty.drive

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import android.view.Gravity
import android.widget.Toast
import androidx.core.app.ActivityCompat
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val requestCode = 41

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(10, 14, 25)
        window.navigationBarColor = Color.rgb(10, 14, 25)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 48, 28, 24)
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.rgb(10, 14, 25))
        }
        val title = TextView(this).apply {
            text = "VOLTY"
            textSize = 34f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "DRIVE  •  LIVE AUDIO / USB EXPERIMENT"
            textSize = 12f
            setTextColor(Color.rgb(120, 190, 255))
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "Checking Shizuku…"
            textSize = 16f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 36, 0, 24)
        }
        val shizukuButton = Button(this).apply {
            text = "Check Shizuku"
            setOnClickListener { updateShizukuStatus() }
        }
        val audioButton = Button(this).apply {
            text = "Request microphone permission"
            setOnClickListener {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this@MainActivity,
                        arrayOf(Manifest.permission.RECORD_AUDIO), requestCode)
                } else {
                    Toast.makeText(this@MainActivity, "Permission granted. Live app-audio capture needs a separate MediaProjection consent flow.", Toast.LENGTH_LONG).show()
                }
            }
        }
        val note = TextView(this).apply {
            text = "Prototype build. USB Mass Storage is not enabled yet: it requires compatible kernel USB-gadget support. Shizuku does not grant root access."
            textSize = 13f
            setTextColor(Color.rgb(170, 180, 198))
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
        }
        root.addView(title)
        root.addView(subtitle)
        root.addView(status)
        root.addView(shizukuButton)
        root.addView(audioButton)
        root.addView(note)
        setContentView(root)
        updateShizukuStatus()
    }

    private fun updateShizukuStatus() {
        status.text = try {
            if (Shizuku.pingBinder()) "Shizuku: connected" else "Shizuku: not running / not connected"
        } catch (_: Throwable) {
            "Shizuku: unavailable"
        }
    }
}
