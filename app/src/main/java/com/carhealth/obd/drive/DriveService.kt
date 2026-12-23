package com.carhealth.obd.drive

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.carhealth.obd.app
import com.carhealth.obd.health.Explain
import com.carhealth.obd.health.format
import com.carhealth.obd.protocol.LivePid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps the connection alive with the screen off, and shows that it is running. */
class DriveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISCONNECT) app.hub.disconnect()
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            scope.launch {
                app.hub.state.map(::describe).distinctUntilChanged().collect { text ->
                    if (text == null) {
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java)
                            .notify(Notifier.DRIVE_ID, Notifier.drive(this@DriveService, text.first, text.second))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun enterForeground(): Boolean {
        val notification = Notifier.drive(this, "Watching your car", "Connecting")
        val device = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
        val location = if (Build.VERSION.SDK_INT >= 29 && app.tyres.hasPermission() && app.store.sensors.value.isNotEmpty()) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        } else 0
        // Location is refused when started from the background. Watching the engine still works without it.
        return listOf(device or location, device).distinct().any { type ->
            runCatching { ServiceCompat.startForeground(this, Notifier.DRIVE_ID, notification, type) }.isSuccess
        }
    }

    private fun describe(state: CarState): Pair<String, String>? = when (val link = state.link) {
        Link.Off -> null
        is Link.Connecting -> "Connecting to ${link.name}" to "Keep the ignition on"
        is Link.On -> state.health.verdict.headline to listOf(LivePid.COOLANT, LivePid.VOLTAGE)
            .mapNotNull { pid -> state.readings[pid]?.let { "${pid.label} ${pid.format(it)} ${pid.unit}, ${Explain.reading(pid, it, state.readings).text.substringBefore('.').lowercase()}" } }
            .joinToString(" · ")
    }

    companion object {
        const val ACTION_DISCONNECT = "com.carhealth.obd.DISCONNECT"

        fun start(context: Context) {
            // Android may refuse this from the background, for example when opened from the car screen.
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DriveService::class.java)) }
        }
    }
}
