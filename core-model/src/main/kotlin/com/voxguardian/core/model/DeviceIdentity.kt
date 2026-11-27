package com.voxguardian.core.model

/**
 * Encapsulates the identity of a wireless device: stable identifiers plus metadata.
 *
 * Device identity intentionally does NOT rely solely on MAC address or name, both of
 * which can change (address randomization) or be spoofed. Where available, the
 * [fingerprintHash] captures a hash of stable advertised content (service data,
 * manufacturer payload structure) so that identity survives address rotation.
 *
 * Cryptographic bonding evidence (when bonded=true) takes precedence over name-based
 * matching; see the spec's Bluetooth impersonation detection requirements.
 */
data class DeviceIdentity(
    /** Device address (MAC). Treated as an unstable hint, not proof of identity. */
    val address: String,

    /** Whether this device is bonded (paired) with this Android device. */
    val bonded: Boolean,

    /** Human-readable advertised name if available, otherwise null. Spoakable hint only. */
    val name: String?,

    /** Manufacturer ID from the Bluetooth SIG registry; may be null. */
    val manufacturerId: Int?,

    /** List of service UUIDs advertised by the device (for BLE). */
    val serviceUuids: List<String>,

    /**
     * Hash of stable advertising content used to correlate a device across address
     * changes; null when not enough stable content is available.
     */
    val fingerprintHash: String?
)
