package com.voxguardian.core.observation

import com.voxguardian.core.model.*
import org.junit.Assert.*
import org.junit.Test

class GuardianEngineTest {
    private fun ble(time: Long = 1_000L, key: String = "local-a", location: LocationFix? = null, event: String? = null,
                    bonded: Boolean = false, connected: Boolean = false, services: Set<String> = emptySet()) =
        GuardianObservation(ObservationSource.BLE, timestamp = time, address = key, identityKey = key, name = "Example", rssi = -60,
            location = location, event = event, bonded = bonded, connected = connected, serviceUuids = services)
    private fun fix(time: Long, latitude: Double) = LocationFix(latitude, -90.0, 10f, time)
    private fun network(time: Long, n: NetworkSnapshot) = GuardianObservation(ObservationSource.NETWORK, timestamp = time, network = n)
    private val profile = TrustedNetwork("home", "Home", setOf("local-ap-a", "local-ap-b"), setOf(NetworkSecurity.WPA3))
    private fun wifi(bssid: String = "local-ap-a", security: NetworkSecurity = NetworkSecurity.WPA3) =
        NetworkSnapshot("Home", bssid, security, dns = setOf("192.168.1.1"), vpnActive = true)

    @Test fun followingNeedsIndependentSightingsAndSeparatedAccurateLocations() {
        val engine = GuardianEngine()
        val times = listOf(1_000L, 601_000L, 1_201_000L, 1_801_000L)
        val results = times.mapIndexed { index, time -> engine.consume(ble(time, location = fix(time, 40.0 + index * .01))) }
        assertTrue(results.take(3).all { r -> r.events.none { it.module == ModuleId.FOLLOWING } })
        val event = results.last().events.single { it.module == ModuleId.FOLLOWING }
        assertEquals(EvidenceClass.POSSIBLE, event.confidence.behavior)
        assertEquals(Severity.MEDIUM, event.severity)
    }

    @Test fun advertisementBurstCannotBecomeFollowing() {
        val engine = GuardianEngine()
        repeat(100) { i -> engine.consume(ble(i * 10L, location = fix(i * 10L, 40.0 + i * .01))) }
        assertTrue(engine.consume(ble(2_000L, location = fix(2_000, 41.0))).events.none { it.module == ModuleId.FOLLOWING })
    }
    @Test fun whitelistSuppressesFollowingButKeepsAuthenticationWarnings() {
        val engine = GuardianEngine()
        val services = setOf(SignatureDatabase.uuid("fe33"))
        val first = ble(1_000L, location = fix(1_000L, 40.0), services = services)
        val device = engine.consume(first).device!!
        val config = GuardianConfig(whitelist = listOf(TrustEntry(device.key, device.fingerprint, "Mine")))
        listOf(601_000L, 1_201_000L, 1_801_000L).forEachIndexed { i, time ->
            val result = engine.consume(ble(time, location = fix(time, 40.01 + i * .01), services = services), config)
            assertTrue(result.events.none { it.module == ModuleId.FOLLOWING })
        }
        val warning = engine.consume(ble(1_805_000L, event = "key_missing", connected = true, services = services), config)
            .events.single { it.module == ModuleId.BLUETOOTH_IDENTITY }
        assertEquals(Severity.HIGH, warning.severity)
    }

    @Test fun crowdedStationaryLocationDoesNotProveFollowing() {
        val engine = GuardianEngine()
        repeat(5) { i ->
            val time = 1_000 + i * 600_000L
            assertTrue(engine.consume(ble(time, location = fix(time, 40.0))).events.none { it.module == ModuleId.FOLLOWING })
        }
    }

    @Test fun noLocationCannotBecomeGeographicFollowing() {
        val engine = GuardianEngine()
        repeat(5) { i -> assertTrue(engine.consume(ble(i * 600_000L)).events.none { it.module == ModuleId.FOLLOWING }) }
    }

    @Test fun staleAndApproximateLocationAreNotFollowingEvidence() {
        val engine = GuardianEngine()
        repeat(5) { i ->
            val time = 600_000L + i * 600_000L
            val obs = ble(time, location = LocationFix(40.0 + i * .01, -90.0, 10f, time - 600_000, true))
            assertTrue(engine.consume(obs).events.none { it.module == ModuleId.FOLLOWING })
        }
    }

    @Test fun commonServiceFingerprintsDoNotMergeRotatedAddresses() {
        val engine = GuardianEngine()
        repeat(4) { i -> engine.consume(ble(i * 600_000L, key = "rotation-$i", location = fix(i * 600_000L, 40.0 + i * .01), services = setOf(SignatureDatabase.uuid("fe33")))) }
        assertEquals(4, engine.devices().size)
        assertTrue(engine.devices().all { it.sightings == 1 })
    }

    @Test fun sameSsidNewBssidRaisesIdentityAnomaly() {
        val events = GuardianEngine().consume(network(1_000, wifi("evil-candidate")), GuardianConfig(networks = listOf(profile))).events
        assertTrue(events.any { it.module == ModuleId.WIFI_IDENTITY })
        assertEquals(EvidenceClass.POSSIBLE, events.first { it.module == ModuleId.WIFI_IDENTITY }.confidence.authenticity)
    }

    @Test fun explicitlyApprovedMeshBssidsDoNotAlert() {
        val engine = GuardianEngine()
        val config = GuardianConfig(networks = listOf(profile))
        assertTrue(engine.consume(network(1_000, wifi("local-ap-a")), config).events.none { it.module == ModuleId.WIFI_IDENTITY })
        assertTrue(engine.consume(network(10_000, wifi("local-ap-b")), config).events.none { it.module == ModuleId.WIFI_IDENTITY })
    }

    @Test fun downgradeRaisesHighSeverityOnlyWithActualSecurityEvidence() {
        val config = GuardianConfig(networks = listOf(profile))
        val event = GuardianEngine().consume(network(1_000, wifi(security = NetworkSecurity.WPA2)), config).events.single { it.module == ModuleId.WIFI_DOWNGRADE }
        assertEquals(Severity.HIGH, event.severity)
        assertTrue(GuardianEngine().consume(network(1_000, wifi(security = NetworkSecurity.UNKNOWN)), config).events.none { it.module == ModuleId.WIFI_DOWNGRADE })
    }

    @Test fun legitimateTransitionModeAllowsWpa2AndWpa3() {
        val config = GuardianConfig(networks = listOf(profile.copy(allowedSecurity = setOf(NetworkSecurity.WPA2, NetworkSecurity.WPA3))))
        assertTrue(GuardianEngine().consume(network(1_000, wifi(security = NetworkSecurity.WPA2)), config).events.none { it.module == ModuleId.WIFI_DOWNGRADE })
    }

    @Test fun nearbyWifiScansDoNotTriggerConnectedNetworkAuthenticityChecks() {
        val obs = GuardianObservation(ObservationSource.WIFI, timestamp = 1_000, address = "nearby", network = wifi("evil-candidate"))
        assertTrue(GuardianEngine().consume(obs, GuardianConfig(networks = listOf(profile))).events.none { it.module == ModuleId.WIFI_IDENTITY })
    }

    @Test fun initialVpnSnapshotIsBaselineThenLossAlerts() {
        val engine = GuardianEngine()
        assertTrue(engine.consume(network(1_000, wifi())).events.none { it.module == ModuleId.VPN })
        assertTrue(engine.consume(network(10_000, wifi().copy(vpnActive = false))).events.any { it.module == ModuleId.VPN })
    }

    @Test fun unavailableVpnDoesNotMeanDisconnected() {
        val engine = GuardianEngine()
        engine.consume(network(1_000, wifi()))
        assertTrue(engine.consume(network(10_000, wifi().copy(vpnActive = null))).events.none { it.module == ModuleId.VPN })
    }

    @Test fun dnsProxyChangesAreAnomaliesNotHijackProof() {
        val engine = GuardianEngine()
        engine.consume(network(1_000, wifi()))
        val event = engine.consume(network(10_000, wifi().copy(dns = setOf("192.168.1.2"), proxy = "192.168.1.3:8080"))).events.single { it.module == ModuleId.DNS_PROXY }
        assertEquals(Severity.LOW, event.severity)
        assertTrue(event.explanation.contains("no DNS hijacking is proven"))
    }

    @Test fun trustSuppressesOrdinaryPresenceButNotAuthenticationEvidence() {
        val engine = GuardianEngine()
        val observation = ble(1_000, bonded = true, services = setOf(SignatureDatabase.uuid("fe33")))
        val record = engine.consume(observation).device!!
        val config = GuardianConfig(whitelist = listOf(TrustEntry(record.key, record.fingerprint, "Mine", bonded = true)))
        assertTrue(engine.consume(observation.copy(timestamp = 4_000), config).events.none { it.module == ModuleId.TRACKERS })
        assertTrue(engine.consume(observation.copy(timestamp = 8_000, event = "key_missing", connected = true), config).events.any { it.module == ModuleId.BLUETOOTH_IDENTITY })
    }

    @Test fun nameOrAddressAloneCannotGrantTrust() {
        val engine = GuardianEngine()
        val config = GuardianConfig(whitelist = listOf(TrustEntry("local-a", "", "Example")))
        assertFalse(engine.consume(ble(), config).device!!.trusted)
    }

    @Test fun expiredAndWrongLocationTrustDoNotSuppressPresence() {
        val observation = ble(1_000, services = setOf(SignatureDatabase.uuid("fe33")))
        val record = GuardianEngine().consume(observation).device!!
        for (entry in listOf(TrustEntry(record.key, record.fingerprint, "Expired", expiresAt = 999), TrustEntry(record.key, record.fingerprint, "Home only", locationId = "home"))) {
            assertTrue(GuardianEngine().consume(observation, GuardianConfig(whitelist = listOf(entry))).events.any { it.module == ModuleId.TRACKERS })
        }
    }

    @Test fun moduleDisableAndCooldownAreIndependent() {
        val engine = GuardianEngine()
        val observation = ble(1_000, services = setOf(SignatureDatabase.uuid("fe33")))
        val config = GuardianConfig(modules = mapOf(ModuleId.TRACKERS to ModuleConfig(false)))
        assertTrue(engine.consume(observation, config).events.none { it.module == ModuleId.TRACKERS })
        assertTrue(engine.consume(observation.copy(timestamp = 4_000)).events.any { it.module == ModuleId.TRACKERS })
        assertTrue(engine.consume(observation.copy(timestamp = 8_000)).events.none { it.module == ModuleId.TRACKERS })
    }

    @Test fun automaticDisconnectWithoutValidatedProviderFallsBackToAsk() {
        val config = GuardianConfig(modules = mapOf(ModuleId.PAIRING to ModuleConfig(true, ResponseAction.DISCONNECT)))
        val event = GuardianEngine().consume(ble(event = "pairing_request", connected = true), config).events.single { it.module == ModuleId.PAIRING }
        assertEquals(ResponseAction.ASK, event.action)
        assertTrue(event.explanation.contains("Automatic disconnect is unavailable"))
    }

    @Test fun identifiersAndSignalHistoryAreBounded() {
        val engine = GuardianEngine()
        repeat(80) { engine.consume(ble(it * 3_000L).copy(rssi = -60 - it % 10)) }
        assertEquals(60, engine.devices().single().signals.size)
        assertNotNull(engine.devices().single().smoothedRssi)
        assertNull(GuardianEngine().consume(ble().copy(rssi = 200)).device!!.rssi)
    }

    @Test fun attackerSsidAloneDoesNotGrantTrustedLocationContext() {
        val place = TrustedLocation("home", "Home", networkSsids = setOf("Home"))
        val config = GuardianConfig(networks = listOf(profile), locations = listOf(place))
        val engine = GuardianEngine()
        engine.consume(network(1_000, wifi("unapproved")), config)
        assertNull(engine.consume(ble(10_000), config).device!!.locationId)
    }

    @Test fun trustedNetworkEvidenceCanSupplyLocationContextWithoutGps() {
        val place = TrustedLocation("home", "Home", networkSsids = setOf("Home"))
        val config = GuardianConfig(networks = listOf(profile), locations = listOf(place))
        val engine = GuardianEngine()
        engine.consume(network(1_000, wifi()), config)
        assertEquals("home", engine.consume(ble(10_000), config).device!!.locationId)
    }

    @Test fun unavailableModulesCannotBeEnabledByConfig() {
        assertFalse(GuardianConfig(modules = mapOf(ModuleId.NFC to ModuleConfig(true))).enabled(ModuleId.NFC))
    }

    @Test fun clearErasesInventoryAndNetworkBaselines() {
        val engine = GuardianEngine()
        engine.consume(ble()); engine.consume(network(1_000, wifi())); engine.clear()
        assertTrue(engine.devices().isEmpty())
        assertTrue(engine.consume(network(10_000, wifi().copy(vpnActive = false))).events.none { it.module == ModuleId.VPN })
    }
    @Test fun engineDoesNotCreateMacOnlyTrustEvidence() {
        val record = GuardianEngine().consume(ble()).device!!
        assertEquals("", record.fingerprint)
        val config = GuardianConfig(whitelist = listOf(TrustEntry(record.key, record.fingerprint, "Only a name and address")))
        assertFalse(GuardianEngine().consume(ble(), config).device!!.trusted)
        assertTrue(GuardianEngine().consume(ble(bonded = true)).device!!.fingerprint.isNotEmpty())
    }

    @Test fun snapshotRestorePreservesClassificationWithoutClaimingLiveConnection() {
        val record = GuardianEngine().consume(ble(services = setOf(SignatureDatabase.uuid("fe33")), connected = true)).device!!
        val restored = GuardianEngine()
        restored.restoreDevices(listOf(record))
        assertFalse(restored.devices().single().connected)
        assertEquals(record.identification!!.ruleId, restored.devices().single().identification!!.ruleId)
        assertEquals(record.identification!!.confidence, restored.devices().single().identification!!.confidence)
        assertEquals(record.fingerprint, restored.devices().single().fingerprint)
    }

    @Test fun restoreRemovesDisabledClassificationsAndExpiredInventory() {
        val record = GuardianEngine().consume(ble(services = setOf(SignatureDatabase.uuid("fe33")))) .device!!
        val restored = GuardianEngine()
        restored.restoreDevices(listOf(record), GuardianConfig(disabledRuleIds = setOf("chipolo")))
        assertNull(restored.devices().single().identification)
        restored.expireBefore(2_000)
        assertTrue(restored.devices().isEmpty())
    }

    @Test fun restoredSightingHistoryUsesOriginalFixTimesWithoutReplayingDetections() {
        val observations = listOf(1_000L, 601_000L, 1_201_000L).mapIndexed { index, time -> ble(time, location = fix(time, 40.0 + index * .01)) }
        val engine = GuardianEngine()
        engine.restoreHistory(observations)
        assertTrue(engine.devices().isEmpty())
        assertTrue(engine.consume(ble(1_801_000L, location = fix(1_801_000L, 40.03))).events.any { it.module == ModuleId.FOLLOWING })
    }

    @Test fun restoredEventCooldownPreventsDuplicatePresenceNotification() {
        val observation = ble(1_000L, services = setOf(SignatureDatabase.uuid("fe33")))
        val previous = GuardianEngine().consume(observation).events
        val restored = GuardianEngine()
        restored.restoreEventHistory(previous)
        assertTrue(restored.consume(observation.copy(timestamp = 4_000L)).events.none { it.module == ModuleId.TRACKERS })
    }
    @Test fun trackerOnlyWhitelistCannotSuppressHidConnectionChecks() {
        val services = setOf(SignatureDatabase.uuid("1812"), SignatureDatabase.uuid("fe33"))
        val observation = ble(1_000L, services = services)
        val record = GuardianEngine().consume(observation).device!!
        val config = GuardianConfig(whitelist = listOf(TrustEntry(record.key, record.fingerprint, "Tracker-only exception", modules = setOf(ModuleId.TRACKERS))))
        val events = GuardianEngine().consume(observation.copy(connected = true, event = "connected"), config).events
        assertTrue(events.none { it.module == ModuleId.TRACKERS })
        assertTrue(events.any { it.module == ModuleId.HID })
    }

    @Test fun disablingRuleClearsPreviouslyClassifiedLiveDevice() {
        val engine = GuardianEngine()
        val observation = ble(1_000L, services = setOf(SignatureDatabase.uuid("fe33")))
        assertNotNull(engine.consume(observation).device!!.identification)
        val result = engine.consume(observation.copy(timestamp = 4_000L), GuardianConfig(disabledRuleIds = setOf("chipolo")))
        assertNull(result.device!!.identification)
        assertTrue(result.events.none { it.module == ModuleId.TRACKERS })
    }

    @Test fun unrelatedAccessPointsHaveIndependentIdentityCooldowns() {
        val config = GuardianConfig(networks = listOf(profile))
        val engine = GuardianEngine()
        assertTrue(engine.consume(network(1_000L, wifi("unapproved-a")), config).events.any { it.module == ModuleId.WIFI_IDENTITY })
        assertTrue(engine.consume(network(10_000L, wifi("unapproved-b")), config).events.any { it.module == ModuleId.WIFI_IDENTITY })
    }

    @Test fun severityEscalationBypassesLowerSeverityCooldown() {
        val config = GuardianConfig(networks = listOf(profile))
        val engine = GuardianEngine()
        val first = engine.consume(network(1_000L, wifi(security = NetworkSecurity.ENTERPRISE)), config).events.single { it.module == ModuleId.WIFI_DOWNGRADE }
        assertEquals(Severity.MEDIUM, first.severity)
        val second = engine.consume(network(10_000L, wifi(security = NetworkSecurity.OPEN)), config).events.single { it.module == ModuleId.WIFI_DOWNGRADE }
        assertEquals(Severity.HIGH, second.severity)
    }
    @Test fun nonConnectionEventsCannotClearEstablishedConnection() {
        val engine = GuardianEngine()
        assertTrue(engine.consume(ble(1_000L, event = "connected", connected = true)).device!!.connected)
        for ((index, event) in listOf("pairing_request", "bond_changed", "key_missing", "bonded_known").withIndex()) {
            assertTrue(engine.consume(ble(4_000L + index * 3_000L, event = event)).device!!.connected)
        }
        assertFalse(engine.consume(ble(20_000L, event = "disconnected")).device!!.connected)
    }

    @Test fun restoredBackupClaimsCannotExceedCurrentRuleValidationPolicy() {
        val record = GuardianEngine().consume(ble(services = setOf(SignatureDatabase.uuid("fe33")))).device!!
        val forged = record.copy(identification = record.identification!!.copy(confidence = EvidenceClass.VERIFIED, hardwareValidated = true))
        val engine = GuardianEngine()
        engine.restoreDevices(listOf(forged))
        val identity = engine.devices().single().identification!!
        assertEquals(EvidenceClass.POSSIBLE, identity.confidence)
        assertFalse(identity.hardwareValidated)
        assertTrue(identity.evidence.any { it.contains("not retained") })
    }
    @Test fun clonedSsidAndBssidWithDowngradeCannotGrantTrustedPlaceContext() {
        val config = GuardianConfig(networks = listOf(profile), locations = listOf(TrustedLocation("home", "Home", networkSsids = setOf("Home"))))
        val engine = GuardianEngine()
        engine.consume(network(1_000L, wifi(security = NetworkSecurity.OPEN)), config)
        assertNull(engine.consume(ble(10_000L), config).device!!.locationId)
    }

    @Test fun disconnectedOrUnknownSecurityNetworksCannotGrantTrustedPlaceContext() {
        val config = GuardianConfig(networks = listOf(profile), locations = listOf(TrustedLocation("home", "Home", networkSsids = setOf("Home"))))
        for (snapshot in listOf(wifi().copy(connected = false), wifi().copy(security = NetworkSecurity.UNKNOWN), wifi().copy(transport = "Cellular"))) {
            val engine = GuardianEngine()
            engine.consume(network(1_000L, snapshot), config)
            assertNull(engine.consume(ble(10_000L), config).device!!.locationId)
        }
    }

    @Test fun trustedPlaceRequiresConfiguredGatewayEvidenceToMatch() {
        val trusted = profile.copy(gateway = "192.168.1.1", gatewayMac = "gateway-local-id")
        val config = GuardianConfig(networks = listOf(trusted), locations = listOf(TrustedLocation("home", "Home", networkSsids = setOf("Home"))))
        for (snapshot in listOf(wifi(), wifi().copy(gateway = "192.168.1.2", gatewayMac = "gateway-local-id"), wifi().copy(gateway = "192.168.1.1", gatewayMac = "other-gateway"))) {
            val engine = GuardianEngine()
            engine.consume(network(1_000L, snapshot), config)
            assertNull(engine.consume(ble(10_000L), config).device!!.locationId)
        }
        val engine = GuardianEngine()
        engine.consume(network(1_000L, wifi().copy(gateway = "192.168.1.1", gatewayMac = "gateway-local-id")), config)
        assertEquals("home", engine.consume(ble(10_000L), config).device!!.locationId)
    }

    @Test fun explicitlyApprovedTransitionSecurityCanGrantTrustedPlaceContext() {
        val config = GuardianConfig(networks = listOf(profile.copy(allowedSecurity = setOf(NetworkSecurity.WPA2, NetworkSecurity.WPA3))),
            locations = listOf(TrustedLocation("home", "Home", networkSsids = setOf("Home"))))
        val engine = GuardianEngine()
        engine.consume(network(1_000L, wifi(security = NetworkSecurity.WPA2)), config)
        assertEquals("home", engine.consume(ble(10_000L), config).device!!.locationId)
    }
}

