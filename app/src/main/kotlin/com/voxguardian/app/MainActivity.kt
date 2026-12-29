package com.voxguardian.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.voxguardian.core.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private var permissionTick by mutableIntStateOf(0)
    override fun onResume() { super.onResume(); permissionTick++ }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GuardianInterface(guardian(), permissionTick) }
    }
}

private enum class Destination(val title: String, val symbol: String) {
    OVERVIEW("Overview", "◈"), MODULES("Modules", "☷"), DEVICES("Devices", "◎"), HISTORY("History", "◷"), MORE("More", "⋯")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuardianInterface(repository: GuardianRepository, resumeTick: Int) {
    val state by repository.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var destination by rememberSaveable { mutableStateOf(Destination.OVERVIEW) }
    var morePage by rememberSaveable { mutableStateOf("More") }
    var permissionTick by remember { mutableIntStateOf(0) }
    var pendingStart by remember { mutableStateOf(false) }
    var selectedDevice by remember { mutableStateOf<String?>(null) }
    var selectedEvent by remember { mutableStateOf<ThreatEvent?>(null) }
    var trustDevice by remember { mutableStateOf<DeviceRecord?>(null) }
    var locationEditor by remember { mutableStateOf<TrustedLocation?>(null) }
    var showLocationEditor by remember { mutableStateOf(false) }
    var networkEditor by remember { mutableStateOf<TrustedNetwork?>(null) }
    var showErase by remember { mutableStateOf(false) }
    var passphraseMode by remember { mutableStateOf<String?>(null) }
    var pendingPassphrase by remember { mutableStateOf<CharArray?>(null) }
    var exportKind by remember { mutableStateOf("evidence") }
    var signedImport by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var authorizeLan by remember { mutableStateOf(false) }
    var lanResults by remember { mutableStateOf<List<LanHost>>(emptyList()) }
    val permissions = remember(resumeTick, permissionTick) {
        (listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION) +
            if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.POST_NOTIFICATIONS) else emptyList())
            .associateWith { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    }
    fun message(text: String) { scope.launch { snackbar.showSnackbar(text) } }
    fun perform(block: () -> Unit) { try { block() } catch (e: Exception) { message(e.message ?: "This action could not be completed") } }
    fun appSettings() = perform { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionTick++
        if (pendingStart) {
            pendingStart = false
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) perform { MonitoringService.start(context) }
            else message("Nearby devices permission is needed to start monitoring. Review access in Settings.")
        }
    }
    fun start() {
        if (permissions[Manifest.permission.BLUETOOTH_SCAN] != true || permissions[Manifest.permission.BLUETOOTH_CONNECT] != true) {
            pendingStart = true; permissionLauncher.launch(permissions.filterValues { !it }.keys.toTypedArray())
        } else perform { MonitoringService.start(context) }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching {
                val data = when (exportKind) { "diagnostics" -> repository.exportDiagnostics(); "signatures" -> repository.exportSignatures(); else -> repository.exportEvidence() }
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(data.toByteArray(Charsets.UTF_8)) } ?: error("Cannot write document")
            } }
            busy = false; message(if (result.isSuccess) "Export saved to your selected document" else "Export failed. Check the selected storage location.")
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val phrase = pendingPassphrase; pendingPassphrase = null
        if (uri != null && phrase != null) scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { try {
                val bytes = repository.backup(phrase)
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("Cannot write backup")
            } finally { phrase.fill('\u0000') } } }
            busy = false; message(if (result.isSuccess) "Encrypted backup saved" else "Backup could not be saved")
        } else phrase?.fill('\u0000')
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val phrase = pendingPassphrase; pendingPassphrase = null
        if (uri != null && phrase != null) scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching { try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { readBounded(it, SecureVault.MAX_BYTES + 128) } ?: error("Cannot read backup")
                repository.restore(bytes, phrase)
            } finally { phrase.fill('\u0000') } } }
            busy = false; message(if (result.isSuccess) "Encrypted backup restored" else "Restore failed. Check the passphrase and backup file.")
        } else phrase?.fill('\u0000')
    }
    val signatureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { readBounded(it, 512 * 1024) } ?: error("Cannot read rules")
                val json = bytes.toString(Charsets.UTF_8)
                if (signedImport) repository.importSignedSignatures(json) else repository.importSignatures(json)
            } }
            busy = false; message(if (result.isSuccess) "Custom rules imported. Candidate claims remain unverified." else "Import rejected. Check the database format and trusted publisher key.")
        }
    }
    val dark = when (state.stored.theme) { "Light" -> false; "Dark" -> true; else -> isSystemInDarkTheme() }
    val colors = if (dark) darkColorScheme(primary = Color(0xff6bd8c4), onPrimary = Color(0xff00382e), primaryContainer = Color(0xff155044), onPrimaryContainer = Color(0xffb5f2de),
        secondary = Color(0xffa8c9bf), secondaryContainer = Color(0xff2c493e), onSecondaryContainer = Color(0xffd0ecdd), background = Color(0xff101917), surface = Color(0xff101917),
        surfaceVariant = Color(0xff263c35), surfaceContainerLow = Color(0xff16251e), surfaceContainer = Color(0xff1c2d25), surfaceContainerHigh = Color(0xff24372d), outlineVariant = Color(0xff40584d))
        else lightColorScheme(primary = Color(0xff006b5b), onPrimary = Color.White, primaryContainer = Color(0xffc6efe3), onPrimaryContainer = Color(0xff002c24),
            secondary = Color(0xff49675b), secondaryContainer = Color(0xffd8e9df), onSecondaryContainer = Color(0xff0b261d), background = Color(0xfff5faf7), surface = Color(0xfff5faf7),
            surfaceVariant = Color(0xffe0eee6), surfaceContainerLow = Color(0xffedf5ef), surfaceContainer = Color(0xffe7f0e9), surfaceContainerHigh = Color(0xffdfece3), outlineVariant = Color(0xffbfcec4))
    SideEffect {
        (context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            @Suppress("DEPRECATION")
            window.statusBarColor = colors.surface.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = colors.surface.toArgb()
        }
    }
    MaterialTheme(colorScheme = colors) {
        Scaffold(topBar = { TopAppBar(title = { Column { Text("Vox Guardian", fontWeight = FontWeight.Bold); Text("Wireless security · on your device", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
            actions = { TextButton(onClick = { destination = Destination.MORE; morePage = "Permissions" }) { Text("Permissions") } }) },
            bottomBar = { NavigationBar { Destination.entries.forEach { item -> NavigationBarItem(selected = item == destination, onClick = { destination = item; morePage = "More" },
                icon = { Text(item.symbol, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { contentDescription = item.title }) }, label = { Text(item.title) }) } } },
            snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.storageError?.let { Notice(it, true) }
                when (destination) {
                    Destination.OVERVIEW -> OverviewScreen(state, onStart = ::start, onStop = { perform { MonitoringService.stop(context) } },
                        onSweep = { if (!state.monitoring) start() else perform { MonitoringService.sweep(context) } }, onModules = { destination = Destination.MODULES }, onHistory = { destination = Destination.HISTORY },
                        onTrustNetwork = { perform { repository.trustNetwork() } }, onDiagnostics = { destination = Destination.MORE; morePage = "Diagnostics" })
                    Destination.MODULES -> ModulesScreen(state, repository)
                    Destination.DEVICES -> DevicesScreen(state) { selectedDevice = it.key }
                    Destination.HISTORY -> HistoryScreen(state, { selectedEvent = it }) { exportKind = "evidence"; exportLauncher.launch("VoxGuardian-evidence.json") }
                    Destination.MORE -> when (morePage) {
                        "Locations" -> LocationsScreen(state, { locationEditor = null; showLocationEditor = true }, { locationEditor = it; showLocationEditor = true }, { repository.deleteLocation(it.id) })
                        "Settings" -> SettingsScreen(state, repository, { morePage = "Permissions" }, { passphraseMode = "Backup" },
                            { if (state.monitoring) message("Stop monitoring before restoring a backup") else passphraseMode = "Restore" }, { if (state.monitoring) message("Stop monitoring before deleting local data") else showErase = true })
                        "Permissions" -> PermissionsScreen(permissions, { permissionLauncher.launch(permissions.filterValues { !it }.keys.toTypedArray()) }, ::appSettings)
                        "Diagnostics" -> DiagnosticsScreen(state) { exportKind = "diagnostics"; exportLauncher.launch("VoxGuardian-diagnostics.json") }
                        "Trust" -> TrustScreen(state, repository::untrust, { networkEditor = it }, { n -> repository.edit { it.copy(config = it.config.copy(networks = it.config.networks.filterNot { p -> p.id == n.id })) } })
                        "Signatures" -> SignaturesScreen(state, repository, { signed -> signedImport = signed; signatureLauncher.launch(arrayOf("application/json", "text/plain")) }, { exportKind = "signatures"; exportLauncher.launch("VoxGuardian-signatures.json") }, ::message)
                        "Providers" -> ProvidersScreen(state, repository, ::message)
                        "LAN inventory" -> LanScreen(lanResults, busy) { authorizeLan = true }
                        "About" -> AboutScreen()
                        else -> MoreScreen { morePage = it }
                    }
                }
            }
        }
        selectedDevice?.let { key -> state.devices.firstOrNull { it.key == key }?.let { device -> DeviceDialog(device, state,
            { selectedDevice = null; perform { MonitoringService.find(context, null) } }, { trustDevice = device }, { repository.untrust(device.key) },
            { audible -> perform { MonitoringService.find(context, device.key, audible) } }, { perform { MonitoringService.find(context, null) } }, { perform { MonitoringService.sound(context, device.key) } }) } }
        selectedEvent?.let { event -> EventDialog(event, state, { selectedEvent = null }, { repository.saveEvent(event.id, !event.saved); selectedEvent = null },
            { repository.ignoreEvent(event.id); selectedEvent = null }, { selectedDevice = event.deviceKey; selectedEvent = null },
            { state.devices.firstOrNull { it.key == event.deviceKey }?.let { repository.trust(it, minutes = 60) }; selectedEvent = null }) }
        trustDevice?.let { device -> TrustDialog(device, state, { trustDevice = null }) { label, minutes, location, watch, modules ->
            repository.trust(device, minutes, location, watch, label)
            repository.edit { it.copy(config = it.config.copy(whitelist = it.config.whitelist.map { e -> if (e.deviceKey == device.key && e.locationId == location) e.copy(modules = modules) else e })) }; trustDevice = null
        } }
        if (showLocationEditor) LocationDialog(locationEditor, state, { showLocationEditor = false }) { repository.addLocation(it); showLocationEditor = false }
        networkEditor?.let { network -> NetworkDialog(network, { networkEditor = null }) { updated -> repository.edit { it.copy(config = it.config.copy(networks = it.config.networks.map { n -> if (n.id == updated.id) updated else n })) }; networkEditor = null } }
        if (showErase) AlertDialog(onDismissRequest = { showErase = false }, title = { Text("Delete all local data?") }, text = { Text("Deletes observations, events, trust, settings and encryption keys. Exported files remain where you saved them.") },
            confirmButton = { TextButton(onClick = { perform { repository.erase() }; showErase = false }) { Text("Delete all local data", color = MaterialTheme.colorScheme.error) } }, dismissButton = { TextButton(onClick = { showErase = false }) { Text("Cancel") } })
        passphraseMode?.let { mode -> PassphraseDialog(mode, { passphraseMode = null }) { phrase -> pendingPassphrase?.fill('\u0000'); pendingPassphrase = phrase; passphraseMode = null
            if (mode == "Backup") backupLauncher.launch("VoxGuardian-backup.vgb") else restoreLauncher.launch(arrayOf("application/octet-stream", "*/*")) } }
        if (authorizeLan) AlertDialog(onDismissRequest = { authorizeLan = false }, title = { Text("Inspect this local network?") }, text = { Text("This optional sweep sends brief TCP connection probes to ports 80 and 443 on the current Wi-Fi IPv4 subnet, capped at 254 hosts. Only proceed on a network you own or are authorized to inspect.") },
            confirmButton = { TextButton(onClick = { authorizeLan = false; scope.launch { busy = true
                val result = runCatching { LanDiscovery.discover(context) { progress -> repository.update { it.copy(statusMessage = progress) } } }
                busy = false; result.onSuccess { lanResults = it }.onFailure { message(it.message ?: "Local discovery unavailable") }
            } }) { Text("I own or am authorized to inspect this network") } }, dismissButton = { TextButton(onClick = { authorizeLan = false }) { Text("Cancel") } })
    }
}

@Composable
private fun OverviewScreen(state: GuardianState, onStart: () -> Unit, onStop: () -> Unit, onSweep: () -> Unit, onModules: () -> Unit, onHistory: () -> Unit, onTrustNetwork: () -> Unit, onDiagnostics: () -> Unit) = ScreenColumn {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { ShieldMark(state.monitoring); Column(Modifier.weight(1f)) {
                Text(if (state.monitoring) "Monitoring active" else "Monitoring stopped", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(if (state.monitoring) state.diagnostics.scheduleReason else "Start to observe nearby wireless activity.", style = MaterialTheme.typography.bodyMedium) } }
            Text(state.statusMessage, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button(onClick = if (state.monitoring) onStop else onStart, modifier = Modifier.weight(1f)) { Text(if (state.monitoring) "Stop monitoring" else "Start monitoring") }
                OutlinedButton(onClick = onSweep, modifier = Modifier.weight(1f)) { Text(if (state.sweepUntil > System.currentTimeMillis()) "Sweep active" else if (state.monitoring) "Security sweep" else "Start to sweep") } }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Metric("Observed devices", state.devices.size.toString(), Modifier.weight(1f)); Metric("Enabled modules", ModuleId.entries.count { state.stored.config.enabled(it) }.toString(), Modifier.weight(1f), onModules) }
    InfoCard("Current context") {
        Detail("Location", state.locationLabel)
        Detail("Location evidence", when { state.location == null -> "Unavailable"; state.location.approximate -> "Approximate"; !state.location.usable(System.currentTimeMillis()) -> "Stale or insufficient accuracy"; else -> "Recent passive fix · ±${state.location.accuracyMeters.toInt()} m" })
        Detail("Wi-Fi", state.network?.ssid ?: "Unavailable or redacted"); Detail("Network security", state.network?.security?.name?.replace('_', ' ') ?: "Unknown")
        Detail("VPN transport", state.network?.vpnActive?.let { if (it) "Active" else "Not observed" } ?: "Unavailable")
        Detail("Bluetooth connection reports", state.devices.count { it.connected && it.source != ObservationSource.WIFI }.toString())
        Text("Device connections reflect the last available report. Historical observations may no longer be connected.", style = MaterialTheme.typography.bodySmall)
        if (state.network?.ssid != null && state.network.bssid != null) TextButton(onClick = onTrustNetwork) { Text("Approve current access point") }
    }
    InfoCard("Observation coverage") {
        Detail("Last successful scan", ago(state.diagnostics.lastScan)); Detail("Opportunistic BLE", if (state.diagnostics.opportunisticRegistered) "Registered · delivery varies" else "Not registered")
        Detail("Supplemental scan", if (state.diagnostics.windowActive) "Window active" else "Idle"); Detail("Next scheduling target", future(state.diagnostics.nextScan))
        Text("Android may delay or suspend delivery. No observations does not mean an area is safe.", style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = onDiagnostics) { Text("View scanning diagnostics") }
    }
    InfoCard("Recent events") {
        if (state.stored.events.isEmpty()) EmptyMessage("No security events yet", "Events appear when an enabled detector has enough evidence.")
        state.stored.events.takeLast(3).reversed().forEach { event -> Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { SeverityDot(event.severity); Column { Text(event.title, fontWeight = FontWeight.Medium); Text(ago(event.timestamp), style = MaterialTheme.typography.labelSmall) } } }
        TextButton(onClick = onHistory) { Text("Open security timeline") }
    }
    Text("Local first. No account, analytics or VPN slot. Device identity and malicious intent are separate questions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ModulesScreen(state: GuardianState, repository: GuardianRepository) {
    var group by rememberSaveable { mutableStateOf(ModuleGroup.BLUETOOTH) }
    Column {
        ChoiceRow(ModuleGroup.entries.map { it to it.name.lowercase().replaceFirstChar(Char::uppercase) }, group) { group = it }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Suspicious findings notify you. Routine sightings stay in History unless you enable their notifications below.", style = MaterialTheme.typography.bodyMedium) }
            items(ModuleId.entries.filter { it.group == group }) { module ->
                val available = module.status !in setOf(CapabilityStatus.UNAVAILABLE, CapabilityStatus.PLANNED)
                val config = state.stored.config.modules[module] ?: ModuleConfig(module.defaultEnabled)
                InfoCard(module.title) {
                    Row(verticalAlignment = Alignment.CenterVertically) { Text(module.description, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Switch(checked = config.enabled && available,
                        onCheckedChange = { repository.module(module, it) }, enabled = available, modifier = Modifier.semantics { contentDescription = "${module.title} enabled" }) }
                    Text("${module.status.name.lowercase().replaceFirstChar(Char::uppercase)} · ${module.requirement}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (available) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(ResponseAction.NOTIFY, ResponseAction.ASK).forEach { action -> FilterChip(config.action == action, { repository.module(module, config.enabled, action) }, label = { Text(action.name.lowercase().replaceFirstChar(Char::uppercase)) }) } }
                    if (available) ToggleSetting("Notify routine observations", "Also notify for informational and low-severity findings, such as nearby presence or routine changes.", config.notifyRoutine) { enabled -> repository.module(module, config.enabled, notifyRoutine = enabled) }
                    if (module.authenticityCheck) Text("Trust exceptions do not suppress this security check.", style = MaterialTheme.typography.bodySmall)
                }
            }
            item { Text("Automatic disconnection remains unavailable until a targeted provider action is validated on this device.", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun DevicesScreen(state: GuardianState, onDevice: (DeviceRecord) -> Unit) {
    var filter by rememberSaveable { mutableStateOf("All") }; var query by rememberSaveable { mutableStateOf("") }
    val devices = state.devices.filter { device ->
        val trusted = state.stored.config.whitelist.any { trustApplies(it, device, state) && !it.watchlisted }
        val watch = state.stored.config.whitelist.any { trustApplies(it, device, state) && it.watchlisted }
        (when (filter) { "Nearby" -> System.currentTimeMillis() - device.lastSeen < 120_000; "Connected" -> device.connected; "Trusted" -> trusted; "Unknown" -> !trusted && !device.bonded; "Watchlist" -> watch; else -> true }) &&
            listOfNotNull(device.name, device.identification?.label, device.key).any { it.contains(query, true) }
    }.sortedByDescending { it.lastSeen }
    Column {
        OutlinedTextField(query, { query = it }, label = { Text("Find an observed device") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true)
        ChoiceRow(listOf("All", "Nearby", "Connected", "Trusted", "Unknown", "Watchlist").map { it to it }, filter) { filter = it }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (devices.isEmpty()) item { EmptyMessage("No matching observations", "Start monitoring or run a sweep. Results depend on permissions, radio activity and Android restrictions.") }
            items(devices, key = { it.key }) { device -> Card(onClick = { onDevice(device) }) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) { Text(if (device.source == ObservationSource.WIFI) "Wi-Fi" else "BT", style = MaterialTheme.typography.labelMedium) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(device.name ?: device.identification?.label ?: "Unidentified device", fontWeight = FontWeight.SemiBold); device.identification?.let { Text(it.label, style = MaterialTheme.typography.bodySmall) }
                        Text("${device.sightings} sightings · ${ago(device.lastSeen)}${if (device.connected) " · Last report connected" else ""}", style = MaterialTheme.typography.labelSmall) }
                    Text(device.rssi?.let { "$it\ndBm" } ?: "—", style = MaterialTheme.typography.labelMedium)
                }
            } }
        }
    }
}

@Composable
private fun HistoryScreen(state: GuardianState, onSelect: (ThreatEvent) -> Unit, onExport: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf("All") }
    val events = state.stored.events.asReversed().filter { filter == "All" || if (filter == "Saved") it.saved else it.module.group.name.equals(filter, true) }
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Text("Security timeline", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge); TextButton(onClick = onExport) { Text("Export evidence") } }
        ChoiceRow(listOf("All", "Bluetooth", "Network", "Additional", "Saved").map { it to it }, filter) { filter = it }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (events.isEmpty()) item { EmptyMessage("No events in this view", "Notifications and evidence appear here when an enabled module produces a finding.") }
            items(events, key = { it.id }) { event -> Card(onClick = { onSelect(event) }) { Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) { SeverityDot(event.severity); Text(event.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold); if (event.saved) Text("Saved", style = MaterialTheme.typography.labelSmall) }
                Text(event.explanation, style = MaterialTheme.typography.bodyMedium); Text("${event.module.title} · ${timestamp(event.timestamp)}", style = MaterialTheme.typography.labelSmall)
            } } }
        }
    }
}

@Composable
private fun MoreScreen(onOpen: (String) -> Unit) = ScreenColumn {
    Text("Your protection, your choices", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
    listOf("Locations" to "Trusted places and adaptive scanning", "Trust" to "Device exceptions and approved access points", "Settings" to "Theme, scanning, retention and encrypted backups", "Permissions" to "Nearby devices, notifications and location",
        "Providers" to "Standard Android and optional privileges", "LAN inventory" to "An authorized, user-initiated network sweep", "Signatures" to "Local detection rules and manual imports", "Diagnostics" to "Actual delivery, delays and interruptions", "About" to "Privacy, limitations and open-source notices").forEach { (title, description) ->
        Card(onClick = { onOpen(title) }) { Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}

@Composable
private fun LocationsScreen(state: GuardianState, onAdd: () -> Unit, onEdit: (TrustedLocation) -> Unit, onDelete: (TrustedLocation) -> Unit) = ScreenColumn {
    PageTitle("Trusted locations", "Trusted places reduce supplemental scanning; protection stays enabled."); Button(onClick = onAdd) { Text("Add trusted location") }
    if (state.stored.config.locations.isEmpty()) EmptyMessage("No trusted places", "Add Home, Work or a custom place using Wi-Fi context or a geofence.")
    state.stored.config.locations.forEach { location -> InfoCard(location.label) { Detail("Network associations", location.networkSsids.joinToString().ifBlank { "None" }); Detail("Geofence", if (location.latitude != null && location.longitude != null) "${location.radiusMeters} m radius" else "Not configured"); Detail("Supplemental target", "Every ${location.intervalSeconds} seconds")
        Row { TextButton(onClick = { onEdit(location) }) { Text("Edit place") }; TextButton(onClick = { onDelete(location) }) { Text("Remove") } } } }
}

@Composable
private fun PermissionsScreen(permissions: Map<String, Boolean>, onRequest: () -> Unit, onSettings: () -> Unit) = ScreenColumn {
    PageTitle("Permissions", "Coverage depends on the capabilities Android makes available.")
    InfoCard("Current access") { permissions.forEach { (permission, allowed) -> Detail(when (permission) { Manifest.permission.BLUETOOTH_SCAN -> "Bluetooth scanning"; Manifest.permission.BLUETOOTH_CONNECT -> "Bluetooth connections"; Manifest.permission.ACCESS_FINE_LOCATION -> "Precise foreground location"; Manifest.permission.ACCESS_COARSE_LOCATION -> "Approximate location"; else -> "Notifications" }, if (allowed) "Allowed" else "Not allowed") }
        Button(onClick = onRequest, enabled = permissions.any { !it.value }) { Text("Request missing permissions") }; TextButton(onClick = onSettings) { Text("Open app permissions") } }
    InfoCard("Passive location") { Text("Location enables geofences and following checks. To receive passive fixes when this app is closed, review Location permission and choose Allow all the time if desired. Wi-Fi scan access also requires location services. Android may supply approximate or stale fixes.") }
    InfoCard("Your choices") { Text("No microphone or camera access is needed. Notifications make alerts visible. Denied or revoked permissions reduce coverage and appear in diagnostics.") }
}

@Composable
private fun DiagnosticsScreen(state: GuardianState, onExport: () -> Unit) = ScreenColumn {
    val d = state.diagnostics
    PageTitle("Diagnostics", "Measured observations and requested work for this session.")
    state.storageFailureCode?.let { code -> InfoCard("Saved data") {
        Detail("Load stage", state.storageFailureStage ?: "Unknown")
        Detail("Failure code", code)
        Text("The original stored data is preserved. This code distinguishes a loading or validation failure from an encryption failure.", style = MaterialTheme.typography.bodySmall)
    } }
    InfoCard("Scan activity") {
        Detail("BLE results received", d.bleResults.toString()); Detail("Wi-Fi results received", d.wifiResults.toString()); Detail("System Wi-Fi batches", d.systemWifiBatches.toString()); Detail("Supplemental scans", d.supplementalScans.toString())
        Detail("Requested scan time", "${d.scanMillis / 1000} s"); Detail("Duplicates", d.duplicates.toString()); Detail("Stale results", d.staleResults.toString()); Detail("Passive location updates", d.locationUpdates.toString()); Detail("Processing time", "${d.processingMicros / 1000} ms")
        Detail("Failures / restrictions", d.failures.toString()); Detail("Interruptions", d.interruptions.toString()); Detail("Session began", if (d.startedAt > 0) timestamp(d.startedAt) else "Not started"); Detail("Last scan", ago(d.lastScan)); Detail("Next target", future(d.nextScan)); Text(d.message, style = MaterialTheme.typography.bodySmall)
    }
    InfoCard("Battery evidence") { Detail("Battery at session start", d.batteryStartPercent?.let { "$it%" } ?: "Unavailable"); Detail("Battery now", d.batteryNowPercent?.let { "$it%" } ?: "Unavailable"); Text("Charge change includes the entire phone. Controlled 24-hour and 72-hour tests are required to measure Guardian's additional consumption. The 2-point daily target is unverified.", style = MaterialTheme.typography.bodySmall) }
    OutlinedButton(onClick = onExport) { Text("Export redacted diagnostics") }
}

@Composable
private fun TrustScreen(state: GuardianState, onRemove: (String) -> Unit, onNetwork: (TrustedNetwork) -> Unit, onRemoveNetwork: (TrustedNetwork) -> Unit) = ScreenColumn {
    PageTitle("Trust and exceptions", "Ordinary alerts may be suppressed. Authentication, impersonation and downgrade checks remain eligible.")
    InfoCard("Device exceptions") {
        if (state.stored.config.whitelist.isEmpty()) Text("Open an observed device to add a label, trust exception, temporary ignore or watchlist entry.")
        state.stored.config.whitelist.forEach { entry -> Column(Modifier.padding(vertical = 8.dp)) { Text(entry.label, fontWeight = FontWeight.SemiBold); Text("${if (entry.watchlisted) "Watchlisted" else "Trusted"} · ${entry.locationId?.let { id -> state.stored.config.locations.firstOrNull { it.id == id }?.label ?: "Removed place" } ?: "All places"}", style = MaterialTheme.typography.bodySmall)
            Text(entry.expiresAt?.let { "${if (it <= System.currentTimeMillis()) "Expired" else "Expires"} ${timestamp(it)}" } ?: "Until removed", style = MaterialTheme.typography.bodySmall); Text(if (entry.modules.isEmpty()) "All ordinary modules" else entry.modules.joinToString { it.title }, style = MaterialTheme.typography.labelSmall); TextButton(onClick = { onRemove(entry.deviceKey) }) { Text("Remove device exceptions") } } }
    }
    InfoCard("Approved Wi-Fi networks") { if (state.stored.config.networks.isEmpty()) Text("Approve the connected access point from Overview after checking its identity.")
        state.stored.config.networks.forEach { network -> Column(Modifier.padding(vertical = 8.dp)) { Text(network.ssid, fontWeight = FontWeight.SemiBold); Text("${network.approvedBssids.size} approved access points · ${network.allowedSecurity.joinToString()}", style = MaterialTheme.typography.bodySmall); Row { TextButton(onClick = { onNetwork(network) }) { Text("Edit mesh identities") }; TextButton(onClick = { onRemoveNetwork(network) }) { Text("Remove network") } } } }
    }
}

@Composable
private fun SignaturesScreen(state: GuardianState, repository: GuardianRepository, onImport: (Boolean) -> Unit, onExport: () -> Unit, onMessage: (String) -> Unit) = ScreenColumn {
    val rules = remember(state.stored.customSignatures) { repository.signatureRules() }
    var publisherKey by remember { mutableStateOf("") }
    PageTitle("Detection database", "Version 1 · ${rules.size} rules. Automatic network updates are disabled.")
    Notice("Bundled signatures are source-backed candidates. Physical hardware validation on this installation is pending.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick = { onImport(false) }) { Text("Import database") }; OutlinedButton(onClick = onExport) { Text("Export rules") } }
    if (state.stored.customSignatures.isNotEmpty() || state.stored.previousSignatures.isNotEmpty()) TextButton(onClick = { repository.rollbackSignatures() }) { Text("Roll back database") }
    InfoCard("Signed database imports") {
        Text("Trust a publisher's P-256 key separately before importing a signed file. A valid signature confirms the publisher key, not detection accuracy.", style = MaterialTheme.typography.bodySmall)
        Detail("Last import signature", if (state.stored.lastDatabaseSignatureVerified) "Verified against pinned key" else "Not verified")
        repository.signingKeyFingerprint()?.let { Text("Pinned key SHA-256: $it", style = MaterialTheme.typography.labelSmall) }
        OutlinedTextField(publisherKey, { publisherKey = it.take(4096) }, label = { Text("Publisher public key · PEM or Base64") }, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = { runCatching { repository.pinSignatureKey(publisherKey) }.onSuccess { publisherKey = ""; onMessage("Publisher key saved") }.onFailure { onMessage("Invalid publisher key. Use a P-256 public key.") } }, enabled = publisherKey.isNotBlank()) { Text("Pin trusted publisher key") }
        OutlinedButton(onClick = { onImport(true) }, enabled = state.stored.pinnedSignatureKey.isNotBlank()) { Text("Import signed database") }
        if (state.stored.pinnedSignatureKey.isNotBlank()) TextButton(onClick = { repository.pinSignatureKey("") }) { Text("Remove publisher key") }
    }
    rules.forEach { rule -> InfoCard(rule.label) { Row(verticalAlignment = Alignment.CenterVertically) { Text("${rule.category} · ${rule.confidence.name.lowercase()}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Switch(checked = rule.id !in state.stored.config.disabledRuleIds && rule.enabled, enabled = rule.enabled, onCheckedChange = { enabled -> repository.edit { it.copy(config = it.config.copy(disabledRuleIds = if (enabled) it.config.disabledRuleIds - rule.id else it.config.disabledRuleIds + rule.id)) } }, modifier = Modifier.semantics { contentDescription = "${rule.label} rule enabled" }) }
        Text("Source: ${rule.source}", style = MaterialTheme.typography.labelSmall); Text("License: ${rule.license} · ${if (rule.hardwareValidated) "Validation declared by rule author" else "Hardware validation pending"}", style = MaterialTheme.typography.labelSmall) } }
}

@Composable
private fun ProvidersScreen(state: GuardianState, repository: GuardianRepository, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val provider = remember { PrivilegeProvider(context) }
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf("") }
    val shizuku = remember(refresh) { provider.shizukuStatus() }
    val root = remember(refresh) { provider.rootStatus() }
    fun neighbors(mode: PrivilegeMode) { val network = state.network; scope.launch { running = true
        val result = runCatching { provider.readNeighbors(mode) }
        running = false
        result.onSuccess { answer ->
            repository.update { it.copy(privilegeStatus = answer.status.description) }
            output = answer.output
            if (answer.error != null) onMessage(answer.error)
            else runCatching { repository.applyNeighborSnapshot(answer.output, network) }.onFailure { onMessage(it.message ?: "Snapshot could not be applied") }
        }.onFailure { onMessage("Provider diagnostics failed") }; refresh++
    } }
    ScreenColumn {
    PageTitle("Capability providers", "Standard Android is the default path.")
    InfoCard("Current provider status") { Text(state.privilegeStatus); Text("Availability does not prove that a specific observation or disconnection works.", style = MaterialTheme.typography.bodySmall) }
    InfoCard("Optional privilege") { Text("Read-only neighbor diagnostics may need explicit Shizuku or root authorization. ADB-level Shizuku and root-level Shizuku differ. Automatic disconnect stays unavailable until validated.") }
    InfoCard("Shizuku") { Text(shizuku.description)
        TextButton(onClick = { provider.requestShizukuPermission(); refresh++ }) { Text("Request Shizuku permission") }
        TextButton(onClick = { refresh++ }) { Text("Refresh provider status") }
        OutlinedButton(onClick = { neighbors(PrivilegeMode.SHIZUKU) }, enabled = shizuku.available && !running) { Text("Read neighbor snapshot with Shizuku") }
    }
    InfoCard("Root") { Text(root.description); Text("This explicit action may prompt your installed root manager. It runs fixed read-only commands only.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { neighbors(PrivilegeMode.ROOT) }, enabled = root.available && !running) { Text("Authorize root neighbor snapshot") }
    }
    if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (output.isNotBlank()) InfoCard("Private local neighbor snapshot") { Text(output.take(65536), style = MaterialTheme.typography.bodySmall); Text("Raw addresses remain on this screen and are not included in diagnostics exports.", style = MaterialTheme.typography.labelSmall) }
    }
}

@Composable
private fun LanScreen(hosts: List<LanHost>, busy: Boolean, onDiscover: () -> Unit) = ScreenColumn {
    PageTitle("Authorized LAN inventory", "A brief, optional sweep of your connected Wi-Fi IPv4 subnet. No continuous packet capture.")
    Button(onClick = onDiscover, enabled = !busy) { Text("Start authorized network discovery") }
    Text("Only open TCP ports 80 or 443 are observed. Quiet hosts and other services may not appear. Presence alone is not an intrusion.", style = MaterialTheme.typography.bodySmall)
    if (hosts.isEmpty()) EmptyMessage("No inventory results", "Run a sweep on a network you own or are authorized to inspect.")
    hosts.forEach { host -> InfoCard(host.address) { Detail("Open TCP services", host.services.joinToString()); Text("Observed during this manual sweep", style = MaterialTheme.typography.bodySmall) } }
}

@Composable
private fun AboutScreen() {
    val context = LocalContext.current
    var legalText by remember { mutableStateOf<String?>(null) }
    var legalTitle by remember { mutableStateOf("") }
    ScreenColumn {
    PageTitle("Vox Guardian", "0.1.0 · Experimental local monitoring")
    InfoCard("Privacy") { Text("Observations, trust and history stay on your device. Sensitive storage uses authenticated Android Keystore encryption. No ads, telemetry, cloud account, automatic online updates or proprietary service is required.") }
    InfoCard("Detection limits") { Text("Wireless evidence can be spoofed. Identity is separate from malicious intent. The app cannot determine whether a camera or microphone is recording. Android may restrict scans or stop background execution. Physical-device and battery testing remain required.") }
    InfoCard("Free and open source") {
        Text("Tracker patterns originate from AirGuard under Apache-2.0. Remote ID framing follows OpenDroneID receiver-android under Apache-2.0. AndroidX, Kotlin, Coroutines, Gson and official Shizuku APIs support the implementation.")
        TextButton(onClick = { legalTitle = "Vox Guardian license"; legalText = runCatching { context.assets.open("LICENSE").bufferedReader().use { it.readText() } }.getOrDefault("License is available in the source distribution.") }) { Text("Read application license") }
        TextButton(onClick = { legalTitle = "Third-party notices"; legalText = runCatching { context.assets.open("THIRD_PARTY_NOTICES.md").bufferedReader().use { it.readText() } }.getOrDefault("Notices are available in the source distribution.") }) { Text("Read open-source notices") }
    }
    InfoCard("Defensive scope") { Text("No VPN service, attack transmission, packet capture, continuous GPS, microphone or camera recording. LAN inspection is limited to authorized networks.") }
    }
    legalText?.let { text -> AlertDialog(onDismissRequest = { legalText = null }, title = { Text(legalTitle) }, text = { Text(text, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) }, confirmButton = { TextButton(onClick = { legalText = null }) { Text("Close") } }) }
}

@Composable internal fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
@Composable internal fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) = Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) { Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); content() } }
@Composable internal fun Detail(label: String, value: String) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall) }
@Composable internal fun PageTitle(title: String, description: String) = Column(verticalArrangement = Arrangement.spacedBy(5.dp)) { Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold); Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
@Composable internal fun EmptyMessage(title: String, description: String) = Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
@Composable internal fun Notice(text: String, error: Boolean = false) = Surface(color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp)) { Text(text, Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall) }
@Composable internal fun <T> ChoiceRow(choices: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { choices.forEach { (value, label) -> FilterChip(value == selected, { onSelect(value) }, label = { Text(label) }) } }
@Composable private fun Metric(label: String, value: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) = Card(modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)) { Column(Modifier.padding(16.dp)) { Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold); Text(label, style = MaterialTheme.typography.labelMedium) } }
@Composable private fun SeverityDot(severity: Severity) { val color = when (severity) { Severity.HIGH -> MaterialTheme.colorScheme.error; Severity.MEDIUM -> Color(0xffb16a17); else -> MaterialTheme.colorScheme.primary }; Box(Modifier.size(9.dp).clip(CircleShape).background(color).semantics { contentDescription = "${severity.name.lowercase()} severity" }) }
@Composable private fun ShieldMark(active: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(52.dp).semantics { contentDescription = if (active) "Monitoring active shield" else "Monitoring stopped shield" }) {
        val p = Path().apply { moveTo(size.width * .5f, 2f); lineTo(size.width * .9f, size.height * .18f); lineTo(size.width * .85f, size.height * .58f); quadraticTo(size.width * .78f, size.height * .82f, size.width * .5f, size.height * .97f); quadraticTo(size.width * .22f, size.height * .82f, size.width * .15f, size.height * .58f); lineTo(size.width * .1f, size.height * .18f); close() }
        drawPath(p, color.copy(alpha = .12f)); drawPath(p, color, style = Stroke(2.dp.toPx()))
        if (active) { drawLine(color, Offset(size.width * .31f, size.height * .49f), Offset(size.width * .45f, size.height * .63f), 3.dp.toPx()); drawLine(color, Offset(size.width * .45f, size.height * .63f), Offset(size.width * .71f, size.height * .34f), 3.dp.toPx()) } else drawCircle(color, 3.dp.toPx(), center = Offset(size.width * .5f, size.height * .49f))
    }
}
internal fun timestamp(value: Long) = if (value > 0) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(value)) else "Unavailable"
internal fun ago(value: Long): String { if (value <= 0) return "Not yet observed"; val s = (System.currentTimeMillis() - value).coerceAtLeast(0) / 1000; return when { s < 60 -> "${s}s ago"; s < 3600 -> "${s / 60}m ago"; s < 86400 -> "${s / 3600}h ago"; else -> "${s / 86400}d ago" } }
private fun future(value: Long) = if (value <= 0) "Not scheduled" else if (value <= System.currentTimeMillis()) "Due · Android may delay" else "In ${(value - System.currentTimeMillis()) / 1000} seconds"
private fun readBounded(input: InputStream, limit: Int): ByteArray { val output = ByteArrayOutputStream(); val buffer = ByteArray(8192); while (true) { val count = input.read(buffer); if (count < 0) break; require(output.size() + count <= limit) { "Document exceeds import limit" }; output.write(buffer, 0, count) }; return output.toByteArray() }
private fun trustApplies(entry: TrustEntry, device: DeviceRecord, state: GuardianState): Boolean {
    val now = System.currentTimeMillis()
    val place = if (state.monitoring && now - device.lastSeen in 0..120_000L)
        state.stored.config.locations.firstOrNull { it.id == device.locationId && it.label == state.locationLabel }?.id else null
    return entry.deviceKey == device.key && entry.fingerprint.isNotBlank() && entry.fingerprint == device.fingerprint &&
        (!entry.bonded || device.bonded) && (entry.expiresAt?.let { it > now } != false) &&
        (entry.locationId == null || entry.locationId == place)
}
