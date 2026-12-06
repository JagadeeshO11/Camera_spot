package com.jagadeesh.cameraspot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

class IslandService : Service() {
    private var windowManager: WindowManager? = null
    private var island: TextView? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification: Notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, "island_status")
                .setContentTitle("Camera Spot is active")
                .setContentText("Dynamic Island overlay is running")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true).build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this).setContentTitle("Camera Spot is active")
                .setSmallIcon(android.R.drawable.ic_menu_view).build()
        }
        startForeground(41, notification)
        showIsland("Camera Spot")
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("island_status", "Island status", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun showIsland(message: String) {
        if (island == null) {
            windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            island = TextView(this).apply {
                text = message
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setBackgroundColor(Color.BLACK)
                setPadding(26, 10, 26, 10)
            }
            val cutoutTop = if (Build.VERSION.SDK_INT >= 28) {
                resources.displayMetrics.density.let { (24 * it).toInt() }
            } else 24
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = cutoutTop
            }
            try { windowManager?.addView(island, params) } catch (_: Exception) { stopSelf() }
        } else {
            island?.text = message
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "CHARGING" -> showIsland("⚡ Charging")
            "DISCHARGING" -> showIsland("Battery charging stopped")
            "NOTIFICATION" -> showIsland(intent.getStringExtra("text") ?: "New notification")
            "MEDIA" -> showIsland(intent.getStringExtra("text") ?: "Now playing")
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try { island?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
        island = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
