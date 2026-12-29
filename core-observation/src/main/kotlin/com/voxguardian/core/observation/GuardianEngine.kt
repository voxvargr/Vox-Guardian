package com.voxguardian.core.observation

import com.voxguardian.core.model.*
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.*

/** Shared, synchronous analysis. Android acquisition and notification side effects live outside this class.
 * Following thresholds are independently implemented from AirGuard's documented time/location/count approach.
 * Address rotation is not merged using non-unique manufacturer/service fingerprints.
 */
class GuardianEngine(private val signatures: SignatureDatabase = SignatureDatabase(),
                     private val baseline: LocationBaseline = LocationBaseline()) {
    private data class Sighting(val time: Long, val location: LocationFix?, val locationId: String?)
    private val inventory = LinkedHashMap<String, DeviceRecord>(256, .75f, true)
    private val sightings = mutableMapOf<String, MutableList<Sighting>>()
    private val cooldowns = LinkedHashMap<String, Pair<Long, Severity>>()
    private val reconnects = mutableMapOf<String, MutableList<Long>>()
    private val dedup = LinkedHashMap<String, Long>()
    private var previousNetwork: NetworkSnapshot? = null
    private var currentLocation: LocationFix? = null
    private var currentLocationId: String? = null
    private var currentNetwork: NetworkSnapshot? = null
    private val burst = mutableMapOf<Long, MutableSet<String>>()

    /** Restore local snapshots without creating detections or claiming a live connection. */
    @Synchronized fun restoreDevices(records: List<DeviceRecord>, config: GuardianConfig = GuardianConfig()) {
        records.sortedBy { it.lastSeen }.takeLast(2048).forEach { saved ->
            if (saved.key.isBlank() || saved.lastSeen < 0 || saved.firstSeen > saved.lastSeen) return@forEach
            val identification = saved.identification?.let { id ->
                val rule = signatures.rules.firstOrNull { it.id == id.ruleId && it.enabled && it.label == id.label && it.source == id.source }
                if (rule == null || id.ruleId in config.disabledRuleIds) null else {
                    val maximum = if (rule.confidence == EvidenceClass.VERIFIED) EvidenceClass.PROBABLE else rule.confidence
                    id.copy(confidence = EvidenceClass.entries[maxOf(id.confidence.ordinal, maximum.ordinal)], hardwareValidated = false,
                        evidence = listOf("Restored historical identification; original payload was not retained for re-verification.",
                            "Confidence capped to the currently enabled rule policy.", "Hardware validation has not been performed by Vox Guardian."))
                }
            }
            val restored = saved.copy(connected = false, trusted = false, identification = identification, signals = saved.signals.takeLast(60))
            inventory[restored.key] = restored.copy(trusted = config.whitelist.any { trustMatches(it, restored, saved.lastSeen, null, null) && !it.watchlisted })
        }
    }

    /** Only original fresh location fixes are restored. No synthetic detections, network baselines or cooldowns. */
    @Synchronized fun restoreHistory(observations: List<GuardianObservation>) {
        observations.takeLast(8192).sortedBy { it.timestamp }.forEach { obs ->
            if (obs.source !in setOf(ObservationSource.BLE, ObservationSource.BLUETOOTH_CLASSIC, ObservationSource.WIFI)) return@forEach
            val address = obs.identityKey ?: obs.address ?: return@forEach
            val key = obs.identityKey ?: (if (obs.source == ObservationSource.WIFI) "wifi:" else "bt:") + address
            val history = sightings.getOrPut(key) { mutableListOf() }
            if (history.lastOrNull()?.let { obs.timestamp - it.time >= 120_000L } != false) {
                history += Sighting(obs.timestamp, obs.location?.takeIf { it.usable(obs.timestamp) }, null)
                while (history.size > 96) history.removeAt(0)
            }
        }
        while (sightings.size > 2048) sightings.remove(sightings.keys.first())
    }

    @Synchronized fun restoreEventHistory(events: List<ThreatEvent>) {
        events.takeLast(4096).forEach { event ->
            val key = "${event.module}:${event.scopeKey ?: event.deviceKey ?: "network"}"
            if (event.timestamp >= (cooldowns[key]?.first ?: 0L)) cooldowns[key] = event.timestamp to event.severity
        }
    }

    @Synchronized fun expireBefore(cutoff: Long) {
        val expiredKeys = inventory.filterValues { it.lastSeen < cutoff }.keys
        expiredKeys.forEach { inventory.remove(it); sightings.remove(it); reconnects.remove(it) }
        sightings.values.forEach { it.removeAll { sighting -> sighting.time < cutoff } }
        sightings.entries.removeAll { it.value.isEmpty() }
        dedup.entries.removeAll { it.value < cutoff }
        cooldowns.entries.removeAll { it.value.first < cutoff }
    }
    @Synchronized fun devices(): List<DeviceRecord> = inventory.values.sortedByDescending { it.lastSeen }
    @Synchronized fun clear() {
        inventory.clear(); sightings.clear(); cooldowns.clear(); reconnects.clear(); dedup.clear(); burst.clear()
        previousNetwork = null; currentLocation = null; currentLocationId = null; currentNetwork = null
    }

    @Synchronized fun consume(observation: GuardianObservation, config: GuardianConfig = GuardianConfig()): AnalysisResult {
        if (observation.timestamp < 0 || observation.timestamp == Long.MAX_VALUE) return AnalysisResult(accepted = false)
        val obs = observation.copy(
            name = observation.name?.take(160),
            rssi = observation.rssi?.takeIf { it in -127..20 },
            serviceUuids = observation.serviceUuids.take(128).toSet(),
            manufacturerData = observation.manufacturerData.entries.take(32).associate { it.key to it.value.take(512).toByteArray() },
            serviceData = observation.serviceData.entries.take(128).associate { it.key to it.value.take(512).toByteArray() }
        )
        val now = obs.timestamp
        prune(now)
        obs.location?.takeIf { it.usable(now) }?.let { currentLocation = it }
        if (obs.network != null && obs.source in setOf(ObservationSource.NETWORK, ObservationSource.WIFI_EVENT)) {
            currentNetwork = obs.network
        }
        val location = obs.location?.takeIf { it.usable(now) } ?: currentLocation?.takeIf { it.usable(now) }
        currentLocationId = findLocation(location, config)
        if (isDuplicate(obs)) return AnalysisResult(accepted = false)
        val candidates = mutableListOf<ThreatEvent>()
        var device: DeviceRecord? = null
        val isRadio = obs.source in setOf(ObservationSource.BLE, ObservationSource.BLUETOOTH_CLASSIC, ObservationSource.WIFI)
        if (isRadio && (obs.identityKey != null || obs.address != null)) {
            val key = obs.identityKey ?: (if (obs.source == ObservationSource.WIFI) "wifi:" else "bt:") + obs.address
            val old = inventory[key]
            val hasWifiEvidence = obs.source == ObservationSource.WIFI && !obs.name.isNullOrBlank() && !obs.attributes["capabilities"].isNullOrBlank()
            val structuralEvidence = hasWifiEvidence || obs.manufacturerData.isNotEmpty() || obs.serviceUuids.isNotEmpty() || obs.serviceData.isNotEmpty()
            // A Wi-Fi scan must supply its composite evidence again; hidden/partial results cannot inherit trust.
            val fingerprint = if (obs.source != ObservationSource.WIFI && !structuralEvidence && old != null) old.fingerprint else fingerprint(obs)
            val identification = signatures.classify(obs, config.disabledRuleIds) ?: old?.identification?.takeIf { previous ->
                !structuralEvidence && previous.ruleId !in config.disabledRuleIds && signatures.rules.any { rule ->
                    rule.id == previous.ruleId && rule.enabled && rule.namePrefix == null && rule.excludeNamePrefixes.none { prefix -> obs.name?.startsWith(prefix, true) == true }
                }
            }
            val history = sightings.getOrPut(key) { mutableListOf() }
            val last = history.lastOrNull()
            // Independent sightings need time separation; one advertisement burst cannot create following evidence.
            if (last == null || now - last.time >= 120_000L) {
                history += Sighting(now, location, currentLocationId)
                while (history.size > 96) history.removeAt(0)
            }
            val bonded = if (obs.event == "disconnected") old?.bonded ?: obs.bonded else obs.bonded
            val record = DeviceRecord(
                key, obs.address, obs.name ?: old?.name, obs.source, fingerprint, bonded,
                when (obs.event?.lowercase(Locale.ROOT)) { "connected" -> true; "disconnected" -> false; else -> old?.connected == true || obs.connected },
                old?.firstSeen ?: now, max(old?.lastSeen ?: now, now), (old?.sightings ?: 0) + 1,
                obs.rssi ?: old?.rssi,
                obs.rssi?.let { if (old?.smoothedRssi != null) old.smoothedRssi!! * .7f + it * .3f else it.toFloat() } ?: old?.smoothedRssi,
                (old?.signals.orEmpty() + listOfNotNull(obs.rssi?.let { SignalSample(now, it) })).takeLast(60),
                identification, currentLocationId,
                false, config.whitelist.any { it.watchlisted && it.deviceKey == key && (it.expiresAt == null || it.expiresAt!! > now) }
            )
            device = record.copy(trusted = config.whitelist.any { trustMatches(it, record, now, currentLocationId, null) && !it.watchlisted })
            inventory[key] = device
            if (inventory.size > 2048) {
                val oldest = inventory.keys.first(); inventory.remove(oldest); sightings.remove(oldest); reconnects.remove(oldest)
            }
            if (identification != null) {
                val module = when (identification.category) {
                    "tracker" -> ModuleId.TRACKERS
                    "wearable", "recording" -> ModuleId.WEARABLES
                    "hardware" -> ModuleId.HARDWARE
                    "drone" -> ModuleId.DRONE
                    else -> null
                }
                module?.let {
                    candidates += event(obs, it, "${identification.label} nearby", "A matching advertisement was observed. Nearby presence is not evidence of malicious behavior or active recording.", identification.evidence,
                        Severity.INFO, key, ConfidenceScores(identity = identification.confidence, capability = EvidenceClass.POSSIBLE))
                }
            }
            if (obs.source in setOf(ObservationSource.BLE, ObservationSource.BLUETOOTH_CLASSIC)) {
                analyzeBluetooth(obs, device, old, config, candidates)
                analyzeFollowing(obs, device, history, config, ModuleId.FOLLOWING, candidates)
                val trustedSightings = history.filter { it.locationId != null && it.locationId == currentLocationId }
                val placeId = currentLocationId
                if (placeId != null && trustedSightings.size >= 4 && now - trustedSightings.first().time >= 1_800_000L && !device.bonded) {
                    // Learn the baseline BEFORE classifying: this sighting is itself evidence.
                    baseline.observe(placeId, key, now)
                    val arrival = baseline.isNewArrival(placeId, key)
                    val unknown = baseline.isUnknown(placeId, key)
                    val baselineEvidence = baseline.summarizeForEvidence(placeId, key)
                    val classification = when {
                        unknown -> "Baseline cannot classify yet"
                        arrival -> "New arrival at this place"
                        else -> "Recurring presence here (familiarity is not trust)"
                    }
                    candidates += event(obs, ModuleId.STATIONARY, "Persistent unfamiliar device at trusted place",
                        "An untrusted device has appeared repeatedly here. " +
                        "Classification uses a learned day-level baseline; it never grants trust or proves surveillance intent.",
                        baselineEvidence + listOf("At least 30 minutes at this configured place",
                        "Classification: $classification"), Severity.LOW, key,
                        ConfidenceScores(behavior = EvidenceClass.POSSIBLE))
                }
            } else if (obs.source == ObservationSource.WIFI) {
                analyzeFollowing(obs, device, history, config, ModuleId.WIFI_FOLLOWING, candidates)
            }
            if (obs.source == ObservationSource.BLE) {
                val minute = now / 60_000L
                val addresses = burst.getOrPut(minute) { mutableSetOf() }
                addresses += key
                if (addresses.size == 150) candidates += event(obs, ModuleId.FLOODING, "Unusually broad BLE observation burst",
                    "At least 150 distinct observed identities appeared in a minute. Crowded spaces and address randomization can explain this.",
                    listOf("Observed identities are not necessarily distinct physical devices", "No attack attribution"), Severity.LOW, null, ConfidenceScores(behavior = EvidenceClass.POSSIBLE))
                val remote = obs.serviceData.entries.firstOrNull { it.key.equals(SignatureDatabase.uuid("fffa"), true) }?.value?.let(RemoteIdParser::parseServiceData).orEmpty()
                if (remote.isNotEmpty()) candidates += event(obs, ModuleId.DRONE, "Drone Remote ID broadcast",
                    "A structurally valid Basic ID message was received. Broadcast identity is unauthenticated and may be spoofed.",
                    listOf("${remote.size} supported Basic ID message(s)", "Protocol version ${remote.first().protocolVersion}", "Nearby radio reception does not prove aircraft proximity or location"),
                    Severity.INFO, key, ConfidenceScores(identity = EvidenceClass.POSSIBLE, reliability = EvidenceClass.PROBABLE))
            }
        }
        if (obs.network != null && obs.source in setOf(ObservationSource.NETWORK, ObservationSource.WIFI_EVENT)) analyzeNetwork(obs, config, candidates)
        analyzeSystem(obs, candidates)
        val accepted = candidates.filter { candidate ->
            if (!config.enabled(candidate.module)) return@filter false
            if (!candidate.module.authenticityCheck && device != null && config.whitelist.any { trustMatches(it, device, now, currentLocationId, candidate.module) && !it.watchlisted }) return@filter false
            val cooldownKey = "${candidate.module}:${candidate.scopeKey ?: candidate.deviceKey ?: obs.event ?: "network"}"
            val previous = cooldowns[cooldownKey]
            if (previous != null && now - previous.first in 0 until config.scan.eventCooldownSeconds.coerceIn(15, 86400) * 1000L && candidate.severity.ordinal <= previous.second.ordinal) return@filter false
            cooldowns[cooldownKey] = now to candidate.severity
            true
        }.map { candidate ->
            val action = config.action(candidate.module)
            if (action == ResponseAction.DISCONNECT) candidate.copy(action = ResponseAction.ASK,
                explanation = candidate.explanation + " Automatic disconnect is unavailable through this provider; inspect the already established connection in system settings.")
            else candidate.copy(action = action)
        }
        return AnalysisResult(device, accepted)
    }

    private fun analyzeBluetooth(obs: GuardianObservation, record: DeviceRecord, old: DeviceRecord?, config: GuardianConfig, out: MutableList<ThreatEvent>) {
        val event = obs.event?.lowercase(Locale.ROOT)
        val trusted = config.whitelist.filter { !it.watchlisted && it.deviceKey == record.key && (it.expiresAt == null || it.expiresAt!! > obs.timestamp) }
        if (event in setOf("key_missing", "bond_lost") || (obs.connected && trusted.any { it.bonded } && !obs.bonded)) {
            out += event(obs, ModuleId.BLUETOOTH_IDENTITY, "Bluetooth authentication evidence changed",
                "Android reported missing bond/key evidence or a previously bonded trusted identity connected without a bond. A name match cannot establish authenticity.",
                listOf("Observed event: ${event ?: "unbonded_connection"}", "Connection may already have occurred", "Cryptographic bond evidence takes precedence over names"), Severity.HIGH, record.key,
                ConfidenceScores(authenticity = EvidenceClass.PROBABLE, reliability = EvidenceClass.PROBABLE))
        } else if (obs.connected && trusted.any { it.fingerprint != record.fingerprint } &&
            (obs.manufacturerData.isNotEmpty() || obs.serviceUuids.isNotEmpty() || obs.serviceData.isNotEmpty())) {
            out += event(obs, ModuleId.BLUETOOTH_IDENTITY, "Trusted Bluetooth capabilities changed",
                "The current advertised capabilities differ from the user-confirmed trusted profile. Firmware changes can explain this; spoofable advertisements do not prove impersonation.",
                listOf("Stored composite profile differs", "Bond status: ${if (obs.bonded) "bonded" else "not bonded"}", "No encryption key material is read"), Severity.MEDIUM, record.key,
                ConfidenceScores(authenticity = EvidenceClass.POSSIBLE))
        }
        if (event == "pairing_request") out += event(obs, ModuleId.PAIRING, "Bluetooth pairing request observed",
            "A visible pairing request occurred. Only accept a pairing you initiated.", listOf("Android pairing-request broadcast", "The app cannot reliably block pairing before it occurs"), Severity.MEDIUM, record.key)
        if (event == "connected") {
            val times = reconnects.getOrPut(record.key) { mutableListOf() }
            times.removeAll { obs.timestamp - it > 300_000L }; times += obs.timestamp
            if (times.size >= 5) out += event(obs, ModuleId.RECONNECT, "Repeated Bluetooth connection events",
                "Several connection events occurred in five minutes. Interference or normal accessory behavior can cause reconnects.", listOf("${times.size} connection events in five minutes"), Severity.LOW, record.key)
        }
        if (obs.connected && obs.serviceUuids.any { it.equals(SignatureDatabase.uuid("1812"), true) } && !obs.bonded) {
            out += event(obs, ModuleId.HID, "Untrusted Bluetooth input-capable connection",
                "A connected device advertises the HID service. Verify any keyboard or mouse connection in Android settings.", listOf("HID service 0x1812", "No confirmed trusted bonded profile"), Severity.MEDIUM, record.key)
        }
    }

    private fun analyzeFollowing(obs: GuardianObservation, device: DeviceRecord, history: List<Sighting>, config: GuardianConfig, module: ModuleId, out: MutableList<ThreatEvent>) {
        if (device.bonded) return
        val relevant = history.filter { obs.timestamp - it.time in 0..86_400_000L }
        if (relevant.size < config.scan.minimumFollowingSightings.coerceIn(4, 50)) return
        if (relevant.last().time - relevant.first().time < config.scan.minimumFollowingMinutes.coerceIn(15, 1440) * 60_000L) return
        val locations = mutableListOf<LocationFix>()
        for (sighting in relevant) {
            val fix = sighting.location ?: continue
            // Each saved fix was fresh at observation time, not retroactively refreshed.
            if (!fix.usable(sighting.time)) continue
            if (locations.all { distanceMeters(it, fix) > config.scan.minimumLocationSeparationMeters.coerceIn(100, 5000) + it.accuracyMeters + fix.accuracyMeters }) locations += fix
        }
        if (locations.size < 3) return
        out += event(obs, module, if (module == ModuleId.WIFI_FOLLOWING) "Access point repeatedly encountered across locations" else "Device repeatedly encountered across locations",
            "An unfamiliar observed identity accompanied several separated locations over time. Shared transport, crowded places or reused identifiers can explain this; malicious intent is unproven. Rotated addresses are not silently merged.",
            listOf("${relevant.size} sightings separated by at least two minutes", "${locations.size} geographically separated accurate fixes", "At least ${config.scan.minimumFollowingMinutes.coerceIn(15, 1440)} minutes elapsed", "RSSI is a signal trend, not a precise distance"),
            Severity.MEDIUM, device.key, ConfidenceScores(identity = EvidenceClass.POSSIBLE, behavior = EvidenceClass.POSSIBLE, reliability = EvidenceClass.PROBABLE))
    }

    private fun analyzeNetwork(obs: GuardianObservation, config: GuardianConfig, out: MutableList<ThreatEvent>) {
        val current = obs.network ?: return
        val old = previousNetwork
        val profile = config.networks.firstOrNull { current.ssid != null && it.ssid == current.ssid }
        if (current.connected && current.transport.equals("Wi-Fi", true) && profile != null) {
            if (current.bssid != null && profile.approvedBssids.isNotEmpty() && profile.approvedBssids.none { it.equals(current.bssid, true) }) {
                out += event(obs, ModuleId.WIFI_IDENTITY, "Unapproved access point for trusted SSID",
                    "This connection uses a BSSID outside the explicitly approved mesh/access-point list. Verify it before adding it; an SSID alone is not proof of identity.",
                    listOf("SSID matches a user-confirmed network", "Connected BSSID is not approved", "Mesh expansions and router replacement may be legitimate"), Severity.MEDIUM, null,
                    ConfidenceScores(authenticity = EvidenceClass.POSSIBLE, reliability = EvidenceClass.PROBABLE))
            }
            if (current.security != NetworkSecurity.UNKNOWN && profile.allowedSecurity.isNotEmpty() && current.security !in profile.allowedSecurity) {
                val downgrade = profile.allowedSecurity.all { securityRank(current.security) < securityRank(it) }
                out += event(obs, ModuleId.WIFI_DOWNGRADE, if (downgrade) "Trusted Wi-Fi security downgraded" else "Trusted Wi-Fi authentication changed",
                    "The connection security differs from the user's approved methods. Transition-mode networks should explicitly approve both WPA2 and WPA3 when intended.",
                    listOf("Observed method: ${current.security}", "Approved methods: ${profile.allowedSecurity.joinToString()}", "Available API data cannot validate enterprise certificates"),
                    if (downgrade) Severity.HIGH else Severity.MEDIUM, null, ConfidenceScores(authenticity = EvidenceClass.PROBABLE, reliability = EvidenceClass.PROBABLE))
            }
            if (profile.gatewayMac != null && current.gatewayMac != null && !profile.gatewayMac.equals(current.gatewayMac, true)) {
                out += event(obs, ModuleId.GATEWAY, "Trusted gateway identity changed",
                    "The available gateway MAC differs from the confirmed profile. Router replacement or a failover may be legitimate; this is not proof of ARP spoofing.",
                    listOf("Gateway identity mismatch from available neighbor evidence"), Severity.MEDIUM, null, ConfidenceScores(authenticity = EvidenceClass.POSSIBLE))
            }
        }
        if (old != null) {
            val sameNetwork = old.connected && current.connected && old.ssid != null && old.ssid == current.ssid
            val changes = buildList {
                if (sameNetwork && old.dns.isNotEmpty() && current.dns.isNotEmpty() && old.dns != current.dns) add("DNS server set changed")
                if (sameNetwork && old.proxy != current.proxy) add("Network proxy configuration changed")
                if (old.privateDnsActive != null && current.privateDnsActive != null && old.privateDnsActive != current.privateDnsActive) add("Private DNS availability changed")
            }
            if (changes.isNotEmpty()) out += event(obs, ModuleId.DNS_PROXY, "DNS or proxy configuration changed",
                "Observed network configuration changed. VPN software, DHCP renewal and network administration can cause legitimate changes; no DNS hijacking is proven.", changes, Severity.LOW, null,
                ConfidenceScores(authenticity = EvidenceClass.POSSIBLE, reliability = EvidenceClass.PROBABLE))
            if (old.vpnActive != null && current.vpnActive != null && old.vpnActive != current.vpnActive) {
                out += event(obs, ModuleId.VPN, if (current.vpnActive == true) "VPN became active" else "VPN disconnected",
                    "Android's visible VPN transport state changed. This app does not occupy or control the VPN slot and cannot cryptographically establish a VPN provider identity.",
                    listOf("Visible VPN state: ${if (current.vpnActive == true) "active" else "inactive"}"), if (current.vpnActive == true) Severity.INFO else Severity.MEDIUM, null,
                    ConfidenceScores(reliability = EvidenceClass.PROBABLE))
            }
            if (sameNetwork && old.gateway != null && current.gateway != null && old.gateway != current.gateway) out += event(obs, ModuleId.GATEWAY, "Network gateway changed",
                "The visible default gateway changed on the same SSID. Roaming and DHCP changes can be legitimate; rogue DHCP or router advertisements are not proven.",
                listOf("Default route gateway changed"), Severity.LOW, null)
        }
        if (current.connected && (current.security == NetworkSecurity.OPEN || current.security == NetworkSecurity.WEP || current.captivePortal == true)) {
            out += event(obs, ModuleId.CAPTIVE_OPEN, if (current.captivePortal == true) "Captive portal reported" else "Weak or open Wi-Fi connection",
                "The connected network has a captive portal or weak/no link encryption. Application-level HTTPS may still protect individual connections.",
                listOf("Security: ${current.security}", "Captive portal: ${current.captivePortal ?: "unavailable"}"), Severity.LOW, null,
                ConfidenceScores(reliability = EvidenceClass.PROBABLE))
        }
        // Preserve previously known VPN/DNS values when a partial transport-specific event has no evidence.
        previousNetwork = current.copy(vpnActive = current.vpnActive ?: old?.vpnActive, privateDnsActive = current.privateDnsActive ?: old?.privateDnsActive)
    }

    private fun analyzeSystem(obs: GuardianObservation, out: MutableList<ThreatEvent>) {
        when (obs.event?.lowercase(Locale.ROOT)) {
            "adapter_state", "discoverability" -> out += event(obs, ModuleId.BLUETOOTH_STATE, "Bluetooth system state changed", "Android reported a Bluetooth power or discoverability change. Verify that it matches your intended action.", listOf(obs.attributes["state"] ?: "State change event"), Severity.INFO, null)
            "usb_attached" -> out += event(obs, ModuleId.USB, "USB device attached", "Android reported a USB device attachment. Verify unfamiliar data or input hardware.", listOf(obs.attributes["class"]?.let { "USB class: $it" } ?: "USB host attachment event"), Severity.LOW, null)
            "debugging_changed" -> out += event(obs, ModuleId.DEBUGGING, "Debugging state changed", "A supported settings observer or validated privileged provider reported a debugging-state change. The app does not enable debugging.", listOf(obs.attributes["state"] ?: "Readable system setting changed"), Severity.LOW, null)
            "certificate_changed" -> out += event(obs, ModuleId.CERTIFICATES, "Accessible trust store changed", "Android reported or an accessible trust-store comparison found a certificate change. Work-profile and inaccessible stores may not be covered.", listOf("Trust-store change event; no certificate contents exported"), Severity.MEDIUM, null)
        }
    }

    private fun event(obs: GuardianObservation, module: ModuleId, title: String, explanation: String, evidence: List<String>, severity: Severity,
                      key: String?, confidence: ConfidenceScores = ConfidenceScores(behavior = EvidenceClass.POSSIBLE, reliability = EvidenceClass.PROBABLE)) =
        ThreatEvent(timestamp = obs.timestamp, module = module, title = title, explanation = explanation, evidence = evidence,
            confidence = confidence, severity = severity, deviceKey = key, connected = obs.connected || obs.network?.connected == true,
            scopeKey = key ?: obs.network?.let { digest("${it.ssid}|${it.bssid}|${it.transport}") } ?: obs.event)

    private fun findLocation(fix: LocationFix?, config: GuardianConfig): String? {
        val network = currentNetwork
        val wifiConfirmed = network != null && network.connected && network.transport.equals("Wi-Fi", true) && network.security != NetworkSecurity.UNKNOWN &&
            config.networks.any { profile -> profile.ssid == network.ssid && network.bssid != null &&
                profile.approvedBssids.any { approved -> approved.equals(network.bssid, true) } && network.security in profile.allowedSecurity &&
                (profile.gateway == null || profile.gateway == network.gateway) &&
                (profile.gatewayMac == null || (network.gatewayMac != null && profile.gatewayMac.equals(network.gatewayMac, true)))
            }
        return config.locations.firstOrNull { place ->
            (wifiConfirmed && network?.ssid in place.networkSsids) || (fix != null && place.latitude != null && place.longitude != null &&
                distanceMeters(fix, LocationFix(place.latitude!!, place.longitude!!, 0f, fix.timestamp)) + fix.accuracyMeters <= place.radiusMeters.coerceIn(25, 10000))
        }?.id
    }

    private fun trustMatches(trust: TrustEntry, device: DeviceRecord, now: Long, locationId: String?, module: ModuleId?): Boolean =
        trust.deviceKey == device.key && trust.fingerprint.isNotBlank() && trust.fingerprint == device.fingerprint &&
            (!trust.bonded || device.bonded) && (trust.expiresAt == null || trust.expiresAt!! > now) &&
            (trust.locationId == null || trust.locationId == locationId) && (module == null || trust.modules.isEmpty() || module in trust.modules)

    private fun fingerprint(obs: GuardianObservation): String {
        if (obs.source == ObservationSource.WIFI) {
            val ssid = obs.name?.takeIf { it.isNotBlank() } ?: return ""
            val capabilities = obs.attributes["capabilities"]?.trim()?.uppercase(Locale.ROOT)?.take(200)
                ?.takeIf { it.isNotBlank() } ?: return ""
            // Spoofable scan profile, checked only alongside the exact local identity key and explicit trust.
            // SSIDs remain case-sensitive; signal strength and channel are not identity evidence.
            return digest("WIFI\u0000${ssid.length}\u0000$ssid\u0000$capabilities")
        }
        if (obs.manufacturerData.isEmpty() && obs.serviceUuids.isEmpty() && obs.serviceData.isEmpty()) return if (obs.bonded) digest("bonded-identity") else ""
        // Structural hints only. Never used alone to merge identities or authenticate a device.
        val content = listOf(obs.source.takeUnless { it == ObservationSource.BLUETOOTH_CLASSIC }?.name ?: "BLE",
            obs.manufacturerData.keys.sorted().joinToString(), (obs.serviceUuids + obs.serviceData.keys).map { it.lowercase() }.sorted().distinct().joinToString(),
            obs.attributes["protocolId"].orEmpty()).joinToString("|")
        return digest(content)
    }

    private fun isDuplicate(obs: GuardianObservation): Boolean {
        val content = buildString {
            append(obs.source); append(obs.identityKey ?: obs.address); append(obs.event); append(obs.connected); append(obs.bonded)
            append(obs.network); append(obs.name); append(obs.serviceUuids.sorted()); append(obs.attributes.toSortedMap())
            obs.manufacturerData.toSortedMap().forEach { (k, v) -> append(k); append(v.contentToString()) }
            obs.serviceData.toSortedMap().forEach { (k, v) -> append(k); append(v.contentToString()) }
        }
        val key = digest(content)
        val previous = dedup[key]
        if (previous != null && obs.timestamp - previous in 0..1_999L) return true
        dedup[key] = obs.timestamp
        if (dedup.size > 1024) dedup.remove(dedup.keys.first())
        return false
    }

    private fun prune(now: Long) {
        cooldowns.entries.removeAll { now - it.value.first > 86_400_000L }
        if (cooldowns.size > 4096) cooldowns.remove(cooldowns.keys.first())
        sightings.values.forEach { list -> list.removeAll { now - it.time > 86_400_000L } }
        reconnects.values.forEach { list -> list.removeAll { now - it > 300_000L } }
        burst.keys.removeAll { it < now / 60_000L - 1 }
    }

    companion object {
        fun digest(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
        fun distanceMeters(a: LocationFix, b: LocationFix): Double {
            val p1 = Math.toRadians(a.latitude); val p2 = Math.toRadians(b.latitude)
            val dLat = p2 - p1; val dLon = Math.toRadians(b.longitude - a.longitude)
            val q = sin(dLat / 2).pow(2) + cos(p1) * cos(p2) * sin(dLon / 2).pow(2)
            return 6_371_000 * 2 * atan2(sqrt(q.coerceIn(0.0, 1.0)), sqrt((1 - q).coerceIn(0.0, 1.0)))
        }
        fun securityRank(security: NetworkSecurity) = when (security) {
            NetworkSecurity.OPEN -> 0
            NetworkSecurity.WEP -> 1
            NetworkSecurity.WPA1 -> 2
            NetworkSecurity.WPA2, NetworkSecurity.ENHANCED_OPEN -> 3
            NetworkSecurity.WPA3, NetworkSecurity.ENTERPRISE -> 4
            NetworkSecurity.UNKNOWN -> -1
        }
    }
}

/** Computes targets only. Android may defer actual callbacks; no alarms or scans originate here. */
object AdaptiveScanScheduler {
    fun decide(policy: ScanPolicy, movement: Movement = Movement.UNKNOWN, trustedLocation: TrustedLocation? = null,
               now: Long = System.currentTimeMillis(), suspiciousUntil: Long = 0, sweepUntil: Long = 0): ScanDecision {
        val interval: Int
        val reason: String
        when {
            sweepUntil > now -> { interval = 15; reason = "User-initiated security sweep" }
            suspiciousUntil > now -> { interval = policy.suspiciousIntervalSeconds; reason = "Temporary suspicious-observation boost" }
            trustedLocation != null -> { interval = trustedLocation.intervalSeconds; reason = "Trusted place: ${trustedLocation.label}" }
            movement == Movement.WALKING -> { interval = policy.walkingIntervalSeconds; reason = "Walking" }
            movement == Movement.DRIVING -> { interval = policy.drivingIntervalSeconds; reason = "Driving" }
            movement == Movement.STATIONARY -> { interval = policy.stationaryIntervalSeconds; reason = "Stationary" }
            else -> { interval = policy.unfamiliarIntervalSeconds; reason = "Unfamiliar or unavailable location" }
        }
        val bounded = interval.coerceIn(15, 86400)
        return ScanDecision(bounded, policy.scanWindowSeconds.coerceIn(3, minOf(60, bounded - 1)), reason)
    }
}






