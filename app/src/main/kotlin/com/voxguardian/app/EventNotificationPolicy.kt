package com.voxguardian.app

import com.voxguardian.core.model.GuardianConfig
import com.voxguardian.core.model.Severity
import com.voxguardian.core.model.ThreatEvent
import java.security.MessageDigest

/** Notification presentation only. Detectors still retain routine findings in local history. */
internal object EventNotificationPolicy {
    // The monitoring foreground notification owns ID 1. Tags separate individual findings.
    const val NOTIFICATION_ID = 2
    const val EXTRA_EVENT_ID = "com.voxguardian.eventId"
    const val EXTRA_SEVERITY = "com.voxguardian.severity"

    fun shouldNotify(event: ThreatEvent, config: GuardianConfig): Boolean =
        config.enabled(event.module) && (event.severity >= Severity.MEDIUM || config.modules[event.module]?.notifyRoutine == true)

    /** Repeated event UUIDs share a card; raw local identifiers never become notification tags. */
    fun tag(event: ThreatEvent): String {
        val scope = event.scopeKey ?: event.deviceKey ?: "network"
        val digest = MessageDigest.getInstance("SHA-256").digest("${event.module.name}\u0000$scope".toByteArray(Charsets.UTF_8))
        return "finding:" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun shouldAlertAgain(previousSeverity: Severity?, nextSeverity: Severity): Boolean =
        previousSeverity == null || nextSeverity > previousSeverity
}
