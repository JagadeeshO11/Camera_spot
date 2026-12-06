package com.jagadeesh.cameraspot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ChargingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = when (intent.action) {
            Intent.ACTION_POWER_CONNECTED -> "CHARGING"
            Intent.ACTION_POWER_DISCONNECTED -> "DISCHARGING"
            else -> return
        }
        context.startForegroundService(Intent(context, IslandService::class.java).apply { this.action = action })
    }
}
