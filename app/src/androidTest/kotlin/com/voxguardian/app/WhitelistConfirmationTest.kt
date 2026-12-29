package com.voxguardian.app

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.voxguardian.core.model.*
import com.voxguardian.core.observation.SignatureDatabase
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Explicit emulator popup/confirmation fixtures. No radio scanning or hardware identification. */
@RunWith(AndroidJUnit4::class)
class WhitelistConfirmationTest {
    private lateinit var context: Context
    private lateinit var repository: GuardianRepository
    private lateinit var previousBackup: ByteArray
    private val passphrase = "temporary whitelist test backup".toCharArray()
    private lateinit var observation: GuardianObservation
    private lateinit var event: ThreatEvent
    private lateinit var device: DeviceRecord
    private lateinit var notificationManager: NotificationManager

    @Before fun prepare() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        if (Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(NotificationChannel(EventNotifications.CHANNEL,
            "Security observations", NotificationManager.IMPORTANCE_DEFAULT))
        repository = context.guardian()
        await { repository.ready }
        assertNull(repository.state.value.storageError)
        assertFalse("Confirmation tests require stopped monitoring on the selected emulator", repository.state.value.monitoring)
        previousBackup = repository.backup(passphrase)
        repository.module(ModuleId.PAIRING, enabled = true)
        val key = "whitelist-test:${UUID.randomUUID()}"
        observation = GuardianObservation(ObservationSource.BLE, identityKey = key, address = key,
            name = "Whitelist confirmation fixture", event = "pairing_request",
            serviceUuids = setOf(SignatureDatabase.uuid("180d")))
        repository.observe(observation)
        device = repository.state.value.devices.single { it.key == key }
        event = repository.state.value.stored.events.last { it.module == ModuleId.PAIRING && it.deviceKey == key }
        assertTrue(device.fingerprint.isNotBlank())
    }

    @After fun cleanUp() {
        if (::event.isInitialized) notificationManager.cancel(EventNotificationPolicy.tag(event), EventNotificationPolicy.NOTIFICATION_ID)
        if (::previousBackup.isInitialized) repository.restore(previousBackup, passphrase)
        passphrase.fill('\u0000')
    }

    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 8_000L
        while (!condition() && SystemClock.elapsedRealtime() < deadline) Thread.sleep(25L)
        assertTrue("Timed out waiting for whitelist confirmation state", condition())
    }

    private fun awaitPopup(scenario: ActivityScenario<NotificationTrustActivity>, enabled: Boolean = true) {
        await {
            var ready = false
            scenario.onActivity { activity ->
                val dialog = activity.confirmationDialog
                ready = dialog?.isShowing == true && dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled == enabled
            }
            ready
        }
    }

    private fun trusted(): Boolean = repository.state.value.stored.config.whitelist.any { it.deviceKey == device.key }

    @Test fun postedNotificationOpensPopupAndCancelLeavesWhitelistUnchanged() {
        val before = repository.state.value.stored.config.whitelist
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        EventNotifications(context).post(event, repository.state.value.stored.config, device.fingerprint)
        await { notificationManager.activeNotifications.any { it.tag == EventNotificationPolicy.tag(event) } }
        val card = notificationManager.activeNotifications.single { it.tag == EventNotificationPolicy.tag(event) }
        val action = card.notification.actions.single { it.title.toString() == "Add to whitelist" }
        assertTrue(action.actionIntent.isActivity)
        assertTrue(action.isAuthenticationRequired)
        // Keep the app visible while exercising the real notification PendingIntent.
        ActivityScenario.launch(MainActivity::class.java).use {
            val monitor = instrumentation.addMonitor(NotificationTrustActivity::class.java.name, null, false)
            var popup: NotificationTrustActivity? = null
            try {
                action.actionIntent.send()
                popup = monitor.waitForActivityWithTimeout(8_000L) as? NotificationTrustActivity
                assertNotNull("Notification action must open its confirmation popup", popup)
                val activity = popup!!
                await {
                    var ready = false
                    instrumentation.runOnMainSync { ready = activity.confirmationDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled == true }
                    ready
                }
                assertEquals(before, repository.state.value.stored.config.whitelist)
                instrumentation.runOnMainSync {
                    val dialog = activity.confirmationDialog!!
                    assertTrue(requireNotNull(dialog.findViewById<TextView>(android.R.id.message)).text.contains("Authentication, impersonation"))
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
                }
            } finally {
                popup?.let { activity -> instrumentation.runOnMainSync { if (!activity.isFinishing) activity.finish() } }
                instrumentation.removeMonitor(monitor)
            }
        }
        assertEquals(before, repository.state.value.stored.config.whitelist)
    }

    @Test fun explicitConfirmationAddsOnlyTheCurrentDeviceAndKeepsSecurityChecks() {
        assertFalse(trusted())
        val modulesBefore = repository.state.value.stored.config.modules
        ActivityScenario.launch<NotificationTrustActivity>(NotificationTrustActivity.createIntent(context, event, device.fingerprint)).use { scenario ->
            awaitPopup(scenario)
            assertFalse(trusted())
            scenario.onActivity { it.confirmationDialog!!.getButton(AlertDialog.BUTTON_POSITIVE).performClick() }
        }
        val entry = repository.state.value.stored.config.whitelist.single { it.deviceKey == device.key && it.locationId == null }
        assertEquals(device.fingerprint, entry.fingerprint)
        assertFalse(entry.watchlisted)
        assertTrue(entry.modules.isEmpty())
        assertEquals(modulesBefore, repository.state.value.stored.config.modules)
        assertFalse(context.packageManager.getActivityInfo(ComponentName(context, NotificationTrustActivity::class.java), 0).exported)
    }

    @Test fun identityChangedWhilePopupIsOpenCannotBeWhitelisted() {
        ActivityScenario.launch<NotificationTrustActivity>(NotificationTrustActivity.createIntent(context, event, device.fingerprint)).use { scenario ->
            awaitPopup(scenario)
            repository.observe(observation.copy(timestamp = observation.timestamp + 3_000L,
                serviceUuids = setOf(SignatureDatabase.uuid("180f"))))
            assertNotEquals(device.fingerprint, repository.state.value.devices.single { it.key == device.key }.fingerprint)
            scenario.onActivity { it.confirmationDialog!!.getButton(AlertDialog.BUTTON_POSITIVE).performClick() }
            awaitPopup(scenario, enabled = false)
            assertFalse(trusted())
        }
        assertFalse(repository.confirmNotificationTrust(event.id, device.key, device.fingerprint))
    }

    @Test fun insufficientIdentityAndRemovedEventCannotGrantTrust() {
        ActivityScenario.launch<NotificationTrustActivity>(NotificationTrustActivity.createIntent(context, event, "")).use { scenario ->
            awaitPopup(scenario, enabled = false)
            assertFalse(trusted())
        }
        repository.ignoreEvent(event.id)
        assertFalse(repository.confirmNotificationTrust(event.id, device.key, device.fingerprint))
        assertFalse(trusted())
    }

    @Test fun oldDirectTrustBroadcastCannotBypassConfirmation() {
        val before = repository.state.value.stored.config.whitelist
        val legacy = Intent(context, EventActionReceiver::class.java).setAction("trust")
            .putExtra("event", event.id).putExtra("key", device.key).putExtra("fingerprint", device.fingerprint)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { EventActionReceiver().onReceive(context, legacy) }
        assertEquals(before, repository.state.value.stored.config.whitelist)
    }
}
