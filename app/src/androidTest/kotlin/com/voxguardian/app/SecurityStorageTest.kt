package com.voxguardian.app

import android.content.Context
import android.content.ContextWrapper
import android.content.ComponentName
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.gson.Gson
import com.voxguardian.core.model.*
import com.voxguardian.core.observation.GuardianEngine
import com.voxguardian.core.observation.SignatureDatabase
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Isolated files and Keystore aliases; no radio scans, personal history or root access. */
@RunWith(AndroidJUnit4::class)
class SecurityStorageTest {
    private lateinit var context: Context
    private lateinit var directory: File
    private lateinit var vault: SecureVault
    private val repositories = mutableListOf<GuardianRepository>()
    private val gson = Gson()

    @Before fun prepare() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val id = UUID.randomUUID().toString()
        directory = File(target.noBackupFilesDir, "security-test-$id").apply { mkdirs() }
        context = object : ContextWrapper(target) { override fun getNoBackupFilesDir(): File = directory }
        vault = SecureVault(context, "voxguardian.test.$id")
    }

    @After fun cleanUp() {
        repositories.forEach { it.close() }
        vault.deleteAll()
        directory.deleteRecursively()
    }

    private fun repository(): GuardianRepository = GuardianRepository(context, vault).also {
        repositories += it
        await { it.ready }
        assertNull(it.state.value.storageError)
    }
    private fun await(condition: () -> Boolean) {
        val deadline = android.os.SystemClock.elapsedRealtime() + 8_000
        while (!condition() && android.os.SystemClock.elapsedRealtime() < deadline) Thread.sleep(25)
        assertTrue("Timed out waiting for bounded local operation", condition())
    }

    @Test fun keystoreHistoryEncryptsAndPseudonymsRemainStable() {
        vault.write("private-location-and-device-history")
        assertEquals("private-location-and-device-history", vault.read())
        val bytes = File(directory, "guardian.v1.enc").readBytes()
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("private-location-and-device-history"))
        assertEquals(vault.pseudonym("bt", "AA:BB:CC"), vault.pseudonym("bt", "aa:bb:cc"))
        assertNotEquals(vault.pseudonym("bt", "AA:BB:CC"), vault.pseudonym("wifi", "AA:BB:CC"))
    }

    @Test fun tamperingFailsClosedAndPreservesCiphertext() {
        vault.write("sensitive")
        val file = File(directory, "guardian.v1.enc")
        val damaged = file.readBytes().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        file.writeBytes(damaged)
        assertThrows(Exception::class.java) { vault.read() }
        assertArrayEquals(damaged, file.readBytes())
    }

    @Test fun startupSeparatesDecryptedValidationFailureFromAuthenticationFailureAndPreservesData() {
        val invalid = "{\"theme\":null}"
        vault.write(invalid)
        val file = File(directory, "guardian.v1.enc")
        val original = file.readBytes()
        val invalidRepo = GuardianRepository(context, vault).also { repositories += it }
        await { invalidRepo.ready }
        assertEquals("VALIDATE", invalidRepo.state.value.storageFailureStage)
        assertEquals("STATE_INVALID", invalidRepo.state.value.storageFailureCode)
        assertArrayEquals(original, file.readBytes())
        assertEquals(invalid, vault.read())
        invalidRepo.close()

        vault.write(gson.toJson(StoredState()))
        val damaged = file.readBytes().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        file.writeBytes(damaged)
        val unauthenticatedRepo = GuardianRepository(context, vault).also { repositories += it }
        await { unauthenticatedRepo.ready }
        assertEquals("READ", unauthenticatedRepo.state.value.storageFailureStage)
        assertEquals("AUTHENTICATION_FAILED", unauthenticatedRepo.state.value.storageFailureCode)
        unauthenticatedRepo.observe(GuardianObservation(ObservationSource.BLE, address = "must-not-replace-history"))
        assertArrayEquals(damaged, file.readBytes())
        assertTrue(unauthenticatedRepo.state.value.stored.observations.isEmpty())
    }

    @Test fun interruptedAtomicWriteRecoversBackupInsteadOfDefaulting() {
        vault.write("surviving-history")
        val file = File(directory, "guardian.v1.enc")
        assertTrue(file.renameTo(File(directory, "guardian.v1.enc.bak")))
        assertEquals("surviving-history", vault.read())
    }

    @Test fun backupsRejectWrongPasswordsTamperingAndMalformedState() {
        val passphrase = "a long test passphrase".toCharArray()
        val backup = SecureVault.encryptBackup("test-backup", passphrase)
        assertEquals("test-backup", SecureVault.decryptBackup(backup, passphrase))
        assertThrows(Exception::class.java) { SecureVault.decryptBackup(backup, "another long password".toCharArray()) }
        val damaged = backup.clone().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertThrows(Exception::class.java) { SecureVault.decryptBackup(damaged, passphrase) }
        val repo = repository()
        repo.edit { it.copy(theme = "Dark") }
        val malformed = SecureVault.encryptBackup("{\"config\":null}", passphrase)
        assertThrows(Exception::class.java) { repo.restore(malformed, passphrase) }
        assertEquals("Dark", repo.state.value.stored.theme)
    }

    @Test fun continuousObservationsCannotStarvePersistence() {
        val repo = repository()
        repeat(18) { index ->
            repo.observe(GuardianObservation(ObservationSource.BLE, address = "synthetic-$index"))
            Thread.sleep(100)
        }
        // The input stream was never quiet for one second.
        assertNotNull(vault.read())
        assertTrue(StoredStateValidator.decode(vault.read()!!).observations.isNotEmpty())
    }

    @Test fun minimizedSnapshotPreservesClassificationWithoutReplayingAlerts() {
        val repo = repository()
        repo.observe(GuardianObservation(ObservationSource.BLE, address = "synthetic-tile",
            serviceData = mapOf(SignatureDatabase.uuid("feed") to byteArrayOf(2, 0))))
        assertEquals("tile", repo.state.value.devices.single().identification?.ruleId)
        await { vault.read() != null }
        val events = repo.state.value.stored.events.map { it.id }
        repo.close()
        val restored = repository()
        assertEquals("tile", restored.state.value.devices.single().identification?.ruleId)
        assertFalse(restored.state.value.devices.single().connected)
        assertEquals(events, restored.state.value.stored.events.map { it.id })
        assertTrue(restored.state.value.stored.observations.single().serviceData.isEmpty())
    }

    @Test fun retentionPurgesDiskAndInventoryButKeepsSavedEvidence() {
        val old = System.currentTimeMillis() - 8 * 86_400_000L
        val obs = GuardianObservation(ObservationSource.BLE, timestamp = old, address = "expired-device")
        val engine = GuardianEngine()
        engine.consume(obs)
        val evidence = ThreatEvent(timestamp = old, module = ModuleId.FOLLOWING, title = "Saved evidence", explanation = "Synthetic retention fixture",
            evidence = emptyList(), confidence = ConfidenceScores(), severity = Severity.INFO, saved = true)
        vault.write(gson.toJson(StoredState(observations = listOf(obs), devices = engine.devices(), events = listOf(evidence))))
        val repo = repository()
        assertTrue(repo.state.value.stored.observations.isEmpty())
        assertTrue(repo.state.value.devices.isEmpty())
        assertEquals(evidence.id, repo.state.value.stored.events.single().id)
        assertTrue(StoredStateValidator.decode(vault.read()!!).observations.isEmpty())
    }

    @Test fun signatureImportClearsOldMatchesAndRollbackRestoresRules() {
        val repo = repository()
        repo.observe(GuardianObservation(ObservationSource.BLE, address = "synthetic-tile",
            serviceData = mapOf(SignatureDatabase.uuid("feed") to byteArrayOf(2, 0))))
        val replacement = SignatureRule("custom", "Local candidate", "hardware", "local fixture", "MIT", namePrefix = "Example",
            hardwareValidated = true, confidence = EvidenceClass.VERIFIED)
        repo.importSignatures(SignatureEnvelope.encode(listOf(replacement)))
        assertNull(repo.state.value.devices.single().identification)
        assertFalse(repo.signatureRules().single().hardwareValidated)
        assertEquals(EvidenceClass.POSSIBLE, repo.signatureRules().single().confidence)
        repo.rollbackSignatures()
        assertTrue(repo.signatureRules().any { it.id == "tile" })
        assertNull(repo.state.value.devices.single().identification)
    }

    @Test fun sensitiveEntrypointsRejectUntrustedApplications() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = target.packageManager
        assertFalse(manager.getServiceInfo(ComponentName(target, MonitoringService::class.java), 0).exported)
        assertFalse(manager.getReceiverInfo(ComponentName(target, EventActionReceiver::class.java), 0).exported)
        val tile = manager.getServiceInfo(ComponentName(target, GuardianTile::class.java), 0)
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", tile.permission)
        val provider = manager.resolveContentProvider(target.packageName + ".shizuku", 0)!!
        assertEquals("android.permission.INTERACT_ACROSS_USERS_FULL", provider.readPermission)
    }
}
