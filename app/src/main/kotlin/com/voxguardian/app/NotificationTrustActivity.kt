package com.voxguardian.app

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.voxguardian.core.model.DeviceRecord
import com.voxguardian.core.model.ThreatEvent

/** A notification can request a review; only the unlocked positive button can grant trust. */
class NotificationTrustActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val repository get() = guardian()
    private var eventId: String? = null
    private var deviceKey: String? = null
    private var fingerprint: String? = null
    private var deadline = 0L
    internal var confirmationDialog: AlertDialog? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        eventId = intent.getStringExtra(EXTRA_EVENT)?.takeIf { it.length in 1..100 }
        deviceKey = intent.getStringExtra(EXTRA_KEY)?.takeIf { it.length in 1..256 }
        fingerprint = intent.getStringExtra(EXTRA_FINGERPRINT)?.takeIf { it.length <= 256 }
        deadline = SystemClock.elapsedRealtime() + 8_000L
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacksAndMessages(null)
        if (getSystemService(KeyguardManager::class.java).isDeviceLocked) { finish(); return }
        if (confirmationDialog == null) {
            confirmationDialog = AlertDialog.Builder(this)
                .setTitle("Add to whitelist?")
                .setMessage("Loading current device details…")
                .setPositiveButton("Add to whitelist", null)
                .setNegativeButton("Cancel") { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .create().also { dialog ->
                    dialog.show()
                    // Configure synchronously: a deferred OnShow callback could undo refresh().
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                        isEnabled = false
                        setOnClickListener { confirm() }
                    }
                }
        }
        refresh()
    }

    private fun currentDevice(): DeviceRecord? {
        val state = repository.state.value
        if (!repository.ready || state.storageError != null || fingerprint.isNullOrBlank()) return null
        if (state.stored.events.none { it.id == eventId && it.deviceKey == deviceKey }) return null
        return state.devices.firstOrNull { it.key == deviceKey && it.fingerprint == fingerprint }
    }

    private fun refresh() {
        if (isFinishing || isDestroyed) return
        if (!repository.ready && SystemClock.elapsedRealtime() < deadline) {
            handler.postDelayed({ refresh() }, 50L)
            return
        }
        val device = currentDevice()
        val dialog = confirmationDialog ?: return
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = device != null
        dialog.setMessage(if (device == null) INVALID_IDENTITY else {
            val label = (device.name ?: device.identification?.label)?.takeIf { it.isNotBlank() } ?: "This device"
            "$label\n\nSuppress ordinary alerts for this observed identity at all places until you remove it. " +
                "Authentication, impersonation and security downgrade checks remain enabled."
        })
    }

    private fun confirm() {
        val approved = !getSystemService(KeyguardManager::class.java).isDeviceLocked && runCatching {
            repository.confirmNotificationTrust(eventId.orEmpty(), deviceKey.orEmpty(), fingerprint.orEmpty())
        }.getOrDefault(false)
        if (!approved) {
            confirmationDialog?.setMessage(INVALID_IDENTITY)
            confirmationDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = false
            return
        }
        repository.state.value.stored.events.firstOrNull { it.id == eventId }?.let { event ->
            runCatching { EventNotifications(this).cancel(event) }
        }
        finish()
    }

    override fun onPause() {
        handler.removeCallbacksAndMessages(null)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        confirmationDialog?.dismiss()
        confirmationDialog = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_EVENT = "event"
        private const val EXTRA_KEY = "key"
        private const val EXTRA_FINGERPRINT = "fingerprint"
        private const val INVALID_IDENTITY = "The current device identity cannot be confirmed. No whitelist entry was added. " +
            "Inspect the device again after a fresh observation. A name or address alone is insufficient."

        fun createIntent(context: Context, event: ThreatEvent, fingerprint: String?): Intent =
            Intent(context, NotificationTrustActivity::class.java)
                .setData(Uri.parse("voxguardian://event/${event.id}/confirm-trust"))
                .putExtra(EXTRA_EVENT, event.id)
                .putExtra(EXTRA_KEY, event.deviceKey)
                .putExtra(EXTRA_FINGERPRINT, fingerprint)
    }
}
