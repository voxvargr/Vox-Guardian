package com.voxguardian.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.voxguardian.core.model.*
import java.util.UUID

@Composable
internal fun SettingsScreen(state: GuardianState, repository: GuardianRepository, onPermissions: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit, onErase: () -> Unit) {
    val scan = state.stored.config.scan
    fun scanEdit(transform: (ScanPolicy) -> ScanPolicy) = repository.edit { it.copy(config = it.config.copy(scan = transform(it.config.scan))) }
    ScreenColumn {
        PageTitle("Settings", "Every setting stays on this device.")
        InfoCard("Appearance") { ChoiceRow(listOf("System", "Light", "Dark").map { it to it }, state.stored.theme) { theme -> repository.edit { it.copy(theme = theme) } } }
        InfoCard("Monitoring") {
            ToggleSetting("Resume after reboot", "Resume requested monitoring where Android permits.", state.stored.resumeAfterReboot) { enabled -> repository.edit { it.copy(resumeAfterReboot = enabled) } }
            Text("Quick Settings tile", style = MaterialTheme.typography.titleSmall)
            ChoiceRow(listOf("Toggle", "Sweep", "Dashboard").map { it to it }, state.stored.tileAction) { action -> repository.edit { it.copy(tileAction = action) } }
            TextButton(onClick = onPermissions) { Text("Review monitoring permissions") }
        }
        InfoCard("Scanning and battery") {
            Text("Intervals are scheduling targets. Android may delay execution.", style = MaterialTheme.typography.bodySmall)
            NumberSetting("Unfamiliar place interval", scan.unfamiliarIntervalSeconds, "seconds", 15..86400) { v -> scanEdit { it.copy(unfamiliarIntervalSeconds = v) } }
            NumberSetting("Walking interval", scan.walkingIntervalSeconds, "seconds", 15..86400) { v -> scanEdit { it.copy(walkingIntervalSeconds = v) } }
            NumberSetting("Driving interval", scan.drivingIntervalSeconds, "seconds", 15..86400) { v -> scanEdit { it.copy(drivingIntervalSeconds = v) } }
            NumberSetting("Stationary interval", scan.stationaryIntervalSeconds, "seconds", 15..86400) { v -> scanEdit { it.copy(stationaryIntervalSeconds = v) } }
            NumberSetting("Suspicious activity interval", scan.suspiciousIntervalSeconds, "seconds", 15..3600) { v -> scanEdit { it.copy(suspiciousIntervalSeconds = v) } }
            NumberSetting("Increased scan timeout", scan.suspiciousTimeoutSeconds, "seconds", 15..3600) { v -> scanEdit { it.copy(suspiciousTimeoutSeconds = v) } }
            NumberSetting("Supplemental scan window", scan.scanWindowSeconds, "seconds", 3..60) { v -> scanEdit { it.copy(scanWindowSeconds = v) } }
            NumberSetting("Security sweep duration", scan.sweepDurationSeconds, "seconds", 15..600) { v -> scanEdit { it.copy(sweepDurationSeconds = v) } }
        }
        InfoCard("Detection thresholds") {
            NumberSetting("Following minimum duration", scan.minimumFollowingMinutes, "minutes", 10..1440) { v -> scanEdit { it.copy(minimumFollowingMinutes = v) } }
            NumberSetting("Independent sightings", scan.minimumFollowingSightings, "sightings", 3..100) { v -> scanEdit { it.copy(minimumFollowingSightings = v) } }
            NumberSetting("Location separation", scan.minimumLocationSeparationMeters, "meters", 100..10000) { v -> scanEdit { it.copy(minimumLocationSeparationMeters = v) } }
            NumberSetting("Alert cooldown", scan.eventCooldownSeconds, "seconds", 60..86400) { v -> scanEdit { it.copy(eventCooldownSeconds = v) } }
        }
        InfoCard("Privacy and storage") {
            ToggleSetting("Retain location history", "Off by default. Live passive context may support enabled detectors.", state.stored.locationHistory) { enabled -> repository.edit { it.copy(locationHistory = enabled) } }
            NumberSetting("Routine observations", state.stored.observationRetentionDays, "days", 1..90) { v -> repository.edit { it.copy(observationRetentionDays = v) } }
            NumberSetting("Security events", state.stored.eventRetentionDays, "days", 1..365) { v -> repository.edit { it.copy(eventRetentionDays = v) } }
            Text("Saved evidence remains until removed. Sensitive history uses Android Keystore encryption and is excluded from Android backups.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onBackup) { Text("Create encrypted backup") }; TextButton(onClick = onRestore) { Text("Restore encrypted backup") }
            TextButton(onClick = onErase) { Text("Delete all local data", color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun DeviceDialog(device: DeviceRecord, state: GuardianState, onDismiss: () -> Unit, onTrust: () -> Unit, onUntrust: () -> Unit, onFind: (Boolean) -> Unit, onStopFind: () -> Unit, onSound: () -> Unit) {
    var finding by remember(device.key) { mutableStateOf(false) }; var audible by remember(device.key) { mutableStateOf(false) }
    DisposableEffect(device.key) { onDispose { onStopFind() } }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(device.name ?: device.identification?.label ?: "Observed device") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Detail("Classification", device.identification?.label ?: "Unknown"); Detail("Identity confidence", device.identification?.confidence?.name ?: "Unknown")
            Detail("Last connection report", if (device.connected) "Connected at last report" else "No connection reported"); Detail("Bond", if (device.bonded) "Paired identity reported by Android" else "Not bonded")
            Detail("First observed", timestamp(device.firstSeen)); Detail("Last observed", timestamp(device.lastSeen)); Detail("Independent sightings", device.sightings.toString()); Detail("Local reference", device.key.take(12))
            Detail("Signal", device.rssi?.let { "$it dBm · smoothed ${device.smoothedRssi?.toInt() ?: it} dBm" } ?: "Unavailable")
            SignalGraph(device.signals)
            Text("Signal strength varies with walls, orientation and radio power. It is not a precise distance.", style = MaterialTheme.typography.bodySmall)
            device.identification?.evidence?.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            if (device.source == ObservationSource.BLE || device.source == ObservationSource.BLUETOOTH_CLASSIC) {
                ToggleSetting("Audible proximity feedback", "Optional tones while finding this device.", audible) { audible = it; if (finding) onFind(it) }
                OutlinedButton(onClick = { finding = !finding; if (finding) onFind(audible) else onStopFind() }) { Text(if (finding) "Stop proximity finding" else "Start proximity finding") }
                if (device.identification?.category == "tracker") OutlinedButton(onClick = onSound) { Text("Try supported tracker sound") }
                Text("Tracker sound requires supported firmware and sends a user-initiated command. It is experimental.", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = onTrust) { Text("Trust, ignore or watchlist") }
            if (state.stored.config.whitelist.any { it.deviceKey == device.key }) TextButton(onClick = onUntrust) { Text("Remove device exceptions") }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

@Composable
internal fun EventDialog(event: ThreatEvent, state: GuardianState, onDismiss: () -> Unit, onSave: () -> Unit, onIgnore: () -> Unit, onDevice: () -> Unit, onTempIgnore: () -> Unit) {
    val hasDevice = state.devices.any { it.key == event.deviceKey }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(event.title) }, text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(event.explanation); Text(timestamp(event.timestamp), style = MaterialTheme.typography.labelSmall)
        Detail("Identity", event.confidence.identity.name); Detail("Capability", event.confidence.capability.name); Detail("Behavior", event.confidence.behavior.name); Detail("Authenticity", event.confidence.authenticity.name); Detail("Reliability", event.confidence.reliability.name)
        if (event.connected) Text("The connection has already occurred. Android may not allow this app to disconnect it.", style = MaterialTheme.typography.bodySmall)
        event.evidence.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        TextButton(onClick = onSave) { Text(if (event.saved) "Remove saved status" else "Save evidence beyond retention") }
        if (hasDevice) { TextButton(onClick = onDevice) { Text("Inspect device and find nearby") }; if (state.devices.any { it.key == event.deviceKey && it.fingerprint.isNotBlank() }) TextButton(onClick = onTempIgnore) { Text("Temporarily ignore device · 1 hour") } }
        TextButton(onClick = onIgnore) { Text("Ignore this event") }
    } }, confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } })
}

@Composable
internal fun TrustDialog(device: DeviceRecord, state: GuardianState, onDismiss: () -> Unit, onSave: (String, Int?, String?, Boolean, Set<ModuleId>) -> Unit) {
    var label by remember { mutableStateOf(device.name ?: device.identification?.label ?: "My device") }; var duration by remember { mutableStateOf("Until removed") }
    var location by remember { mutableStateOf<String?>(null) }; var watch by remember { mutableStateOf(false) }; var modules by remember { mutableStateOf(emptySet<ModuleId>()) }; var advanced by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Device trust and watchlist") }, text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(label, { label = it.take(100) }, label = { Text("Your device label") }, singleLine = true)
        ChoiceRow(listOf("1 hour", "1 day", "Until removed").map { it to it }, duration) { duration = it }
        Text("Location scope", style = MaterialTheme.typography.titleSmall); ChoiceRow(listOf(null to "All places") + state.stored.config.locations.map { it.id to it.label }, location) { location = it }
        ToggleSetting("Watchlist instead of trust", "Keep ordinary alerts eligible for this identity.", watch) { watch = it }
        TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Hide module exceptions" else "Choose module exceptions") }
        if (advanced) {
            Text("No selection means all ordinary modules. Security checks cannot be suppressed.", style = MaterialTheme.typography.bodySmall)
            ModuleId.entries.filter { !it.authenticityCheck && it.status !in setOf(CapabilityStatus.UNAVAILABLE, CapabilityStatus.PLANNED) }.forEach { module -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(module in modules, { checked -> modules = if (checked) modules + module else modules - module }); Text(module.title, style = MaterialTheme.typography.bodySmall) } }
        }
        Text("Trust requires the local identity together with recorded fingerprint or bonded evidence. Rotation and spoofing can limit identity confidence.", style = MaterialTheme.typography.bodySmall)
        if (device.fingerprint.isBlank()) Text("This observation has insufficient identity evidence for a trust exception. Collect a bonded or protocol-bearing observation first.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    } }, confirmButton = { TextButton(enabled = label.isNotBlank() && device.fingerprint.isNotBlank(), onClick = { onSave(label.trim(), when (duration) { "1 hour" -> 60; "1 day" -> 1440; else -> null }, location, watch, modules) }) { Text("Save") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
internal fun LocationDialog(original: TrustedLocation?, state: GuardianState, onDismiss: () -> Unit, onSave: (TrustedLocation) -> Unit) {
    var label by remember { mutableStateOf(original?.label ?: "Home") }; var ssids by remember { mutableStateOf(original?.networkSsids?.joinToString(",") ?: state.network?.ssid.orEmpty()) }
    var latitude by remember { mutableStateOf(original?.latitude?.toString().orEmpty()) }; var longitude by remember { mutableStateOf(original?.longitude?.toString().orEmpty()) }
    var radius by remember { mutableStateOf((original?.radiusMeters ?: 150).toString()) }; var interval by remember { mutableStateOf((original?.intervalSeconds ?: 900).toString()) }
    val geoValid = latitude.isBlank() && longitude.isBlank() || latitude.toDoubleOrNull()?.let { it.isFinite() && it in -90.0..90.0 } == true && longitude.toDoubleOrNull()?.let { it.isFinite() && it in -180.0..180.0 } == true
    val valid = label.isNotBlank() && geoValid && radius.toIntOrNull()?.let { it in 25..10000 } == true && interval.toIntOrNull()?.let { it in 15..86400 } == true && (ssids.isNotBlank() || latitude.isNotBlank())
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (original == null) "Add trusted place" else "Edit trusted place") }, text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (original == null) ChoiceRow(listOf("Home", "Work", "Custom").map { it to it }, label) { place -> label = place; interval = if (place == "Home") "900" else "600" }
        OutlinedTextField(label, { label = it.take(80) }, label = { Text("Place name") }, singleLine = true)
        OutlinedTextField(ssids, { ssids = it.take(1000) }, label = { Text("Associated SSIDs, comma separated") })
        Text("SSID context is spoofable and only reduces scan frequency. It does not approve a new access point.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(latitude, { latitude = it.take(30) }, label = { Text("Latitude, optional") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedTextField(longitude, { longitude = it.take(30) }, label = { Text("Longitude, optional") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        TextButton(enabled = state.location?.usable(System.currentTimeMillis()) == true, onClick = { state.location?.let { latitude = it.latitude.toString(); longitude = it.longitude.toString() } }) { Text("Use recent precise passive location") }
        OutlinedTextField(radius, { radius = it.filter(Char::isDigit).take(5) }, label = { Text("Geofence radius · 25–10000 m") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(interval, { interval = it.filter(Char::isDigit).take(5) }, label = { Text("Scan interval · 15–86400 seconds") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    } }, confirmButton = { TextButton(enabled = valid, onClick = { onSave(TrustedLocation(original?.id ?: UUID.randomUUID().toString(), label.trim(), latitude.toDoubleOrNull(), longitude.toDoubleOrNull(), radius.toInt(), ssids.split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet(), interval.toInt())) }) { Text("Save place") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
internal fun NetworkDialog(original: TrustedNetwork, onDismiss: () -> Unit, onSave: (TrustedNetwork) -> Unit) {
    var bssids by remember { mutableStateOf(original.approvedBssids.joinToString(",")) }; var security by remember { mutableStateOf(original.allowedSecurity) }
    val addresses = bssids.split(',').map { it.trim().uppercase() }.filter { it.isNotBlank() }.toSet()
    val valid = addresses.isNotEmpty() && addresses.size <= 100 && addresses.all { it.matches(Regex("[0-9A-F]{2}(:[0-9A-F]{2}){5}")) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(original.ssid) }, text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Approve each mesh access point independently. An SSID match alone is insufficient.")
        OutlinedTextField(bssids, { bssids = it.take(2000) }, label = { Text("Approved BSSIDs, comma separated") }); Text("Approved security methods", fontWeight = FontWeight.Medium)
        NetworkSecurity.entries.filter { it != NetworkSecurity.UNKNOWN }.forEach { method -> Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(method in security, { checked -> security = if (checked) security + method else security - method }); Text(method.name.replace('_', ' ')) } }
    } }, confirmButton = { TextButton(enabled = valid && security.isNotEmpty(), onClick = { onSave(original.copy(approvedBssids = addresses, allowedSecurity = security)) }) { Text("Save identities") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
internal fun PassphraseDialog(mode: String, onDismiss: () -> Unit, onContinue: (CharArray) -> Unit) {
    var phrase by remember { mutableStateOf("") }; var confirmation by remember { mutableStateOf("") }
    val valid = phrase.length >= 12 && (mode != "Backup" || phrase == confirmation)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("$mode encrypted data") }, text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (mode == "Backup") "Use at least 12 characters. Keep the passphrase separately: it cannot be recovered if lost." else "Enter the backup passphrase. Authenticated validation is required before local settings and history are replaced.")
        OutlinedTextField(phrase, { phrase = it.take(1024) }, label = { Text("Passphrase") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
        if (mode == "Backup") OutlinedTextField(confirmation, { confirmation = it.take(1024) }, label = { Text("Confirm passphrase") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
    } }, confirmButton = { TextButton(enabled = valid, onClick = { val chars = phrase.toCharArray(); phrase = ""; confirmation = ""; onContinue(chars) }) { Text("Choose document") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
internal fun ToggleSetting(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyMedium); Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Switch(checked, onChange, modifier = Modifier.semantics { contentDescription = title })
}

@Composable
private fun NumberSetting(title: String, value: Int, unit: String, range: IntRange, onChange: (Int) -> Unit) {
    var editing by remember { mutableStateOf(false) }; var text by remember(value) { mutableStateOf(value.toString()) }
    Row(Modifier.fillMaxWidth().clickable { editing = true }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text("$value $unit", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
    if (editing) AlertDialog(onDismissRequest = { editing = false }, title = { Text(title) }, text = { OutlinedTextField(text, { text = it.filter(Char::isDigit).take(6) }, label = { Text("${range.first}–${range.last} $unit") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true) }, confirmButton = { TextButton(enabled = text.toIntOrNull()?.let { it in range } == true, onClick = { onChange(text.toInt()); editing = false }) { Text("Save") } }, dismissButton = { TextButton(onClick = { editing = false; text = value.toString() }) { Text("Cancel") } })
}

@Composable
private fun SignalGraph(signals: List<SignalSample>) {
    val color = MaterialTheme.colorScheme.primary; val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(100.dp).semantics { contentDescription = "Signal strength history, ${signals.size} samples. RSSI is not precise distance." }) {
        repeat(4) { i -> val y = size.height * i / 3; drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f) }
        if (signals.size > 1) { val points = signals.takeLast(100); val first = points.first().timestamp; val span = (points.last().timestamp - first).coerceAtLeast(1).toFloat(); val path = Path()
            points.forEachIndexed { i, sample -> val x = ((sample.timestamp - first) / span) * size.width; val y = ((-25 - sample.rssi).coerceIn(0, 85) / 85f) * size.height; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }; drawPath(path, color, style = Stroke(2.dp.toPx())) }
    }
}
