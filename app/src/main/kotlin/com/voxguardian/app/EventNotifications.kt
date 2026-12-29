package com.voxguardian.app

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.voxguardian.core.model.*

/** One active card per finding scope. History and detector cooldowns remain independent. */
internal class EventNotifications(private val context: Context) {
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    fun post(event: ThreatEvent, config: GuardianConfig, fingerprint: String? = null): Unit = synchronized(lock) {
        if (!EventNotificationPolicy.shouldNotify(event, config)) return@synchronized
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return@synchronized
        val tag = EventNotificationPolicy.tag(event)
        val active = manager.activeNotifications.firstOrNull { it.tag == tag && it.id == EventNotificationPolicy.NOTIFICATION_ID }
        val visibleSeverity = active?.notification?.extras?.getInt(EventNotificationPolicy.EXTRA_SEVERITY, -1)
            ?.let { Severity.entries.getOrNull(it) }
        val visibleEvent = active?.notification?.extras?.getString(EventNotificationPolicy.EXTRA_EVENT_ID)
        val pending = latestPosted[tag]?.takeIf { it.eventId != visibleEvent &&
            SystemClock.elapsedRealtime() - it.postedAt in 0..5_000L }
        val previous = pending?.severity ?: visibleSeverity
        // A routine update must not replace an undismissed warning with weaker evidence.
        if (previous != null && previous.ordinal > event.severity.ordinal) return@synchronized
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_guardian)
            .setContentTitle(event.title).setContentText(event.explanation)
            .setStyle(NotificationCompat.BigTextStyle().bigText(event.explanation))
            .setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(!EventNotificationPolicy.shouldAlertAgain(previous, event.severity))
            .addExtras(Bundle().apply {
                putString(EventNotificationPolicy.EXTRA_EVENT_ID, event.id)
                putInt(EventNotificationPolicy.EXTRA_SEVERITY, event.severity.ordinal)
            })
            .setPublicVersion(NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_guardian)
                .setContentTitle("Vox Guardian").setContentText("Security observation. Unlock to inspect details.").build())
        if (event.action == ResponseAction.ASK) {
            val actions = listOf("Ignore event" to "ignore") +
                if (event.deviceKey != null) listOf("Ignore 1 hour" to "temporary") else emptyList()
            actions.forEachIndexed { i, (label, action) ->
                val intent = Intent(context, EventActionReceiver::class.java)
                    .setData(Uri.parse("voxguardian://event/${event.id}/$action"))
                    .setAction(action).putExtra("event", event.id).putExtra("key", event.deviceKey)
                    .putExtra("fingerprint", fingerprint)
                val pending = PendingIntent.getBroadcast(context, event.id.hashCode() + i, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                builder.addAction(NotificationCompat.Action.Builder(0, label, pending).setAuthenticationRequired(true).build())
            }
        }
        if (event.deviceKey != null) {
            val confirmation = PendingIntent.getActivity(context, event.id.hashCode(),
                NotificationTrustActivity.createIntent(context, event, fingerprint),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            builder.addAction(NotificationCompat.Action.Builder(0, "Add to whitelist", confirmation)
                .setAuthenticationRequired(true).build())
        }
        val previousMarker = latestPosted[tag]
        latestPosted[tag] = Posted(event.id, event.severity, SystemClock.elapsedRealtime())
        try {
            manager.notify(tag, EventNotificationPolicy.NOTIFICATION_ID, builder.build())
        } catch (error: Exception) {
            if (previousMarker == null) latestPosted.remove(tag) else latestPosted[tag] = previousMarker
            throw error
        }
        if (latestPosted.size > 256) latestPosted.remove(latestPosted.keys.first())
    }

    /** Remove old random-ID cards and cards whose notification preference was disabled. */
    fun reconcile(events: List<ThreatEvent>, config: GuardianConfig): Unit = synchronized(lock) {
        val byId = events.associateBy { it.id }
        manager.activeNotifications.filter { it.notification.channelId == CHANNEL }.forEach { active ->
            val event = byId[latestPosted[active.tag]?.eventId ?: active.notification.extras.getString(EventNotificationPolicy.EXTRA_EVENT_ID)]
            if (event == null || active.id != EventNotificationPolicy.NOTIFICATION_ID ||
                active.tag != EventNotificationPolicy.tag(event) || !EventNotificationPolicy.shouldNotify(event, config)) {
                manager.cancel(active.tag, active.id)
                latestPosted.remove(active.tag)
            }
        }
    }

    /** An action from an older card cannot dismiss its newer replacement. */
    fun cancel(event: ThreatEvent): Unit = synchronized(lock) {
        val tag = EventNotificationPolicy.tag(event)
        // NotificationManager snapshots can briefly lag behind a successful post.
        if (latestPosted[tag]?.let { it.eventId != event.id } == true) return@synchronized
        val active = manager.activeNotifications.firstOrNull { it.tag == tag && it.id == EventNotificationPolicy.NOTIFICATION_ID }
        if (active?.notification?.extras?.getString(EventNotificationPolicy.EXTRA_EVENT_ID) == event.id) {
            manager.cancel(tag, EventNotificationPolicy.NOTIFICATION_ID)
            latestPosted.remove(tag)
        }
        // Compatibility with cards posted before stable tags were introduced.
        manager.activeNotifications.firstOrNull { it.tag == null && it.id == event.id.hashCode() && it.notification.channelId == CHANNEL }
            ?.let { manager.cancel(it.id) }
    }

    companion object {
        const val CHANNEL = "events"
        private val lock = Any()
        private data class Posted(val eventId: String, val severity: Severity, val postedAt: Long)
        private val latestPosted = LinkedHashMap<String, Posted>()
    }
}
