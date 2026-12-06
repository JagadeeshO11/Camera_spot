package com.jagadeesh.cameraspot

import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class IslandNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn?.notification ?: return
        val extras = n.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val body = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        val text = listOf(title, body).filter { it.isNotBlank() }.joinToString(": ").take(90)
        if (text.isNotBlank()) {
            startForegroundService(Intent(this, IslandService::class.java).apply {
                action = "NOTIFICATION"
                putExtra("text", text)
            })
        }
    }
}
