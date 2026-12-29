package com.voxguardian.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.voxguardian.core.model.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Real Android notification posting on an explicitly selected test emulator; no RF scanning. */
@RunWith(AndroidJUnit4::class)
class EventNotificationsTest {
    private lateinit var context: Context
    private lateinit var manager: NotificationManager
    private lateinit var notifications: EventNotifications
    private val fixtureTags = mutableSetOf<String>()
    private val legacyIds = mutableSetOf<Int>()
    private val monitoringTag = "notification-test:${UUID.randomUUID()}"
    private val monitoringId = 99_001

    @Before fun prepare() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        context = instrumentation.targetContext
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(EventNotifications.CHANNEL, "Security observations", NotificationManager.IMPORTANCE_DEFAULT))
        manager.createNotificationChannel(NotificationChannel("monitoring", "Monitoring status", NotificationManager.IMPORTANCE_LOW))
        notifications = EventNotifications(context)
        assertTrue("Notification permission must be available on the selected emulator", manager.areNotificationsEnabled())
    }

    @After fun cleanUp() {
        fixtureTags.forEach { manager.cancel(it, EventNotificationPolicy.NOTIFICATION_ID) }
        legacyIds.forEach { manager.cancel(it) }
        manager.cancel(monitoringTag, monitoringId)
        await { manager.activeNotifications.none { it.tag in fixtureTags || it.tag == monitoringTag || (it.tag == null && it.id in legacyIds) } }
    }

    private fun event(module: ModuleId = ModuleId.FOLLOWING, severity: Severity = Severity.MEDIUM): ThreatEvent =
        ThreatEvent(timestamp = System.currentTimeMillis(), module = module, title = "Notification test",
            explanation = "Synthetic notification fixture", evidence = emptyList(), confidence = ConfidenceScores(),
            severity = severity, deviceKey = "notification-test:${UUID.randomUUID()}").also {
            fixtureTags += EventNotificationPolicy.tag(it)
        }

    private fun card(event: ThreatEvent): StatusBarNotification? = manager.activeNotifications.firstOrNull {
        it.tag == EventNotificationPolicy.tag(event) && it.id == EventNotificationPolicy.NOTIFICATION_ID
    }

    private fun latest(event: ThreatEvent): Boolean =
        card(event)?.notification?.extras?.getString(EventNotificationPolicy.EXTRA_EVENT_ID) == event.id

    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 8_000L
        while (!condition() && SystemClock.elapsedRealtime() < deadline) Thread.sleep(25)
        assertTrue("Timed out waiting for Android notification state", condition())
    }

    private fun remainsTrue(condition: () -> Boolean) {
        // NotificationManager queues posts/cancels; observe the no-op case beyond the call's return.
        val deadline = SystemClock.elapsedRealtime() + 300L
        do {
            assertTrue("Android notification state unexpectedly changed", condition())
            Thread.sleep(25)
        } while (SystemClock.elapsedRealtime() < deadline)
    }

    @Test fun routineFindingsStaySilentUnlessTheirModuleOptsIn() {
        val routine = event(ModuleId.TRACKERS, Severity.INFO)
        val low = event(ModuleId.STATIONARY, Severity.LOW)
        val config = GuardianConfig()
        notifications.post(routine, config)
        notifications.post(low, config)
        remainsTrue { card(routine) == null && card(low) == null }

        val optedIn = config.copy(modules = config.modules + (ModuleId.TRACKERS to ModuleConfig(notifyRoutine = true)))
        notifications.post(routine, optedIn)
        await { latest(routine) }
        notifications.post(low, optedIn)
        remainsTrue { card(low) == null }
        assertEquals(Severity.INFO.ordinal, card(routine)!!.notification.extras.getInt(EventNotificationPolicy.EXTRA_SEVERITY))
        notifications.reconcile(listOf(routine), config)
        await { card(routine) == null }
    }

    @Test fun repeatUpdatesOneCardQuietlyAndEscalationCanAlertWithoutBeingDowngraded() {
        val first = event()
        val config = GuardianConfig()
        notifications.post(first, config)
        await { latest(first) }
        assertEquals(0, card(first)!!.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        val whitelist = card(first)!!.notification.actions.single { it.title.toString() == "Add to whitelist" }
        assertTrue(whitelist.actionIntent.isActivity)
        assertTrue(whitelist.isAuthenticationRequired)

        val repeat = first.copy(id = UUID.randomUUID().toString(), timestamp = first.timestamp + 1)
        notifications.post(repeat, config)
        await { latest(repeat) }
        assertEquals(1, manager.activeNotifications.count { it.tag == EventNotificationPolicy.tag(first) })
        assertNotEquals(0, card(repeat)!!.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE)

        val escalated = repeat.copy(id = UUID.randomUUID().toString(), severity = Severity.HIGH)
        notifications.post(escalated, config)
        EventNotifications(context).cancel(first) // Also reject a stale action before the system snapshot catches up.
        await { latest(escalated) }
        assertEquals(0, card(escalated)!!.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        assertEquals(Severity.HIGH.ordinal, card(escalated)!!.notification.extras.getInt(EventNotificationPolicy.EXTRA_SEVERITY))

        notifications.post(repeat.copy(id = UUID.randomUUID().toString()), config)
        remainsTrue { latest(escalated) }
        EventNotifications(context).cancel(first) // Receiver uses a different presenter instance.
        remainsTrue { latest(escalated) }
        notifications.cancel(escalated)
        await { card(escalated) == null }
    }

    @Test fun reconciliationRemovesLegacyAndDisabledCardsWhileKeepingMonitoringStatus() {
        val current = event()
        val config = GuardianConfig()
        notifications.post(current, config)
        await { latest(current) }

        val legacyId = event(ModuleId.TRACKERS, Severity.INFO).id.hashCode()
        legacyIds += legacyId
        manager.notify(legacyId, NotificationCompat.Builder(context, EventNotifications.CHANNEL)
            .setSmallIcon(R.drawable.ic_guardian).setContentTitle("Legacy fixture").build())
        manager.notify(monitoringTag, monitoringId, NotificationCompat.Builder(context, "monitoring")
            .setSmallIcon(R.drawable.ic_guardian).setContentTitle("Monitoring fixture").build())
        await { manager.activeNotifications.any { it.tag == null && it.id == legacyId } &&
            manager.activeNotifications.any { it.tag == monitoringTag && it.id == monitoringId } }

        notifications.reconcile(listOf(current), config)
        await { manager.activeNotifications.none { it.tag == null && it.id == legacyId } }
        assertTrue(latest(current))
        assertTrue(manager.activeNotifications.any { it.tag == monitoringTag && it.id == monitoringId })

        val disabled = config.copy(modules = config.modules + (ModuleId.FOLLOWING to ModuleConfig(enabled = false)))
        notifications.reconcile(listOf(current), disabled)
        await { card(current) == null }
        assertTrue(manager.activeNotifications.any { it.tag == monitoringTag && it.id == monitoringId })
    }

    @Test fun immediatePostsDoNotDowngradeOrRealertBeforeAndroidSnapshotsCatchUp() {
        val high = event(severity = Severity.HIGH)
        val config = GuardianConfig()
        notifications.post(high, config)
        notifications.post(high.copy(id = UUID.randomUUID().toString(), severity = Severity.MEDIUM), config)
        val repeat = high.copy(id = UUID.randomUUID().toString())
        notifications.post(repeat, config)
        EventNotifications(context).cancel(high)
        await { latest(repeat) }
        assertEquals(Severity.HIGH.ordinal, card(repeat)!!.notification.extras.getInt(EventNotificationPolicy.EXTRA_SEVERITY))
        assertNotEquals(0, card(repeat)!!.notification.flags and Notification.FLAG_ONLY_ALERT_ONCE)
    }
}
