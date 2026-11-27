/* Tracker pattern constants adapted from AirGuard (Apache-2.0), commit
 * d515c534be7aac370de33e7bae0136a7b995e0cf. Source types/AirTag.kt,
 * AppleFindMy.kt, Tile.kt, Chipolo.kt, PebbleBee.kt, SamsungTracker.kt,
 * GoogleFindMyNetwork.kt. See THIRD_PARTY_NOTICES.md for attribution.
 * Independent portable matching implementation; no Android/GATT/service code imported.
 */
package com.voxguardian.core.observation

import com.voxguardian.core.model.*
import java.util.UUID

class SignatureDatabase(val rules: List<SignatureRule> = bundledRules(), val version: Int = 1) {
    init { require(version in 1..1_000_000) { "Invalid database version" }; validate(rules) }

    fun classify(observation: GuardianObservation, disabledRuleIds: Set<String> = emptySet()): Identification? {
        return rules.asSequence().filter { it.enabled && it.id !in disabledRuleIds }
            .mapNotNull { rule -> match(rule, observation) }
            .maxByOrNull { it.confidence.ordinal.let { ordinal -> 4 - ordinal } }
    }

    private fun match(rule: SignatureRule, obs: GuardianObservation): Identification? {
        if (rule.excludeNamePrefixes.any { obs.name?.startsWith(it, true) == true }) return null
        if (rule.namePrefix != null && obs.name?.startsWith(rule.namePrefix!!, true) != true) return null
        val service = rule.serviceUuid?.lowercase()
        val serviceData = obs.serviceData.entries.firstOrNull { it.key.lowercase() == service }?.value
        if (service != null && service !in obs.serviceUuids.map { it.lowercase() } && serviceData == null) return null
        val bytes = if (rule.manufacturerId != null) obs.manufacturerData[rule.manufacturerId] ?: return null else serviceData
        if (rule.minimumLength > 0 && (bytes?.size ?: 0) < rule.minimumLength) return null
        if (rule.payloadHex != null) {
            val payload = hex(rule.payloadHex!!)
            val mask = rule.maskHex?.let(::hex) ?: ByteArray(payload.size) { 0xff.toByte() }
            if (bytes == null || bytes.size < rule.payloadOffset + payload.size) return null
            if (payload.indices.any { i ->
                (bytes[i + rule.payloadOffset].toInt() and mask[i].toInt()) != (payload[i].toInt() and mask[i].toInt())
            }) return null
        }
        val evidence = buildList {
            rule.manufacturerId?.let { add("Manufacturer field 0x%04x and required payload pattern".format(it)) }
            service?.let { add("Advertised service $it${if (rule.payloadHex != null) " with protocol payload pattern" else " (spoofable)"}") }
            rule.namePrefix?.let { add("Advertised name prefix (spoofable)") }
            add("Hardware validation: ${if (rule.hardwareValidated) "declared by rule author; not independently verified by app" else "not yet performed"}")
            add("This classification does not establish ownership, tracking intent or active recording.")
        }
        val confidence = if (rule.manufacturerId == null && rule.serviceUuid == null) EvidenceClass.POSSIBLE else
            if (rule.confidence == EvidenceClass.VERIFIED) EvidenceClass.PROBABLE else rule.confidence
        return Identification(rule.id, rule.label, rule.category, confidence, evidence, rule.source, rule.hardwareValidated)
    }

    companion object {
        private const val AIRGUARD = "https://github.com/seemoo-lab/AirGuard/tree/d515c534be7aac370de33e7bae0136a7b995e0cf/app/src/main/java/de/seemoo/at_tracking_detection/database/models/device/types/"
        private const val PIGTAIL_TRACKER = "https://github.com/benbaker76/Pigtail (src/BleTracker.cpp), MIT"
        private const val PIGTAIL_GLASSES = "https://github.com/benbaker76/Pigtail (src/BleGlasses.cpp), MIT"
        private const val BLEHOUND = "https://github.com/GH0ST3CH/BLE-Hound device classification, MIT"
        fun uuid(short: String) = "0000${short.lowercase()}-0000-1000-8000-00805f9b34fb"
        fun bundledRules(): List<SignatureRule> = listOf(
            SignatureRule("apple-airtag", "AirTag-compatible advertisement", "tracker", AIRGUARD + "AirTag.kt", "Apache-2.0", manufacturerId = 0x004c, payloadHex = "121910", maskHex = "ffff30", minimumLength = 27, confidence = EvidenceClass.PROBABLE),
            SignatureRule("apple-findmy", "Apple Find My accessory candidate", "tracker", AIRGUARD + "AppleFindMy.kt", "Apache-2.0", manufacturerId = 0x004c, payloadHex = "121920", maskHex = "ffff30", minimumLength = 27, confidence = EvidenceClass.PROBABLE),
            SignatureRule("apple-findmy-earbuds", "Find My accessory subtype candidate", "tracker", AIRGUARD + "AirPods.kt", "Apache-2.0", manufacturerId = 0x004c, payloadHex = "121930", maskHex = "ffff30", minimumLength = 27, confidence = EvidenceClass.PROBABLE),
            SignatureRule("apple-findmy-family", "Find My family advertisement candidate", "tracker", AIRGUARD + "AppleDevice.kt", "Apache-2.0", manufacturerId = 0x004c, payloadHex = "1219", minimumLength = 27),
            SignatureRule("tile", "Tile-compatible tracker", "tracker", AIRGUARD + "Tile.kt", "Apache-2.0", serviceUuid = uuid("feed"), payloadHex = "0200", minimumLength = 2, confidence = EvidenceClass.PROBABLE),
            SignatureRule("chipolo", "Chipolo service candidate", "tracker", AIRGUARD + "Chipolo.kt", "Apache-2.0", serviceUuid = uuid("fe33")),
            SignatureRule("pebblebee", "Pebblebee service candidate", "tracker", AIRGUARD + "PebbleBee.kt", "Apache-2.0", serviceUuid = uuid("fa25")),
            SignatureRule("samsung-smarttag", "Samsung tracker protocol candidate", "tracker", AIRGUARD + "SamsungTracker.kt", "Apache-2.0", serviceUuid = uuid("fd5a"), payloadHex = "10", maskHex = "f8", minimumLength = 12, confidence = EvidenceClass.PROBABLE),
            SignatureRule("google-findhub", "Google Find Hub protocol candidate", "tracker", AIRGUARD + "GoogleFindMyNetwork.kt", "Apache-2.0", serviceUuid = uuid("feaa"), payloadHex = "40", maskHex = "fe", minimumLength = 22, confidence = EvidenceClass.PROBABLE),
            // Samsung Find My Mobile service, distinct from fd5a SmartTag protocol (Pigtail, MIT)
            SignatureRule("samsung-findmobile", "Samsung Find My Mobile service candidate", "tracker", PIGTAIL_TRACKER, "MIT", serviceUuid = uuid("fd69"), confidence = EvidenceClass.POSSIBLE),
            // Meta Ray-Ban wearable; second Meta company id 0x058E documented in label (Pigtail, MIT)
            SignatureRule("meta-glasses", "Meta Ray-Ban wearable candidate (second Meta company id 0x058E also documented)", "wearable", PIGTAIL_GLASSES, "MIT", manufacturerId = 0x01AB, confidence = EvidenceClass.POSSIBLE),
            // EssilorLuxottica-family wearable (Pigtail, MIT)
            SignatureRule("essilor-glasses", "EssilorLuxottica-family wearable candidate", "wearable", PIGTAIL_GLASSES, "MIT", manufacturerId = 0x0D53, confidence = EvidenceClass.POSSIBLE),
            // Snap Spectacles wearable (Pigtail, MIT)
            SignatureRule("snap-spectacles", "Snap Spectacles wearable candidate", "wearable", PIGTAIL_GLASSES, "MIT", manufacturerId = 0x03C2, confidence = EvidenceClass.POSSIBLE),
            // Flipper-format multi-tool; presence alone is not malice (BLE-Hound, MIT)
            SignatureRule("flipper-zero", "Flipper-format multi-tool candidate", "hardware", BLEHOUND, "MIT", namePrefix = "Flipper", confidence = EvidenceClass.POSSIBLE),
            // Generic ESP32 dev board; name-only rules are capped to POSSIBLE by design (BLE-Hound, MIT)
            SignatureRule("esp32-devboard", "ESP32 development board candidate", "hardware", BLEHOUND, "MIT", namePrefix = "ESP32", confidence = EvidenceClass.POSSIBLE)
        )

        fun validate(rules: List<SignatureRule>) {
            require(rules.size <= 500) { "At most 500 signature rules are allowed" }
            require(rules.map { it.id }.distinct().size == rules.size) { "Rule IDs must be unique" }
            rules.forEach { rule ->
                require(rule.id.matches(Regex("[a-zA-Z0-9_.-]{1,80}"))) { "Invalid rule ID" }
                require(rule.label.length in 1..160 && rule.source.length in 1..1000 && rule.license.length in 1..100) { "Rule needs bounded label, source and license" }
                require(rule.category in setOf("tracker", "wearable", "recording", "hardware", "drone")) { "Unknown category" }
                require(rule.manufacturerId == null || rule.manufacturerId in 0..65535) { "Invalid manufacturer ID" }
                require(rule.serviceUuid == null || runCatching { UUID.fromString(rule.serviceUuid) }.isSuccess) { "Invalid service UUID" }
                require(rule.manufacturerId != null || rule.serviceUuid != null || !rule.namePrefix.isNullOrBlank()) { "Empty matching rule" }
                require(rule.payloadOffset in 0..255 && rule.minimumLength in 0..512) { "Invalid payload bounds" }
                require(rule.namePrefix == null || rule.namePrefix!!.length in 2..100) { "Invalid name prefix" }
                require(rule.excludeNamePrefixes.size <= 20 && rule.excludeNamePrefixes.all { it.length in 1..100 }) { "Invalid exclusions" }
                rule.payloadHex?.let { value -> require(value.length in 2..512 && value.length % 2 == 0 && value.all { it in "0123456789abcdefABCDEF" }) { "Invalid payload hex" } }
                require(rule.maskHex == null || (rule.payloadHex != null && rule.maskHex!!.length == rule.payloadHex!!.length && rule.maskHex!!.all { it in "0123456789abcdefABCDEF" })) { "Mask and payload must have equal lengths" }
                require(rule.payloadHex == null || rule.manufacturerId != null || rule.serviceUuid != null) { "Payload requires a source field" }
            }
        }
        private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }
}

/** OpenDroneID broadcast framing; parser rejects short, malformed and unsupported Basic IDs.
 * Framing reference receiver-android BluetoothScanner.java, Apache-2.0. This does not validate a transmitter.
 */
object RemoteIdParser {
    fun parseServiceData(data: ByteArray): List<RemoteIdBasicId> {
        if (data.size < 27 || (data[0].toInt() and 255) != 0x0d) return emptyList()
        val message = data.copyOfRange(2, data.size)
        val type = (message[0].toInt() ushr 4) and 15
        if (type == 15) {
            if (message.size < 3 || (message[1].toInt() and 255) != 25) return emptyList()
            val count = message[2].toInt() and 255
            if (count !in 1..9 || message.size < 3 + count * 25) return emptyList()
            return (0 until count).mapNotNull { parseMessage(message.copyOfRange(3 + it * 25, 28 + it * 25)) }
        }
        return listOfNotNull(parseMessage(message.take(25).toByteArray()))
    }

    private fun parseMessage(bytes: ByteArray): RemoteIdBasicId? {
        if (bytes.size != 25 || (bytes[0].toInt() and 0xf0) != 0) return null
        val version = bytes[0].toInt() and 15
        val idType = (bytes[1].toInt() ushr 4) and 15
        val aircraft = bytes[1].toInt() and 15
        if (version !in 1..2 || idType !in 1..4) return null
        val raw = bytes.copyOfRange(2, 22)
        val until = raw.indexOf(0).let { if (it < 0) raw.size else it }
        if (until == 0 || raw.take(until).any { (it.toInt() and 255) !in 32..126 }) return null
        return RemoteIdBasicId(String(raw, 0, until, Charsets.US_ASCII), idType, aircraft, version)
    }
}


