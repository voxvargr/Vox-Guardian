package com.voxguardian.app

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.*
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        val pending = goAsync()
        val repo = context.guardian()
        val handler = Handler(Looper.getMainLooper())
        val deadline = System.currentTimeMillis() + 6000
        val check = object : Runnable {
            override fun run() {
                if (!repo.ready && System.currentTimeMillis() < deadline) { handler.postDelayed(this, 100); return }
                if (repo.ready && repo.state.value.stored.resumeAfterReboot && repo.state.value.stored.monitoringRequested && repo.state.value.storageError == null) MonitoringService.start(context)
                pending.finish()
            }
        }
        handler.post(check)
    }
}

class EventActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = context.guardian()
        if (!repo.ready) return
        val event = intent.getStringExtra("event") ?: return
        val storedEvent = repo.state.value.stored.events.firstOrNull { it.id == event } ?: return
        val key = intent.getStringExtra("key")
        if (key != storedEvent.deviceKey) return
        val fingerprint = intent.getStringExtra("fingerprint")
        // An old notification cannot grant trust to a changed device identity.
        val device = repo.state.value.devices.firstOrNull { it.key == key && it.fingerprint.isNotBlank() && it.fingerprint == fingerprint }
        when (intent.action) {
            "ignore" -> repo.ignoreEvent(event)
            "temporary" -> device?.let { repo.trust(it, minutes = 60) }
            "trust" -> device?.let { repo.trust(it) }
        }
        context.getSystemService(NotificationManager::class.java).cancel(event.hashCode())
    }
}

class GuardianTile : TileService() {
    override fun onStartListening() {
        val active = guardian().state.value.monitoring
        qsTile?.apply { state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() }
    }
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated") // Legacy overload is called only on API 31-33.
    override fun onClick() {
        when (guardian().state.value.stored.tileAction) {
            "Sweep" -> MonitoringService.sweep(this)
            "Dashboard" -> {
                val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (android.os.Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
                else startActivityAndCollapse(intent)
            }
            else -> if (guardian().state.value.monitoring) MonitoringService.stop(this) else MonitoringService.start(this)
        }
        onStartListening()
    }
}
