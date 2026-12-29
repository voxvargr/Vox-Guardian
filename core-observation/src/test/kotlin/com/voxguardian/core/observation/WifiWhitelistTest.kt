package com.voxguardian.core.observation

import com.voxguardian.core.model.*
import org.junit.Assert.*
import org.junit.Test

/** Synthetic shared-pipeline observations exercise trust matching, not Wi-Fi authentication or RF coverage. */
class WifiWhitelistTest {
    private val security = "[WPA2-PSK-CCMP][ESS]"
    private fun wifi(time: Long = 1_000L, key: String = "local-ap", ssid: String? = "My hotspot",
                     capabilities: String? = security, frequency: String = "2412", rssi: Int = -60,
                     latitude: Double = 40.0) = GuardianObservation(
        source = ObservationSource.WIFI, timestamp = time, address = key, name = ssid, rssi = rssi,
        location = LocationFix(latitude, -90.0, 10f, time),
        attributes = mapOf("frequency" to frequency) + (capabilities?.let { mapOf("capabilities" to it) } ?: emptyMap()))

    private fun config(trust: TrustEntry? = null): GuardianConfig = GuardianConfig().let {
        it.copy(modules = it.modules + (ModuleId.WIFI_FOLLOWING to ModuleConfig(enabled = true)), whitelist = listOfNotNull(trust))
    }

    @Test fun actualScanFieldsCreateCompositeAndExplicitTrustSuppressesFollowing() {
        val engine = GuardianEngine()
        val first = engine.consume(wifi()).device!!
        assertEquals("wifi:local-ap", first.key)
        assertTrue(first.fingerprint.isNotBlank())
        val trusted = config(TrustEntry(first.key, first.fingerprint, "My hotspot"))
        listOf(601_000L, 1_201_000L, 1_801_000L).forEachIndexed { index, time ->
            val result = engine.consume(wifi(time, latitude = 40.01 + index * .01), trusted)
            assertTrue(result.device!!.trusted)
            assertTrue(result.events.none { it.module == ModuleId.WIFI_FOLLOWING })
        }

        val untrustedEngine = GuardianEngine()
        val last = listOf(1_000L, 601_000L, 1_201_000L, 1_801_000L).mapIndexed { index, time ->
            untrustedEngine.consume(wifi(time, latitude = 40.0 + index * .01), config())
        }.last()
        assertEquals(Severity.MEDIUM, last.events.single { it.module == ModuleId.WIFI_FOLLOWING }.severity)
    }

    @Test fun changedSsidSecurityOrCapabilitiesRefreshesProfileAndCannotUseOldTrust() {
        val variants = listOf(
            wifi(10_000L, ssid = "Another hotspot"),
            wifi(10_000L, ssid = "MY HOTSPOT"),
            wifi(10_000L, capabilities = "[WPA3-SAE-CCMP][ESS]"),
            wifi(10_000L, capabilities = "$security[WPS]"))
        variants.forEach { changed ->
            val engine = GuardianEngine()
            val original = engine.consume(wifi()).device!!
            val trusted = config(TrustEntry(original.key, original.fingerprint, "Mine"))
            val current = engine.consume(changed, trusted).device!!
            assertNotEquals(original.fingerprint, current.fingerprint)
            assertFalse(current.trusted)
        }
    }

    @Test fun sameCompositeUnderAnotherAddressDoesNotInheritTrustOrMergeIdentities() {
        val engine = GuardianEngine()
        val original = engine.consume(wifi()).device!!
        val trusted = config(TrustEntry(original.key, original.fingerprint, "Mine"))
        val another = engine.consume(wifi(10_000L, key = "another-ap"), trusted).device!!
        assertEquals(original.fingerprint, another.fingerprint)
        assertNotEquals(original.key, another.key)
        assertFalse(another.trusted)
        assertEquals(2, engine.devices().size)
    }

    @Test fun missingSsidOrCapabilitiesCannotCreateOrRetainWhitelistEvidence() {
        val incomplete = listOf(
            wifi(10_000L, ssid = null), wifi(10_000L, ssid = ""), wifi(10_000L, ssid = "  "),
            wifi(10_000L, capabilities = null), wifi(10_000L, capabilities = ""), wifi(10_000L, capabilities = "  "))
        incomplete.forEach { observation ->
            assertTrue(GuardianEngine().consume(observation).device!!.fingerprint.isBlank())
            val engine = GuardianEngine()
            val original = engine.consume(wifi()).device!!
            val trusted = config(TrustEntry(original.key, original.fingerprint, "Mine"))
            val current = engine.consume(observation, trusted).device!!
            assertTrue(current.fingerprint.isBlank())
            assertFalse(current.trusted)
        }
    }

    @Test fun capabilityCaseAndPaddingAreCanonicalWhileChannelAndSignalChangesKeepTrust() {
        val engine = GuardianEngine()
        val original = engine.consume(wifi()).device!!
        val trusted = config(TrustEntry(original.key, original.fingerprint, "Mine"))
        val moved = engine.consume(wifi(10_000L, capabilities = "  [wpa2-psk-ccmp][ess]  ",
            frequency = "5180", rssi = -90), trusted).device!!
        assertEquals(original.fingerprint, moved.fingerprint)
        assertTrue(moved.trusted)
    }

    @Test fun addressAndSsidWithoutAConfirmedCompositeCannotGrantTrust() {
        val observation = wifi(capabilities = null)
        val device = GuardianEngine().consume(observation).device!!
        val trust = TrustEntry(device.key, device.fingerprint, "SSID-only approval")
        val result = GuardianEngine().consume(observation, config(trust)).device!!
        assertTrue(result.fingerprint.isBlank())
        assertFalse(result.trusted)
    }
}
