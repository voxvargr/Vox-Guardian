package com.voxguardian.app

import com.google.gson.Gson
import com.voxguardian.core.model.*
import org.junit.Assert.*
import org.junit.Test

/** Accumulated local history must remain readable within the writer's documented limits. */
class StoredStateCapacityTest {
    @Test fun realisticRetainedHistoryRoundTripsWithoutLosingTrustOrEvidence() {
        val now = System.currentTimeMillis() - 1_000L
        val devices = List(800) { index ->
            DeviceRecord(
                key = "bt:capacity-device-$index", address = "capacity-device-$index",
                name = "Observed fixture $index", source = ObservationSource.BLE,
                fingerprint = "capacity-profile-$index", bonded = false, connected = false,
                firstSeen = now - 6 * 86_400_000L, lastSeen = now, sightings = 60,
                rssi = -55, smoothedRssi = -55f,
                signals = List(60) { sample -> SignalSample(now - (59 - sample) * 60_000L, -55) }
            )
        }
        val observations = List(5_000) { index ->
            GuardianObservation(
                source = ObservationSource.BLE, timestamp = now - (4_999 - index) * 1_000L,
                id = "capacity-observation-$index", address = "capacity-device-${index % devices.size}",
                name = "Observed fixture ${index % devices.size}", rssi = -55,
                serviceUuids = setOf("0000180d-0000-1000-8000-00805f9b34fb")
            )
        }
        val events = List(105) { index ->
            ThreatEvent(
                id = "capacity-event-$index", timestamp = now - (104 - index) * 60_000L,
                module = ModuleId.TRACKERS, title = "Synthetic retained observation",
                explanation = "Nearby presence does not establish malicious activity.",
                evidence = listOf("Synthetic capacity fixture", "No hardware validation claim"),
                confidence = ConfidenceScores(), severity = Severity.INFO,
                deviceKey = devices[index % devices.size].key, saved = index == 0
            )
        }
        val state = StoredState(
            config = GuardianConfig(whitelist = listOf(TrustEntry(devices.first().key,
                devices.first().fingerprint, "Explicit fixture trust"))),
            observations = observations, devices = devices, events = events
        )
        StoredStateValidator.validate(state)
        val json = Gson().toJson(state)
        assertTrue("Fixture must fit the encrypted writer's byte limit", json.toByteArray(Charsets.UTF_8).size < SecureVault.MAX_BYTES)

        val restored = StoredStateValidator.decode(json)
        assertEquals(json, StoredStateValidator.encode(state))
        assertEquals(state.observations, restored.observations)
        assertEquals(state.devices, restored.devices)
        assertEquals(state.events, restored.events)
        assertEquals(state.config.whitelist, restored.config.whitelist)
    }

    @Test fun writerRejectsStatesThatTheReaderCannotAccept() {
        val invalid = StoredState(config = GuardianConfig(scan = ScanPolicy(minimumFollowingSightings = 0)))
        assertThrows(Exception::class.java) { StoredStateValidator.encode(invalid) }
        // The general model validator does not bound identityKey; the reader's JSON string limit does.
        val oversizedValue = StoredState(observations = listOf(GuardianObservation(ObservationSource.SYSTEM,
            identityKey = "k".repeat(5_001))))
        StoredStateValidator.validate(oversizedValue)
        assertThrows(Exception::class.java) { StoredStateValidator.encode(oversizedValue) }
    }

    @Test fun signaturePreflightAndStateNestingStayStrictlyBounded() {
        val broad = "[" + "0,".repeat(150_000) + "0]"
        assertThrows(JsonComplexityException::class.java) { BoundedJson.parse(broad, 1_000_000) }
        val deep = "{\"observations\":" + "[".repeat(30) + "0" + "]".repeat(30) + "}"
        assertThrows(JsonComplexityException::class.java) { StoredStateValidator.decode(deep) }
    }
}
