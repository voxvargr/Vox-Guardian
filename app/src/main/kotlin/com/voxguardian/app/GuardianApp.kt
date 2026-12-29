package com.voxguardian.app

import android.app.Application
import android.content.Context
import com.google.gson.Gson
import com.voxguardian.core.model.*
import com.voxguardian.core.observation.GuardianEngine
import com.voxguardian.core.observation.SignatureDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class GuardianApp : Application() {
    val repository by lazy { GuardianRepository(this) }
    override fun onCreate() { super.onCreate(); repository; RetentionJob.schedule(this) }
}

data class StoredState(
    val config: GuardianConfig = GuardianConfig(),
    val observations: List<GuardianObservation> = emptyList(),
    val events: List<ThreatEvent> = emptyList(),
    val theme: String = "System",
    val resumeAfterReboot: Boolean = true,
    val monitoringRequested: Boolean = false,
    val locationHistory: Boolean = false,
    val observationRetentionDays: Int = 7,
    val eventRetentionDays: Int = 30,
    val tileAction: String = "Toggle",
    val customSignatures: String = "",
    val previousSignatures: String = "",
    val pinnedSignatureKey: String = "",
    val lastDatabaseSignatureVerified: Boolean = false,
    val devices: List<DeviceRecord> = emptyList(),
    val schema: Int = 1
)

data class Diagnostics(
    val bleResults: Long = 0, val wifiResults: Long = 0, val systemWifiBatches: Long = 0,
    val supplementalScans: Long = 0, val scanMillis: Long = 0, val processingMicros: Long = 0,
    val duplicates: Long = 0, val staleResults: Long = 0, val failures: Long = 0,
    val locationUpdates: Long = 0, val interruptions: Long = 0,
    val startedAt: Long = 0, val lastScan: Long = 0, val nextScan: Long = 0,
    val opportunisticRegistered: Boolean = false, val windowActive: Boolean = false,
    val scheduleReason: String = "Monitoring stopped", val message: String = "No observations yet",
    val batteryStartPercent: Int? = null, val batteryNowPercent: Int? = null
)

data class GuardianState(
    val stored: StoredState = StoredState(), val devices: List<DeviceRecord> = emptyList(),
    val monitoring: Boolean = false, val sweepUntil: Long = 0,
    val diagnostics: Diagnostics = Diagnostics(), val network: NetworkSnapshot? = null,
    val location: LocationFix? = null, val locationLabel: String = "Unfamiliar / unavailable",
    val storageError: String? = null, val statusMessage: String = "Ready",
    val storageFailureStage: String? = null, val storageFailureCode: String? = null,
    val privilegeStatus: String = "Standard Android · privileges not requested"
)

fun Context.guardian() = (applicationContext as GuardianApp).repository

class GuardianRepository(private val context: Context, val vault: SecureVault = SecureVault(context)) {
    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engine = GuardianEngine()
    private val mutable = MutableStateFlow(GuardianState())
    val state: StateFlow<GuardianState> = mutable.asStateFlow()
    private var saveJob: Job? = null
    private val lock = Any()
    private var generation = 0L
    var onEvent: ((ThreatEvent) -> Unit)? = null
    @Volatile var ready = false; private set

    init {
        scope.launch {
            var stage = "READ"
            try {
                val existing = vault.read()
                stage = "VALIDATE"
                val saved = existing?.let(StoredStateValidator::decode) ?: StoredState()
                validate(saved)
                synchronized(lock) {
                    val clean = expire(saved)
                    stage = "RESTORE"
                    val restored = rebuild(clean)
                    if (existing != null) {
                        stage = "WRITE"
                        vault.write(StoredStateValidator.encode(clean))
                    }
                    engine = restored
                    mutable.value = mutable.value.copy(stored = clean, devices = restored.devices())
                }
            } catch (cancelled: CancellationException) { throw cancelled
            } catch (error: Exception) {
                storageFailure(stage, error)
            } finally { ready = true }
        }
    }

    private fun validate(s: StoredState) = StoredStateValidator.validate(s)

    private fun storageFailure(stage: String, error: Exception) {
        val failure = StorageLoadFailure.classify(stage, error)
        update { it.copy(storageError = failure.message, storageFailureStage = failure.stage,
            storageFailureCode = failure.code, statusMessage = "Storage unavailable") }
    }

    private fun expire(s: StoredState): StoredState {
        val now = System.currentTimeMillis()
        val savedEvents = s.events.filter { it.saved }
        val routineEvents = s.events.filter { !it.saved && now - it.timestamp in 0 until s.eventRetentionDays * 86_400_000L }
            .takeLast((2000 - savedEvents.size).coerceAtLeast(0))
        return s.copy(observations = s.observations.filter { now - it.timestamp in 0 until s.observationRetentionDays * 86_400_000L }.takeLast(5000),
            devices = s.devices.filter { now - it.lastSeen in 0 until s.observationRetentionDays * 86_400_000L }.take(2048),
            events = (savedEvents + routineEvents).sortedBy { it.timestamp },
            config = s.config.copy(whitelist = s.config.whitelist.filter { it.expiresAt == null || it.expiresAt!! > now }))
    }

    private fun rebuild(s: StoredState, reclassify: Boolean = false): GuardianEngine {
        val rules = SignatureEnvelope.decodeOrBundled(s.customSignatures)
        val rebuilt = GuardianEngine(SignatureDatabase(rules))
        rebuilt.restoreHistory(s.observations)
        // Replaying payload-minimized observations cannot recover previous identities.
        // Never resurrect a classification from a disabled/replaced rule after an import.
        val activeIds = rules.filter { it.enabled && it.id !in s.config.disabledRuleIds }.map { it.id }.toSet()
        val records = s.devices.map { record -> record.copy(connected = false,
            identification = record.identification?.takeIf { !reclassify && it.ruleId in activeIds }) }
        rebuilt.restoreDevices(records, s.config)
        rebuilt.restoreEventHistory(s.events)
        rebuilt.expireBefore(System.currentTimeMillis() - s.observationRetentionDays * 86_400_000L)
        return rebuilt
    }

    fun update(transform: (GuardianState) -> GuardianState) = synchronized(lock) {
        mutable.value = transform(mutable.value)
    }

    fun edit(transform: (StoredState) -> StoredState) = synchronized(lock) {
        if (!ready || mutable.value.storageError != null) return@synchronized
        val previous = mutable.value.stored
        var saved = expire(transform(previous))
        validate(saved)
        val rebuildRequired = saved.customSignatures != previous.customSignatures || saved.config.disabledRuleIds != previous.config.disabledRuleIds
        if (previous.locationHistory && !saved.locationHistory) saved = saved.copy(observations = saved.observations.map { it.copy(location = null) })
        if (rebuildRequired || previous.observationRetentionDays != saved.observationRetentionDays || previous.locationHistory != saved.locationHistory) engine = rebuild(saved, rebuildRequired)
        engine.expireBefore(System.currentTimeMillis() - saved.observationRetentionDays * 86_400_000L)
        saved = saved.copy(devices = engine.devices())
        mutable.value = mutable.value.copy(stored = saved, devices = saved.devices)
        persist()
    }

    private fun persist() {
        generation++
        // A busy advertisement stream must not postpone every write forever.
        if (saveJob?.isActive == true) return
        saveJob = scope.launch {
            while (isActive) {
                delay(1000)
                try {
                    val written = synchronized(lock) {
                        ensureActive()
                        if (mutable.value.storageError != null) return@launch
                        val clean = expire(mutable.value.stored)
                        vault.write(StoredStateValidator.encode(clean))
                        mutable.value = mutable.value.copy(stored = clean)
                        generation
                    }
                    synchronized(lock) { if (generation == written) { saveJob = null; return@launch } }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { storageFailure("WRITE", error); return@launch }
            }
        }
    }

    fun observe(raw: GuardianObservation) = synchronized(lock) {
        if (!ready || mutable.value.storageError != null) return@synchronized
        val start = System.nanoTime()
        val result = engine.consume(raw, mutable.value.stored.config)
        if (!result.accepted) {
            mutable.value = mutable.value.copy(diagnostics = mutable.value.diagnostics.let { it.copy(duplicates = it.duplicates + 1) })
            return@synchronized
        }
        val storedObs = raw.copy(location = if (mutable.value.stored.locationHistory) raw.location else null,
            manufacturerData = emptyMap(), serviceData = emptyMap())
        engine.expireBefore(System.currentTimeMillis() - mutable.value.stored.observationRetentionDays * 86_400_000L)
        val s = expire(mutable.value.stored.copy(observations = mutable.value.stored.observations + storedObs, devices = engine.devices(),
            events = mutable.value.stored.events + result.events))
        mutable.value = mutable.value.copy(stored = s, devices = engine.devices(),
            network = raw.network?.takeIf { raw.source == ObservationSource.NETWORK || raw.source == ObservationSource.WIFI_EVENT } ?: mutable.value.network,
            diagnostics = mutable.value.diagnostics.let { it.copy(processingMicros = it.processingMicros + (System.nanoTime() - start) / 1000) })
        persist()
        result.events.forEach { onEvent?.invoke(it) }
    }

    fun module(id: ModuleId, enabled: Boolean, action: ResponseAction? = null, notifyRoutine: Boolean? = null) = edit { s ->
        val previous = s.config.modules[id] ?: ModuleConfig(id.defaultEnabled)
        s.copy(config = s.config.copy(modules = s.config.modules + (id to previous.copy(
            enabled = enabled, action = action ?: previous.action, notifyRoutine = notifyRoutine ?: previous.notifyRoutine))))
    }

    fun trust(device: DeviceRecord, minutes: Int? = null, locationId: String? = null, watch: Boolean = false, label: String = device.name ?: device.identification?.label ?: "Trusted device") = edit { s ->
        val entry = TrustEntry(device.key, device.fingerprint, label, device.bonded, locationId,
            minutes?.let { System.currentTimeMillis() + it * 60_000L }, watchlisted = watch)
        s.copy(config = s.config.copy(whitelist = s.config.whitelist.filterNot { it.deviceKey == device.key && it.locationId == locationId } + entry))
    }

    /** Revalidate notification evidence and save the explicit confirmation under one repository lock. */
    internal fun confirmNotificationTrust(eventId: String, deviceKey: String, expectedFingerprint: String): Boolean = synchronized(lock) {
        if (!ready || mutable.value.storageError != null || expectedFingerprint.isBlank()) return@synchronized false
        val current = expire(mutable.value.stored)
        if (current.events.none { it.id == eventId && it.deviceKey == deviceKey }) return@synchronized false
        val device = current.devices.firstOrNull { it.key == deviceKey && it.fingerprint == expectedFingerprint }
            ?: return@synchronized false
        val label = (device.name ?: device.identification?.label)?.takeIf { it.isNotBlank() }?.take(160) ?: "Trusted device"
        val entry = TrustEntry(device.key, device.fingerprint, label, bonded = device.bonded)
        edit { saved -> saved.copy(config = saved.config.copy(whitelist = saved.config.whitelist
            .filterNot { it.deviceKey == device.key && it.locationId == null } + entry)) }
        true
    }

    fun untrust(key: String) = edit { it.copy(config = it.config.copy(whitelist = it.config.whitelist.filterNot { t -> t.deviceKey == key })) }
    fun trustNetwork() {
        val n = state.value.network ?: return
        val ssid = n.ssid ?: return
        val bssid = n.bssid ?: return
        require(n.connected && n.security != NetworkSecurity.UNKNOWN) { "Network connection and security type must be available before approving this access point" }
        edit { s ->
            val old = s.config.networks.firstOrNull { it.ssid == ssid }
            val profile = TrustedNetwork(old?.id ?: UUID.randomUUID().toString(), ssid, (old?.approvedBssids ?: emptySet()) + bssid,
                (old?.allowedSecurity ?: emptySet()) + n.security, n.gateway, n.gatewayMac, n.dns, n.proxy)
            s.copy(config = s.config.copy(networks = s.config.networks.filterNot { it.id == profile.id } + profile))
        }
    }

    fun applyNeighborSnapshot(output: String, expectedNetwork: NetworkSnapshot?) = synchronized(lock) {
        val current = mutable.value.network
        require(expectedNetwork != null && current != null && current.connected && current.transport == "Wi-Fi" &&
            current.ssid == expectedNetwork.ssid && current.bssid == expectedNetwork.bssid && current.gateway == expectedNetwork.gateway) {
            "Network changed or is unavailable; neighbor snapshot was not applied"
        }
        val gateway = current.gateway ?: return@synchronized
        val candidates = NeighborParser.parse(output).filter { it.ip == gateway }
        require(candidates.size <= 1) { "Ambiguous gateway mappings; no identity was inferred" }
        val mapping = candidates.singleOrNull() ?: return@synchronized
        val observed = current.copy(gatewayMac = vault.pseudonym("gateway", mapping.mac))
        observe(GuardianObservation(ObservationSource.NETWORK, network = observed,
            attributes = mapOf("providerEvidence" to "Explicit read-only neighbor snapshot")))
    }

    fun addLocation(location: TrustedLocation) = edit { it.copy(config = it.config.copy(locations = it.config.locations.filterNot { p -> p.id == location.id } + location)) }
    fun deleteLocation(id: String) = edit { it.copy(config = it.config.copy(locations = it.config.locations.filterNot { p -> p.id == id })) }
    fun saveEvent(id: String, saved: Boolean) = edit { it.copy(events = it.events.map { e -> if (e.id == id) e.copy(saved = saved) else e }) }
    fun ignoreEvent(id: String) = edit { it.copy(events = it.events.filterNot { e -> e.id == id }) }

    fun exportEvidence(): String = synchronized(lock) {
        // Pseudonymous device references retained; SSIDs, addresses and precise locations excluded.
        gson.toJson(mapOf("format" to "VoxGuardian evidence v1", "createdAt" to System.currentTimeMillis(),
            "warning" to "Observations are not proof of malicious activity. Hardware detection has not been validated on this installation.",
            "events" to expire(mutable.value.stored).events.map { mapOf("time" to it.timestamp, "module" to it.module.name,
                "title" to it.module.title, "confidence" to it.confidence, "severity" to it.severity,
                "evidenceCount" to it.evidence.size, "deviceReference" to it.deviceKey?.let { k -> vault.pseudonym("export", k) }, "saved" to it.saved) }))
    }

    fun exportDiagnostics(): String = synchronized(lock) {
        val snapshot = mutable.value
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        gson.toJson(mapOf("format" to "VoxGuardian diagnostics v2",
            "appVersion" to info.versionName, "appVersionCode" to info.longVersionCode,
            "diagnostics" to snapshot.diagnostics.copy(message = "Details redacted", scheduleReason = "Context redacted"),
            "androidApi" to android.os.Build.VERSION.SDK_INT,
            "storage" to mapOf("initializationComplete" to ready, "available" to (ready && snapshot.storageError == null),
                "failureStage" to snapshot.storageFailureStage, "failureCode" to snapshot.storageFailureCode),
            "modulesEnabled" to snapshot.stored.config.modules.filterValues { it.enabled }.keys.map { it.name }))
    }
    fun backup(passphrase: CharArray): ByteArray = synchronized(lock) {
        require(ready && mutable.value.storageError == null) { "Encrypted storage is not ready" }
        SecureVault.encryptBackup(StoredStateValidator.encode(expire(mutable.value.stored)), passphrase)
    }
    fun restore(bytes: ByteArray, passphrase: CharArray) {
        val imported = StoredStateValidator.decode(SecureVault.decryptBackup(bytes, passphrase))
        validate(imported)
        synchronized(lock) {
            require(ready && !mutable.value.monitoring) { "Stop monitoring and wait for storage before restoring a backup" }
            val clean = expire(imported.copy(monitoringRequested = false, lastDatabaseSignatureVerified = false))
            val replacement = rebuild(clean)
            saveJob?.cancel(); saveJob = null
            vault.write(StoredStateValidator.encode(clean))
            engine = replacement
            mutable.value = GuardianState(stored = clean, devices = engine.devices(), statusMessage = "Encrypted backup restored")
        }
    }

    fun erase() {
        synchronized(lock) {
            require(ready && !mutable.value.monitoring) { "Stop monitoring and wait for storage before erasing data" }
            saveJob?.cancel(); saveJob = null; engine = GuardianEngine(); vault.deleteAll()
            mutable.value = GuardianState(statusMessage = "All local data and keys deleted")
        }
    }

    internal fun close() = synchronized(lock) { scope.cancel(); saveJob = null }

    internal fun maintainRetention() = synchronized(lock) {
        if (!ready || mutable.value.storageError != null) return@synchronized
        val clean = expire(mutable.value.stored)
        engine.expireBefore(System.currentTimeMillis() - clean.observationRetentionDays * 86_400_000L)
        val updated = clean.copy(devices = engine.devices())
        vault.write(StoredStateValidator.encode(updated))
        mutable.value = mutable.value.copy(stored = updated, devices = updated.devices)
    }

    fun signatureRules(): List<SignatureRule> = SignatureEnvelope.decodeOrBundled(state.value.stored.customSignatures)
    fun importSignatures(json: String) {
        val safe = SignatureEnvelope.import(json)
        edit { it.copy(previousSignatures = it.customSignatures, customSignatures = safe, lastDatabaseSignatureVerified = false) }
    }
    fun exportSignatures(): String = SignatureEnvelope.encode(signatureRules())
    fun rollbackSignatures() = edit { it.copy(customSignatures = it.previousSignatures, previousSignatures = it.customSignatures, lastDatabaseSignatureVerified = false) }
    fun pinSignatureKey(input: String) {
        val canonical = if (input.isBlank()) "" else SignedDatabase.normalizePublicKey(input)
        edit { it.copy(pinnedSignatureKey = canonical, lastDatabaseSignatureVerified = false) }
    }
    fun signingKeyFingerprint(): String? = state.value.stored.pinnedSignatureKey.takeIf { it.isNotBlank() }?.let(SignedDatabase::publicKeyFingerprint)
    fun importSignedSignatures(json: String) {
        val key = state.value.stored.pinnedSignatureKey
        require(key.isNotBlank()) { "Pin a separately trusted publisher key before importing a signed database" }
        val safe = SignatureEnvelope.import(SignedDatabase.verify(json, key))
        edit {
            require(it.pinnedSignatureKey == key) { "Publisher key changed during verification; retry the import" }
            it.copy(previousSignatures = it.customSignatures, customSignatures = safe, lastDatabaseSignatureVerified = true)
        }
    }
}
