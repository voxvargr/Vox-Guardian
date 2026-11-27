package com.voxguardian.core.model

/**
 * Represents a normalized observation from any wireless source.
 *
 * This enum is part of the unified scanning architecture where all raw observations
 * are normalized into a common format before being published to the [ObservationBus].
 */
enum class ObservationSource {
    /** Bluetooth Low Energy scan results. */
    BLE,

    /** Classic Bluetooth discovery events. */
    BLUETOOTH_CLASSIC,

    /** Wi-Fi scan results. */
    WIFI,

    /** Wi-Fi event notifications such as SSID changes or connection status updates. */
    WIFI_EVENT,

    /** Network-level events like IP address changes or routing table updates. */
    NETWORK,

    /** Location-based events (e.g., passive location fixes). */
    LOCATION,

    /** Motion detection events from sensors. */
    MOTION,

    /** System-level events such as Bluetooth adapter state or power management triggers. */
    SYSTEM
}

/**
 * A normalized observation representing a single wireless event captured by the system.
 *
 * Immutable and suitable for reactive streams, with fields designed for deduplication,
 * correlation, and analysis across multiple sources.
 *
 * @property id Unique identifier for this observation (used for logging/debugging).
 * @property sourceType The type of wireless technology that generated the event.
 * @property observedAtMillis Timestamp in milliseconds since epoch.
 * @property rssi Received Signal Strength Indicator if available; null otherwise.
 * @property address MAC address or identifier if applicable, else null.
 * @property manufacturerData Map from company ID to raw data bytes (for BLE advertising).
 * @property serviceUuids List of advertised service UUIDs for BLE devices.
 * @property raw Raw string representation (for debugging or future parsing).
 */
data class Observation(
    val id: String,
    val sourceType: ObservationSource,
    val observedAtMillis: Long,
    val rssi: Int?,
    val address: String?,
    val manufacturerData: Map<Int, ByteArray> = emptyMap(),
    val serviceUuids: List<String> = emptyList(),
    val raw: String?
)
