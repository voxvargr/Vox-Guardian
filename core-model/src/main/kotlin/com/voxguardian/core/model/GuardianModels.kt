package com.voxguardian.core.model

import java.util.UUID

/** Platform-neutral input. Identifiers are private local values; never write them to logs. */
data class GuardianObservation(
    val source: ObservationSource,
    val timestamp: Long = System.currentTimeMillis(),
    val id: String = UUID.randomUUID().toString(),
    val address: String? = null,
    val name: String? = null,
    val rssi: Int? = null,
    val manufacturerData: Map<Int, ByteArray> = emptyMap(),
    val serviceUuids: Set<String> = emptySet(),
    val serviceData: Map<String, ByteArray> = emptyMap(),
    val bonded: Boolean = false,
    val connected: Boolean = false,
    val location: LocationFix? = null,
    val network: NetworkSnapshot? = null,
    val event: String? = null,
    val attributes: Map<String, String> = emptyMap(),
    val identityKey: String? = null
)

data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestamp: Long,
    val approximate: Boolean = false
) {
    fun usable(now: Long) = latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
        accuracyMeters in 0f..100f && !approximate && now - timestamp in 0..300_000L
}

enum class NetworkSecurity { OPEN, WEP, WPA1, WPA2, WPA3, ENHANCED_OPEN, ENTERPRISE, UNKNOWN }

data class NetworkSnapshot(
    val ssid: String? = null,
    val bssid: String? = null,
    val security: NetworkSecurity = NetworkSecurity.UNKNOWN,
    val gateway: String? = null,
    val gatewayMac: String? = null,
    val dns: Set<String> = emptySet(),
    val proxy: String? = null,
    val vpnActive: Boolean? = null,
    val privateDnsActive: Boolean? = null,
    val captivePortal: Boolean? = null,
    val connected: Boolean = true,
    val transport: String = "Wi-Fi",
    val bandMhz: Int? = null
)

enum class ResponseAction { NOTIFY, ASK, DISCONNECT }
enum class CapabilityStatus { EXPERIMENTAL, PARTIAL, UNAVAILABLE, PLANNED }
enum class ModuleGroup { BLUETOOTH, NETWORK, ADDITIONAL }

/** Every advertised feature has its own control and honest capability state. */
enum class ModuleId(
    val title: String,
    val description: String,
    val group: ModuleGroup,
    val requirement: String,
    val status: CapabilityStatus = CapabilityStatus.EXPERIMENTAL,
    val defaultEnabled: Boolean = true,
    val authenticityCheck: Boolean = false
) {
    TRACKERS("Known trackers", "Identify documented tracker advertisements. Presence alone is not stalking.", ModuleGroup.BLUETOOTH, "Nearby devices and location"),
    FOLLOWING("Repeated accompaniment", "Require independent sightings, elapsed time and separated accurate locations.", ModuleGroup.BLUETOOTH, "Precise passive location"),
    STATIONARY("Trusted-place anomalies", "Flag a persistent unfamiliar device after enough local observations; no automatic trust.", ModuleGroup.BLUETOOTH, "Configured trusted location"),
    WEARABLES("Recording-capable wearables", "Candidate identification only; never claims active recording.", ModuleGroup.BLUETOOTH, "A validated or user imported rule", CapabilityStatus.PARTIAL, false),
    HARDWARE("Wireless hardware awareness", "Optional candidate identification; generic boards are not malicious.", ModuleGroup.BLUETOOTH, "User imported evidence-based rule", CapabilityStatus.PARTIAL, false),
    BLUETOOTH_IDENTITY("Bluetooth identity changes", "Check bond loss, missing-key events and changed trusted capabilities.", ModuleGroup.BLUETOOTH, "Bluetooth connection permission", CapabilityStatus.PARTIAL, true, true),
    PAIRING("Pairing requests", "Report visible pairing requests; Android does not expose all authentication events.", ModuleGroup.BLUETOOTH, "Bluetooth connection permission", CapabilityStatus.PARTIAL),
    RECONNECT("Repeated reconnects", "Report repeated visible connect events as an anomaly.", ModuleGroup.BLUETOOTH, "Bluetooth connection events", CapabilityStatus.PARTIAL),
    HID("Unexpected input devices", "Report observed connections advertising a keyboard or mouse HID service.", ModuleGroup.BLUETOOTH, "Available service or profile evidence", CapabilityStatus.PARTIAL),
    BLUETOOTH_STATE("Bluetooth state changes", "Record adapter power and discoverability changes.", ModuleGroup.BLUETOOTH, "Bluetooth connection permission", CapabilityStatus.PARTIAL),
    FLOODING("Advertisement bursts", "Notice unusually broad observed advertisement bursts; not proof of attack.", ModuleGroup.BLUETOOTH, "Shared BLE observations", CapabilityStatus.EXPERIMENTAL, false),
    WIFI_IDENTITY("Wi-Fi identity", "Compare explicit trusted SSIDs, approved BSSIDs and gateway evidence.", ModuleGroup.NETWORK, "Wi-Fi and location permissions", CapabilityStatus.PARTIAL, true, true),
    WIFI_DOWNGRADE("Wi-Fi security downgrades", "Check explicit allowed security methods, including approved transition modes.", ModuleGroup.NETWORK, "Available network security type", CapabilityStatus.PARTIAL, true, true),
    DNS_PROXY("DNS and proxy changes", "Report observed DNS, Private DNS and proxy changes; not proof of hijacking.", ModuleGroup.NETWORK, "Network state", CapabilityStatus.PARTIAL, true, true),
    VPN("VPN state changes", "Observe VPN activation and disconnection without using the VPN slot.", ModuleGroup.NETWORK, "Network state", CapabilityStatus.PARTIAL),
    CAPTIVE_OPEN("Captive and open networks", "Report observed open networks and captive portals on connection.", ModuleGroup.NETWORK, "Network state", CapabilityStatus.PARTIAL),
    GATEWAY("Gateway and neighbor changes", "Compare accessible gateway or neighbor identities on authorized networks.", ModuleGroup.NETWORK, "Optional validated privileged neighbor provider", CapabilityStatus.PARTIAL, false, true),
    WIFI_FOLLOWING("Repeated access point encounters", "Require separated locations and repeated observations of the same AP identity.", ModuleGroup.NETWORK, "Precise passive location", CapabilityStatus.EXPERIMENTAL, false),
    LOCAL_DISCOVERY("Authorized LAN inventory", "User initiated discovery on networks you own or are authorized to inspect.", ModuleGroup.NETWORK, "Explicit per-sweep authorization", CapabilityStatus.PARTIAL, false),
    HOTSPOT("Hotspot clients and tethering", "Client identities require validated privileged interfaces.", ModuleGroup.NETWORK, "Device-specific privileged support", CapabilityStatus.UNAVAILABLE, false),
    MAC_PRIVACY("Permanent hardware MAC use", "Stock Android does not reliably expose the selected randomization policy.", ModuleGroup.NETWORK, "Validated privileged saved-network interface", CapabilityStatus.UNAVAILABLE, false),
    USB("USB connections", "Report USB device attachment and visible input-device classes.", ModuleGroup.ADDITIONAL, "USB host events", CapabilityStatus.PARTIAL),
    DEBUGGING("Debugging state", "Report debugging changes only from validated privileged evidence; never enable debugging.", ModuleGroup.ADDITIONAL, "Validated privileged provider; standard ADB status is unavailable", CapabilityStatus.UNAVAILABLE),
    CERTIFICATES("Trusted certificate changes", "Compare accessible system trust-store fingerprints; work profiles may differ.", ModuleGroup.ADDITIONAL, "Platform trust store", CapabilityStatus.PARTIAL, false, true),
    DRONE("Drone Remote ID", "Parse supported broadcast Remote ID Basic ID frames; no coverage guarantee.", ModuleGroup.ADDITIONAL, "Compatible BLE or Wi-Fi hardware", CapabilityStatus.PARTIAL, false),
    NFC("NFC security events", "Android does not expose general passive NFC security monitoring to ordinary apps.", ModuleGroup.ADDITIONAL, "Unsupported general monitoring API", CapabilityStatus.UNAVAILABLE, false),
    PROFILE_SHARING("Bluetooth sharing and security state", "Contacts/message access, encryption keys and general downgrade events are not exposed reliably.", ModuleGroup.BLUETOOTH, "Validated vendor or privileged event source", CapabilityStatus.UNAVAILABLE, false)
}

data class ModuleConfig(
    val enabled: Boolean = true,
    val action: ResponseAction = ResponseAction.NOTIFY,
    val notifyRoutine: Boolean = false
)

data class ScanPolicy(
    val unfamiliarIntervalSeconds: Int = 120,
    val walkingIntervalSeconds: Int = 60,
    val drivingIntervalSeconds: Int = 120,
    val stationaryIntervalSeconds: Int = 300,
    val suspiciousIntervalSeconds: Int = 15,
    val suspiciousTimeoutSeconds: Int = 180,
    val scanWindowSeconds: Int = 10,
    val sweepDurationSeconds: Int = 60,
    val eventCooldownSeconds: Int = 1800,
    val minimumFollowingMinutes: Int = 30,
    val minimumFollowingSightings: Int = 4,
    val minimumLocationSeparationMeters: Int = 200
)

data class TrustedLocation(
    val id: String,
    val label: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Int = 150,
    val networkSsids: Set<String> = emptySet(),
    val intervalSeconds: Int = 600
)

data class TrustedNetwork(
    val id: String,
    val ssid: String,
    val approvedBssids: Set<String>,
    val allowedSecurity: Set<NetworkSecurity> = emptySet(),
    val gateway: String? = null,
    val gatewayMac: String? = null,
    val dns: Set<String> = emptySet(),
    val proxy: String? = null
)

/** Trust requires the local identity key AND recorded evidence; never name-only or MAC-only. */
data class TrustEntry(
    val deviceKey: String,
    val fingerprint: String,
    val label: String,
    val bonded: Boolean = false,
    val locationId: String? = null,
    val expiresAt: Long? = null,
    val modules: Set<ModuleId> = emptySet(),
    val watchlisted: Boolean = false
)

data class GuardianConfig(
    val modules: Map<ModuleId, ModuleConfig> = ModuleId.entries.associateWith { ModuleConfig(it.defaultEnabled) },
    val whitelist: List<TrustEntry> = emptyList(),
    val networks: List<TrustedNetwork> = emptyList(),
    val locations: List<TrustedLocation> = emptyList(),
    val scan: ScanPolicy = ScanPolicy(),
    val disabledRuleIds: Set<String> = emptySet()
) {
    fun enabled(module: ModuleId) = module.status != CapabilityStatus.UNAVAILABLE && module.status != CapabilityStatus.PLANNED &&
        (modules[module]?.enabled ?: module.defaultEnabled)
    fun action(module: ModuleId) = modules[module]?.action ?: ResponseAction.NOTIFY
}

data class ConfidenceScores(
    val identity: EvidenceClass = EvidenceClass.UNKNOWN,
    val capability: EvidenceClass = EvidenceClass.UNKNOWN,
    val behavior: EvidenceClass = EvidenceClass.UNKNOWN,
    val authenticity: EvidenceClass = EvidenceClass.UNKNOWN,
    val reliability: EvidenceClass = EvidenceClass.POSSIBLE
)

data class Identification(
    val ruleId: String,
    val label: String,
    val category: String,
    val confidence: EvidenceClass,
    val evidence: List<String>,
    val source: String,
    val hardwareValidated: Boolean = false
)

data class SignalSample(val timestamp: Long, val rssi: Int)

data class DeviceRecord(
    val key: String,
    val address: String?,
    val name: String?,
    val source: ObservationSource,
    val fingerprint: String,
    val bonded: Boolean,
    val connected: Boolean,
    val firstSeen: Long,
    val lastSeen: Long,
    val sightings: Int,
    val rssi: Int?,
    val smoothedRssi: Float?,
    val signals: List<SignalSample>,
    val identification: Identification? = null,
    val locationId: String? = null,
    val trusted: Boolean = false,
    val watchlisted: Boolean = false
)

enum class Severity { INFO, LOW, MEDIUM, HIGH }

data class ThreatEvent(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long,
    val module: ModuleId,
    val title: String,
    val explanation: String,
    val evidence: List<String>,
    val confidence: ConfidenceScores,
    val severity: Severity,
    val deviceKey: String? = null,
    val action: ResponseAction = ResponseAction.NOTIFY,
    val connected: Boolean = false,
    val saved: Boolean = false,
    val scopeKey: String? = null
)

data class AnalysisResult(val device: DeviceRecord? = null, val events: List<ThreatEvent> = emptyList(), val accepted: Boolean = true)

enum class Movement { UNKNOWN, STATIONARY, WALKING, DRIVING }
data class ScanDecision(val intervalSeconds: Int, val windowSeconds: Int, val reason: String, val opportunistic: Boolean = true)

/** Bounded, data-only pattern. A name alone can never produce more than POSSIBLE identity. */
data class SignatureRule(
    val id: String,
    val label: String,
    val category: String,
    val source: String,
    val license: String,
    val manufacturerId: Int? = null,
    val serviceUuid: String? = null,
    val payloadHex: String? = null,
    val maskHex: String? = null,
    val payloadOffset: Int = 0,
    val minimumLength: Int = 0,
    val namePrefix: String? = null,
    val excludeNamePrefixes: Set<String> = emptySet(),
    val confidence: EvidenceClass = EvidenceClass.POSSIBLE,
    val hardwareValidated: Boolean = false,
    val firmware: String = "Unknown",
    val enabled: Boolean = true
)

data class RemoteIdBasicId(val identifier: String, val idType: Int, val aircraftType: Int, val protocolVersion: Int)




