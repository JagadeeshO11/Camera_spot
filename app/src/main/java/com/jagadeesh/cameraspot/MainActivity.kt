package com.jagadeesh.cameraspot

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 48, 28, 28)
        }
        layout.addView(TextView(this).apply {
            text = "Camera Spot NXT"
            textSize = 26f
        })
        layout.addView(TextView(this).apply {
            text = "Enable overlay permission and notification access to use the island."
            textSize = 16f
            setPadding(0, 18, 0, 24)
        })
        layout.addView(Button(this).apply {
            text = "Grant display-over-other-apps permission"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        })
        layout.addView(Button(this).apply {
            text = "Enable notification access"
            setOnClickListener { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        })
        layout.addView(Button(this).apply {
            text = "Start Dynamic Island"
            setOnClickListener {
                if (Settings.canDrawOverlays(this@MainActivity)) {
                    startForegroundService(Intent(this@MainActivity, IslandService::class.java))
                } else {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
            }
        })
        layout.addView(Button(this).apply {
            text = "Stop Dynamic Island"
            setOnClickListener { stopService(Intent(this@MainActivity, IslandService::class.java)) }
        })
        setContentView(layout)
    }
}
