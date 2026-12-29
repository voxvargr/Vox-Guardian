package com.voxguardian.app

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.voxguardian.core.model.*
import com.voxguardian.core.observation.SignatureDatabase
import java.io.StringReader

/** Authenticated bytes still need schema validation: a user can import an invalid backup. */
internal object StoredStateValidator {
    private val gson = Gson()
    // Retained observations and device signal histories exceed the smaller signature-import budget.
    // This remains bounded by the 8 MiB encrypted envelope and the validated collection limits.
    private const val MAX_STATE_NODES = 2_000_000
    fun decode(json: String): StoredState {
        val tree = BoundedJson.parse(json, SecureVault.MAX_BYTES, MAX_STATE_NODES, objectRoot = true)
        require(tree.isJsonObject) { "Backup must contain a settings object" }
        val state = gson.fromJson(tree, StoredState::class.java)
        validate(state)
        return state
    }

    /** Every production write must satisfy the same limits as a later restart/restore. */
    fun encode(state: StoredState): String {
        validate(state)
        return gson.toJson(state).also {
            BoundedJson.preflight(it, SecureVault.MAX_BYTES, MAX_STATE_NODES, objectRoot = true)
        }
    }

    fun validate(s: StoredState) {
        require(s.schema == 1 && s.observations.size <= 6000 && s.events.size <= 2000 && s.devices.size <= 2048)
        require(s.observationRetentionDays in 1..90 && s.eventRetentionDays in 1..365)
        require(s.theme in setOf("System", "Light", "Dark") && s.tileAction in setOf("Toggle", "Sweep", "Dashboard"))
        require(s.customSignatures.length <= SignatureEnvelope.MAX_BYTES && s.previousSignatures.length <= SignatureEnvelope.MAX_BYTES)
        require(s.pinnedSignatureKey.length <= 4096)
        if (s.pinnedSignatureKey.isNotBlank()) SignedDatabase.normalizePublicKey(s.pinnedSignatureKey)
        SignatureEnvelope.decodeOrBundled(s.customSignatures)
        SignatureEnvelope.decodeOrBundled(s.previousSignatures)
        val c = s.config
        require(c.locations.size <= 100 && c.whitelist.size <= 2000 && c.networks.size <= 500)
        require(c.disabledRuleIds.size <= 500 && c.disabledRuleIds.all { it.length in 1..80 })
        require(c.modules.size <= ModuleId.entries.size && c.modules.all { (id, value) -> id in ModuleId.entries && value.action in ResponseAction.entries })
        val p = c.scan
        require(listOf(p.unfamiliarIntervalSeconds, p.walkingIntervalSeconds, p.drivingIntervalSeconds,
            p.stationaryIntervalSeconds, p.suspiciousIntervalSeconds).all { it in 15..86400 })
        require(p.suspiciousTimeoutSeconds in 15..3600 && p.scanWindowSeconds in 3..60 && p.sweepDurationSeconds in 15..600)
        require(p.eventCooldownSeconds in 15..86400 && p.minimumFollowingMinutes in 15..1440 &&
            p.minimumFollowingSightings in 4..50 && p.minimumLocationSeparationMeters in 100..5000)
        require(c.locations.map { it.id }.distinct().size == c.locations.size)
        c.locations.forEach { location ->
            require(location.id.length in 1..100 && location.label.length in 1..160)
            require(location.radiusMeters in 25..10000 && location.intervalSeconds in 15..86400)
            require((location.latitude == null) == (location.longitude == null))
            location.latitude?.let { require(it.isFinite() && it in -90.0..90.0) }
            location.longitude?.let { require(it.isFinite() && it in -180.0..180.0) }
            require(location.networkSsids.size <= 100 && location.networkSsids.all { it.length in 1..160 })
        }
        c.networks.forEach { network ->
            require(network.id.length in 1..100 && network.ssid.length in 1..160 && network.approvedBssids.size in 1..100)
            require(network.approvedBssids.all { it.length in 1..160 } && network.allowedSecurity.all { it in NetworkSecurity.entries })
            require(network.dns.size <= 32 && network.dns.all { it.length in 1..160 })
        }
        c.whitelist.forEach { trust ->
            require(trust.deviceKey.length in 1..256 && trust.fingerprint.length <= 256 && trust.label.length in 1..160)
            require(trust.modules.size <= ModuleId.entries.size && trust.modules.all { it in ModuleId.entries })
            trust.locationId?.let { require(it.length in 1..100) }
            trust.expiresAt?.let { require(it > 0) }
        }
        val latest = System.currentTimeMillis() + 300_000L
        s.observations.forEach { observation ->
            require(observation.source in ObservationSource.entries && observation.timestamp in 0..latest && observation.id.length in 1..100)
            observation.address?.let { require(it.length <= 256) }
            observation.name?.let { require(it.length <= 160) }
            require(observation.serviceUuids.size <= 128 && observation.serviceUuids.all { it.length <= 100 })
            require(observation.manufacturerData.size <= 32 && observation.manufacturerData.all { (id, value) -> id in 0..65535 && value.size <= 512 })
            require(observation.serviceData.size <= 128 && observation.serviceData.all { (id, value) -> id.length <= 100 && value.size <= 512 })
            require(observation.attributes.size <= 64 && observation.attributes.all { (key, value) -> key.length in 1..100 && value.length <= 1000 })
            observation.location?.let(::validateLocation)
            observation.network?.let { network ->
                require(network.security in NetworkSecurity.entries && network.transport.length <= 100)
                require(network.dns.size <= 32 && network.dns.all { it.length <= 160 })
            }
        }
        require(s.events.map { it.id }.distinct().size == s.events.size)
        s.events.forEach { event ->
            require(event.id.length in 1..100 && event.timestamp in 0..latest && event.module in ModuleId.entries)
            require(event.title.length in 1..500 && event.explanation.length <= 5000 && event.evidence.size <= 100 && event.evidence.all { it.length <= 5000 })
            require(event.severity in Severity.entries && event.action in ResponseAction.entries)
            validateConfidence(event.confidence)
        }
        s.devices.forEach { device ->
            require(device.key.length in 1..256 && device.source in ObservationSource.entries && device.fingerprint.length <= 256)
            require(device.firstSeen in 0..latest && device.lastSeen in device.firstSeen..latest)
            require(device.signals.size <= 60 && device.signals.all { it.timestamp in 0..latest && it.rssi in -127..20 })
            device.smoothedRssi?.let { require(it.isFinite()) }
            device.identification?.let { id ->
                require(id.ruleId.length in 1..80 && id.label.length in 1..160 && id.confidence in EvidenceClass.entries)
                require(id.category in setOf("tracker", "wearable", "recording", "hardware", "drone") && id.source.length <= 1000)
                require(id.evidence.size <= 100 && id.evidence.all { it.length <= 5000 })
            }
        }
    }

    private fun validateLocation(fix: LocationFix) {
        require(fix.latitude.isFinite() && fix.latitude in -90.0..90.0 && fix.longitude.isFinite() && fix.longitude in -180.0..180.0)
        require(fix.accuracyMeters.isFinite() && fix.accuracyMeters >= 0 && fix.timestamp >= 0)
    }
    private fun validateConfidence(c: ConfidenceScores) {
        require(listOf(c.identity, c.capability, c.behavior, c.authenticity, c.reliability).all { it in EvidenceClass.entries })
    }
}

internal object SignatureEnvelope {
    const val MAX_BYTES = 256 * 1024
    private val gson = Gson()
    fun encode(rules: List<SignatureRule>): String = gson.toJson(mapOf("version" to 1, "rules" to rules))
    fun decodeOrBundled(json: String): List<SignatureRule> = if (json.isBlank()) SignatureDatabase.bundledRules() else decode(json)
    fun import(json: String): String = encode(decode(json).map { it.copy(hardwareValidated = false, confidence = EvidenceClass.POSSIBLE) })
    private fun decode(json: String): List<SignatureRule> {
        val tree = BoundedJson.parse(json, MAX_BYTES)
        require(tree.isJsonObject) { "Signature database must be an object" }
        val obj = tree.asJsonObject
        require(obj.keySet() == setOf("version", "rules")) { "Signature database needs version and rules only" }
        val version = obj["version"]
        require(version.isJsonPrimitive && version.asJsonPrimitive.isNumber && version.asString == "1") { "Unsupported signature schema version" }
        require(obj["rules"].isJsonArray && obj["rules"].asJsonArray.size() <= 500) { "At most 500 rules are allowed" }
        val defaults = gson.toJsonTree(SignatureRule("", "", "", "", "")).asJsonObject
        val allowedFields = defaults.keySet() + setOf("manufacturerId", "serviceUuid", "payloadHex", "maskHex", "namePrefix")
        val rules = obj["rules"].asJsonArray.map { value ->
            require(value.isJsonObject && value.asJsonObject.keySet().all { it in allowedFields }) { "Unknown signature rule field" }
            val merged = defaults.deepCopy()
            value.asJsonObject.entrySet().forEach { (key, field) -> merged.add(key, field) }
            gson.fromJson(merged, SignatureRule::class.java)
        }
        require(rules.all { it.confidence in EvidenceClass.entries && it.firmware.length <= 160 }) { "Invalid rule evidence class" }
        SignatureDatabase.validate(rules)
        return rules
    }
}

internal class JsonComplexityException(val limit: String) : IllegalArgumentException("JSON complexity limit exceeded")

internal object BoundedJson {
    private const val DEFAULT_MAX_NODES = 150_000
    private val nullable = setOf("address", "name", "rssi", "location", "network", "event", "identityKey", "ssid", "bssid",
        "gateway", "gatewayMac", "proxy", "vpnActive", "privateDnsActive", "captivePortal", "bandMhz", "latitude", "longitude",
        "locationId", "expiresAt", "smoothedRssi", "identification", "deviceKey", "manufacturerId", "serviceUuid", "payloadHex", "maskHex", "namePrefix")
    fun parse(json: String, maxBytes: Int, maxNodes: Int = DEFAULT_MAX_NODES, objectRoot: Boolean = false): JsonElement {
        preflight(json, maxBytes, maxNodes, objectRoot)
        return JsonReader(StringReader(json)).apply { strictness = Strictness.STRICT }.use(JsonParser::parseReader)
    }

    fun preflight(json: String, maxBytes: Int, maxNodes: Int = DEFAULT_MAX_NODES, objectRoot: Boolean = false) {
        require(maxNodes in 1..2_000_000)
        require(json.length <= maxBytes && json.toByteArray(Charsets.UTF_8).size <= maxBytes) { "Import exceeds its size limit" }
        // Bound the token stream BEFORE Gson allocates a tree. Strict JSON syntax alone
        // does not cap nesting, object count or duplicate names in Gson 2.11.
        var nodes = 0
        val preflight = JsonReader(StringReader(json)).apply { strictness = Strictness.STRICT }
        fun consume(depth: Int, field: String? = null) {
            if (depth > 24) throw JsonComplexityException("DEPTH")
            if (++nodes > maxNodes) throw JsonComplexityException("NODES")
            when (preflight.peek()) {
                JsonToken.BEGIN_ARRAY -> {
                    preflight.beginArray()
                    while (preflight.hasNext()) consume(depth + 1)
                    preflight.endArray()
                }
                JsonToken.BEGIN_OBJECT -> {
                    preflight.beginObject()
                    val seen = mutableSetOf<String>()
                    while (preflight.hasNext()) {
                        val name = preflight.nextName()
                        require(name.length <= 256 && seen.add(name)) { "Oversized or duplicate JSON field" }
                        consume(depth + 1, name)
                    }
                    preflight.endObject()
                }
                JsonToken.NULL -> {
                    require(field in nullable) { "Null in a required field" }
                    preflight.nextNull()
                }
                JsonToken.STRING -> {
                    val value = preflight.nextString()
                    val maximum = if (field in setOf("customSignatures", "previousSignatures")) SignatureEnvelope.MAX_BYTES else 5000
                    require(value.length <= maximum) { "String exceeds its size limit" }
                }
                JsonToken.NUMBER -> {
                    val value = preflight.nextString()
                    require(value.length <= 128 && value.toDoubleOrNull()?.isFinite() == true) { "Invalid or non-finite number" }
                }
                JsonToken.BOOLEAN -> preflight.nextBoolean()
                else -> error("Expected a JSON value")
            }
        }
        preflight.use {
            if (objectRoot) require(it.peek() == JsonToken.BEGIN_OBJECT) { "Saved state must be an object" }
            consume(0)
            require(it.peek() == JsonToken.END_DOCUMENT) { "Trailing JSON content" }
        }
    }
}
