package com.voxguardian.app

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.voxguardian.core.model.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest

/** Explicit upgrade fixture for a dedicated emulator only; normal test runs skip before touching state. */
@RunWith(AndroidJUnit4::class)
class StorageUpgradeFixtureTest {
    @Test fun longRunningSnapshotSurvivesRealPackageUpdate() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val mode = InstrumentationRegistry.getArguments().getString("storageUpgradePhase")
        assumeTrue("Explicit storage upgrade phase required", mode in setOf("seed", "expect_failure", "verify"))
        val context = instrumentation.targetContext
        val repository = context.guardian()
        await { repository.ready }
        val encrypted = File(context.noBackupFilesDir, "guardian.v1.enc")
        val marker = File(context.noBackupFilesDir, "storage-upgrade-fixture.sha256")
        when (mode) {
            "seed" -> {
                assertEquals("Seed the exact saved 0.1.1 baseline APK", 2L,
                    context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode)
                assertNull(repository.state.value.storageError)
                assertFalse(repository.state.value.monitoring)
                repository.close()
                val now = System.currentTimeMillis()
                val golden = repository.vault.pseudonym("upgrade-fixture", "stable-identity")
                val config = GuardianConfig(
                    modules = GuardianConfig().modules +
                        (ModuleId.TRACKERS to ModuleConfig(enabled = false, action = ResponseAction.ASK)) +
                        (ModuleId.FOLLOWING to ModuleConfig(enabled = true, action = ResponseAction.ASK)) +
                        (ModuleId.WIFI_FOLLOWING to ModuleConfig(enabled = true)),
                    whitelist = listOf(TrustEntry("upgrade-device-0", "upgrade-fingerprint-0", "Upgrade trust sentinel")),
                    scan = ScanPolicy(eventCooldownSeconds = 3600, minimumFollowingMinutes = 45))
                val observations = List(5000) { index -> GuardianObservation(ObservationSource.BLE,
                    timestamp = now - 3_600_000L + index * 600L, id = "upgrade-observation-$index",
                    address = "upgrade-device-${index % 800}", name = "Upgrade fixture observation", rssi = -60) }
                val devices = List(800) { index -> DeviceRecord(
                    key = "upgrade-device-$index", address = "upgrade-device-$index", name = "Upgrade fixture device $index",
                    source = ObservationSource.BLE, fingerprint = "upgrade-fingerprint-$index", bonded = false,
                    connected = false, firstSeen = now - 3_600_000L, lastSeen = now, sightings = 60,
                    rssi = -60, smoothedRssi = -60f,
                    signals = List(60) { sample -> SignalSample(now - (60 - sample) * 30_000L, -60) }) }
                val event = ThreatEvent(id = EVENT_ID, timestamp = now, module = ModuleId.BLUETOOTH_IDENTITY,
                    title = "Synthetic upgrade fixture", explanation = "Local emulator fixture only",
                    evidence = listOf(golden), confidence = ConfidenceScores(authenticity = EvidenceClass.PROBABLE),
                    severity = Severity.HIGH, deviceKey = "upgrade-device-0", saved = true)
                val snapshot = StoredState(config = config, observations = observations, events = listOf(event),
                    theme = "Dark", resumeAfterReboot = false, monitoringRequested = false, devices = devices)
                StoredStateValidator.validate(snapshot)
                val json = Gson().toJson(snapshot)
                assertTrue(json.toByteArray(Charsets.UTF_8).size < SecureVault.MAX_BYTES)
                repository.vault.write(json)
                assertEquals("Encryption and decryption work before restart", json, repository.vault.read())
                marker.writeText(hash(encrypted))
                val failure = assertThrows(IllegalArgumentException::class.java) { StoredStateValidator.decode(json) }
                assertTrue(failure.message.orEmpty().contains("complex"))
            }
            "expect_failure" -> {
                assertEquals(2L, context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode)
                assertNotNull("0.1.1 reproduces the generic startup banner after successful encryption", repository.state.value.storageError)
                assertTrue(marker.isFile)
                assertEquals("Failed startup must preserve the original ciphertext", marker.readText(), hash(encrypted))
                assertTrue("The unchanged key still decrypts the complete snapshot", repository.vault.read().orEmpty().contains(EVENT_ID))
            }
            "verify" -> {
                assertTrue("Verification requires the repaired app version", context.packageManager
                    .getPackageInfo(context.packageName, 0).longVersionCode > 2L)
                assertNull("Repaired reader must open the existing encrypted state", repository.state.value.storageError)
                val state = repository.state.value.stored
                assertEquals(5000, state.observations.size)
                assertEquals(800, state.devices.size)
                assertEquals(60, state.devices.single { it.key == "upgrade-device-0" }.signals.size)
                assertEquals("Dark", state.theme)
                assertFalse(state.resumeAfterReboot)
                assertEquals(3600, state.config.scan.eventCooldownSeconds)
                assertEquals(45, state.config.scan.minimumFollowingMinutes)
                assertEquals(ModuleConfig(enabled = false, action = ResponseAction.ASK), state.config.modules[ModuleId.TRACKERS])
                assertEquals(ModuleConfig(enabled = true, action = ResponseAction.ASK), state.config.modules[ModuleId.FOLLOWING])
                assertEquals(ModuleConfig(enabled = true), state.config.modules[ModuleId.WIFI_FOLLOWING])
                assertEquals("Upgrade trust sentinel", state.config.whitelist.single().label)
                val event = state.events.single { it.id == EVENT_ID }
                assertTrue(event.saved)
                assertEquals("Identifier Keystore key is retained across the real package update", event.evidence.single(),
                    repository.vault.pseudonym("upgrade-fixture", "stable-identity"))
                assertTrue("The history Keystore key still decrypts saved data", repository.vault.read().orEmpty().contains(EVENT_ID))
            }
        }
    }

    private fun hash(file: File): String = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        while (!condition() && SystemClock.elapsedRealtime() < deadline) Thread.sleep(25L)
        assertTrue("Timed out loading the explicit upgrade fixture", condition())
    }

    companion object { private const val EVENT_ID = "storage-upgrade-sentinel-event" }
}
