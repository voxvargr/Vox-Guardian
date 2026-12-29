package com.voxguardian.app

import com.voxguardian.core.model.*
import org.junit.Assert.*
import org.junit.Test

class EventNotificationPolicyTest {
    private fun event(module: ModuleId = ModuleId.FOLLOWING, severity: Severity = Severity.MEDIUM,
                      key: String? = "private-device", scope: String? = null) = ThreatEvent(
        timestamp = 1_000L, module = module, title = "Finding", explanation = "Observed evidence",
        evidence = emptyList(), confidence = ConfidenceScores(), severity = severity, deviceKey = key, scopeKey = scope)

    @Test fun routineSightingsAreRetainedWithoutNotificationsByDefault() {
        val config = GuardianConfig()
        assertFalse(EventNotificationPolicy.shouldNotify(event(ModuleId.TRACKERS, Severity.INFO), config))
        assertFalse(EventNotificationPolicy.shouldNotify(event(ModuleId.STATIONARY, Severity.LOW), config))
        assertFalse(EventNotificationPolicy.shouldNotify(event(ModuleId.DNS_PROXY, Severity.LOW), config))
    }

    @Test fun followingAndAuthenticationFindingsStillNotify() {
        val config = GuardianConfig()
        assertTrue(EventNotificationPolicy.shouldNotify(event(ModuleId.FOLLOWING), config))
        assertTrue(EventNotificationPolicy.shouldNotify(event(ModuleId.BLUETOOTH_IDENTITY, Severity.HIGH), config))
        val wifi = config.copy(modules = config.modules + (ModuleId.WIFI_FOLLOWING to ModuleConfig(enabled = true)))
        assertTrue(EventNotificationPolicy.shouldNotify(event(ModuleId.WIFI_FOLLOWING), wifi))
    }

    @Test fun routineOptInAppliesOnlyToItsEnabledModule() {
        val config = GuardianConfig().let { it.copy(modules = it.modules +
            (ModuleId.TRACKERS to ModuleConfig(notifyRoutine = true))) }
        assertTrue(EventNotificationPolicy.shouldNotify(event(ModuleId.TRACKERS, Severity.INFO), config))
        assertFalse(EventNotificationPolicy.shouldNotify(event(ModuleId.STATIONARY, Severity.LOW), config))
        val disabled = config.copy(modules = config.modules +
            (ModuleId.TRACKERS to ModuleConfig(enabled = false, notifyRoutine = true)))
        assertFalse(EventNotificationPolicy.shouldNotify(event(ModuleId.TRACKERS, Severity.HIGH), disabled))
    }

    @Test fun missingModuleEntryUsesItsDefaultAndKeepsRoutineNotificationsOff() {
        val config = GuardianConfig(modules = emptyMap())
        assertTrue(EventNotificationPolicy.shouldNotify(event(ModuleId.FOLLOWING), config))
        assertFalse(EventNotificationPolicy.shouldNotify(event(ModuleId.TRACKERS, Severity.INFO), config))
        assertFalse(EventNotificationPolicy.shouldNotify(event(ModuleId.WIFI_FOLLOWING), config))
    }

    @Test fun unsupportedModulesCannotNotifyEvenWithAnOptIn() {
        val config = GuardianConfig(modules = mapOf(ModuleId.HOTSPOT to ModuleConfig(enabled = true, notifyRoutine = true)))
        assertFalse(EventNotificationPolicy.shouldNotify(event(ModuleId.HOTSPOT, Severity.HIGH), config))
    }

    @Test fun repeatedFindingUpdatesOneStableCardAcrossEventIdsAndSeverityChanges() {
        val first = event()
        val repeat = first.copy(id = "another-uuid", timestamp = first.timestamp + 60_000L, severity = Severity.HIGH)
        assertEquals(EventNotificationPolicy.tag(first), EventNotificationPolicy.tag(repeat))
        assertNotEquals(EventNotificationPolicy.tag(first), EventNotificationPolicy.tag(event(key = "another-device")))
        assertNotEquals(EventNotificationPolicy.tag(first), EventNotificationPolicy.tag(event(module = ModuleId.TRACKERS)))
        assertNotEquals(1, EventNotificationPolicy.NOTIFICATION_ID)
    }

    @Test fun explicitScopeTakesPrecedenceAndFallbackNeverExposesIdentifiers() {
        val scoped = event(scope = "private-network", key = "private-device")
        assertEquals(EventNotificationPolicy.tag(scoped), EventNotificationPolicy.tag(scoped.copy(deviceKey = "different-device")))
        assertNotEquals(EventNotificationPolicy.tag(scoped), EventNotificationPolicy.tag(scoped.copy(scopeKey = "another-network")))
        assertEquals(EventNotificationPolicy.tag(event(key = null)), EventNotificationPolicy.tag(event(key = null).copy(id = "different")))
        assertTrue(EventNotificationPolicy.tag(scoped).matches(Regex("finding:[0-9a-f]{64}")))
        assertFalse(EventNotificationPolicy.tag(scoped).contains("private"))
    }

    @Test fun existingCardStaysQuietUnlessSeverityEscalates() {
        assertTrue(EventNotificationPolicy.shouldAlertAgain(null, Severity.MEDIUM))
        assertFalse(EventNotificationPolicy.shouldAlertAgain(Severity.MEDIUM, Severity.MEDIUM))
        assertFalse(EventNotificationPolicy.shouldAlertAgain(Severity.HIGH, Severity.MEDIUM))
        assertTrue(EventNotificationPolicy.shouldAlertAgain(Severity.MEDIUM, Severity.HIGH))
    }
}
