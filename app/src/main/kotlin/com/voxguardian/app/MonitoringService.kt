@file:Suppress("DEPRECATION")
package com.voxguardian.app

import android.Manifest
import android.app.*
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.*
import android.content.pm.PackageManager
import android.hardware.*
import android.hardware.usb.UsbManager
import android.location.*
import android.net.*
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.*
import android.security.KeyChain
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.voxguardian.core.model.*
import com.voxguardian.core.observation.AdaptiveScanScheduler
import com.voxguardian.core.observation.SignatureDatabase
import com.voxguardian.core.observation.WifiRemoteIdParser
import com.voxguardian.core.model.RemoteIdBasicId
import kotlinx.coroutines.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Only this service owns radios. Detectors receive normalized, locally pseudonymized observations. */
class MonitoringService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val repo by lazy { guardian() }
    private val bluetooth by lazy { getSystemService(BluetoothManager::class.java) }
    private val wifi by lazy { applicationContext.getSystemService(WifiManager::class.java) }
    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    private var scanner: BluetoothLeScanner? = null
    private var scanning = false
    private var registered = false
    private var receiverRegistered = false
    private var networkRegistered = false
    private var lastRegistration = 0L
    private var lastWifiRequest = 0L
    private var scanStart = 0L
    private var lastMovement = 0L
    private var movement = Movement.UNKNOWN
    private var suspiciousUntil = 0L
    private var sweepUntil = 0L
    private var findKey: String? = null
    private var audibleFind = false
    private var lastTone = 0L
    private var location: LocationFix? = null
    private var loop: Job? = null
    private var windowJob: Job? = null
    private var gatt: BluetoothGatt? = null
    @Volatile private var stopping = false
    private var lastPassiveAttempt = 0L
    private val radioDevices = ConcurrentHashMap<String, BluetoothDevice>()
    private val handler = Handler(Looper.getMainLooper())
    private val permission get() = ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED

    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        currentService = this
        createChannels()
        try { startForeground(ONGOING_ID, ongoing("Starting monitoring")) }
        catch (_: Exception) { repo.update { it.copy(statusMessage = "Android denied the monitoring service. Open the app and grant permissions.") }; stopSelf(); return }
        scope.launch {
            while (!repo.ready) delay(50)
            ensureActive()
            if (stopping) return@launch
            if (repo.state.value.storageError != null) { stopSelf(); return@launch }
            repo.edit { it.copy(monitoringRequested = true) }
            repo.update { it.copy(monitoring = true, diagnostics = it.diagnostics.copy(startedAt = System.currentTimeMillis(), batteryStartPercent = battery(), batteryNowPercent = battery())) }
            repo.onEvent = { event -> if (event.severity.ordinal >= Severity.MEDIUM.ordinal) suspiciousUntil = System.currentTimeMillis() + repo.state.value.stored.config.scan.suspiciousTimeoutSeconds * 1000L; notifyEvent(event) } // Ordinary INFO/LOW findings never accelerate scanning
            handler.post { registerSources() }
            loop = launch { scanLoop() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> { stopping = true; repo.edit { it.copy(monitoringRequested = false) }; stopSelf(); return START_NOT_STICKY }
            SWEEP -> { sweepUntil = System.currentTimeMillis() + repo.state.value.stored.config.scan.sweepDurationSeconds * 1000L; repo.update { it.copy(sweepUntil = sweepUntil) } }
            FIND -> { findKey = intent.getStringExtra("key"); audibleFind = intent.getBooleanExtra("audible", false); sweepUntil = if (findKey == null) 0 else System.currentTimeMillis() + 120_000; repo.update { it.copy(sweepUntil = sweepUntil) } }
            SOUND -> handler.post { soundTracker(intent.getStringExtra("key")) }
        }
        return START_STICKY
    }

    private var lastSystemEventKey: String = ""
    private var lastSystemEventAt: Long = 0

    /** Collapses duplicate system broadcasts (one adapter toggle fires several) into one observation. */
    private fun systemEvent(kind: String, prev: Int, cur: Int, extra: String? = null) {
        val key = "$kind:$prev->$cur"
        val now = SystemClock.elapsedRealtime()
        if (key == lastSystemEventKey && now - lastSystemEventAt < 2000L) { lastSystemEventAt = now; return }
        lastSystemEventKey = key
        lastSystemEventAt = now
        repo.observe(GuardianObservation(ObservationSource.SYSTEM, event = kind,
            attributes = buildMap { put("from", prev.toString()); put("to", cur.toString()); extra?.let { put("detail", it) } }))
    }

    /** Human-readable state names; consumed by export v2 (next chunk). */
    @Suppress("unused")
    private fun stateName(kind: String, value: Int): String = when (kind) {
        "adapter_power" -> when (value) {
            BluetoothAdapter.STATE_OFF -> "off"
            BluetoothAdapter.STATE_TURNING_ON -> "turning on"
            BluetoothAdapter.STATE_ON -> "on"
            BluetoothAdapter.STATE_TURNING_OFF -> "turning off"
            else -> "unknown"
        }
        "discoverability" -> when (value) {
            BluetoothAdapter.SCAN_MODE_NONE -> "not discoverable"
            BluetoothAdapter.SCAN_MODE_CONNECTABLE -> "connectable"
            BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE -> "connectable and discoverable"
            else -> "unknown"
        }
        else -> "unknown"
    }

    private fun battery(): Int? = runCatching {        registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { i ->
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (scale > 0) i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale else null
        }
    }.getOrNull()

    private fun diagnostic(message: String, failure: Boolean = false) = repo.update { s ->
        s.copy(statusMessage = message, diagnostics = s.diagnostics.copy(message = message, failures = s.diagnostics.failures + if (failure) 1 else 0))
    }

    private val passiveCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = receiveBle(result)
        override fun onBatchScanResults(results: MutableList<ScanResult>) { results.forEach(::receiveBle) }
        override fun onScanFailed(errorCode: Int) { registered = false; diagnostic("Opportunistic BLE registration failed ($errorCode)", true) }
    }
    private val activeCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = receiveBle(result)
        override fun onBatchScanResults(results: MutableList<ScanResult>) { results.forEach(::receiveBle) }
        override fun onScanFailed(errorCode: Int) { scanning = false; diagnostic("Supplemental BLE scan failed ($errorCode)", true) }
    }

    private fun receiveBle(result: ScanResult) {
        val age = (SystemClock.elapsedRealtimeNanos() - result.timestampNanos) / 1_000_000L
        if (age !in 0..120_000) { repo.update { it.copy(diagnostics = it.diagnostics.copy(staleResults = it.diagnostics.staleResults + 1)) }; return }
        scope.launch {
            try {
                val record = result.scanRecord
                val address = repo.vault.pseudonym("bt", result.device.address)
                val data = mutableMapOf<Int, ByteArray>()
                record?.manufacturerSpecificData?.let { m -> for (i in 0 until m.size()) data[m.keyAt(i)] = m.valueAt(i) }
                val o = GuardianObservation(ObservationSource.BLE, System.currentTimeMillis() - age,
                    address = address, name = record?.deviceName, rssi = result.rssi,
                    manufacturerData = data, serviceUuids = record?.serviceUuids?.map { it.toString() }?.toSet() ?: emptySet(),
                    serviceData = record?.serviceData?.mapKeys { it.key.toString() } ?: emptyMap(),
                    bonded = result.device.bondState == BluetoothDevice.BOND_BONDED, location = freshLocation())
                repo.observe(o)
                repo.state.value.devices.firstOrNull { it.address == address && it.source != ObservationSource.WIFI }?.let {
                    radioDevices[it.key] = result.device
                    if (audibleFind && findKey == it.key) {
                        val interval = if (result.rssi > -55) 500 else if (result.rssi > -75) 1200 else 2500
                        if (SystemClock.elapsedRealtime() - lastTone > interval) {
                            lastTone = SystemClock.elapsedRealtime()
                            runCatching { android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 20).let { tone ->
                                tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 60)
                                handler.postDelayed({ tone.release() }, 100)
                            } }
                        }
                    }
                }
                repo.update { it.copy(diagnostics = it.diagnostics.copy(bleResults = it.diagnostics.bleResults + 1, lastScan = System.currentTimeMillis())) }
            } catch (_: SecurityException) { diagnostic("Bluetooth permission was revoked", true) }
            catch (_: Exception) { diagnostic("A malformed BLE observation was rejected", true) }
        }
    }

    private fun freshLocation(): LocationFix? = location?.takeIf { it.usable(System.currentTimeMillis()) }

    // DECISIONS: must stay aligned with SignatureDatabase.bundledRules() service-UUID and manufacturer-ID
    // rules; name-prefix rules (Flipper/ESP32) are deliberately absent — not hardware-filterable.
    private fun knownFilters(): List<ScanFilter> = listOf("feed", "fe33", "fa25", "fd5a", "feaa", "fffa", "fd69").map {
        ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString("0000$it-0000-1000-8000-00805f9b34fb")).build()
    } + ScanFilter.Builder().setManufacturerData(0x004c, byteArrayOf(0x12), byteArrayOf(0xff.toByte())).build() +
        listOf(0x01AB, 0x0D53, 0x03C2).map { ScanFilter.Builder().setManufacturerData(it, byteArrayOf(), byteArrayOf()).build() }

    private fun registerPassive() {
        if (stopping || registered || !permission || SystemClock.elapsedRealtime() - lastPassiveAttempt < 30_000L) return
        lastPassiveAttempt = SystemClock.elapsedRealtime()
        try {
            scanner = bluetooth.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner
            scanner?.let { s ->
                s.startScan(knownFilters(), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_OPPORTUNISTIC)
                    .setReportDelay(5000).build(), passiveCallback)
                registered = true
            }
            repo.update { it.copy(diagnostics = it.diagnostics.copy(opportunisticRegistered = registered)) }
        } catch (_: SecurityException) { diagnostic("Bluetooth permission was revoked; scanning paused", true) }
        catch (_: Exception) { diagnostic("BLE unavailable or permission missing", true) }
    }

    private suspend fun scanLoop() {
        var next = 0L
        while (scope.isActive) {
            if (stopping || repo.state.value.storageError != null) {
                handler.post { stopRadios(); stopSelf() }
                return
            }
            val now = System.currentTimeMillis()
            if (!permission) {
                handler.post { stopRadios() }
                diagnostic("Nearby devices permission required; radio scanning paused")
                delay(15_000); continue
            }
            handler.post { registerPassive() }
            val state = repo.state.value
            val loc = state.stored.config.locations.firstOrNull { it.id == state.locationLabel } ?: state.stored.config.locations.firstOrNull { it.label == state.locationLabel }
            if (lastMovement > 0 && now - lastMovement > 300_000 && movement == Movement.WALKING) movement = Movement.STATIONARY
            val decision = AdaptiveScanScheduler.decide(state.stored.config.scan, movement, loc, now, suspiciousUntil, sweepUntil)
            if ((now >= next || now < sweepUntil) && !scanning && now - lastRegistration >= 30_000L) {
                val window = if (now < sweepUntil) minOf(60, ((sweepUntil - now) / 1000).toInt().coerceAtLeast(3)) else decision.windowSeconds
                handler.post { startWindow(window, now < sweepUntil) }
                next = now + maxOf(30, decision.intervalSeconds) * 1000L
                if (now < sweepUntil) next = now + (window + 5) * 1000L
            }
            if (sweepUntil > 0 && now >= sweepUntil) { sweepUntil = 0; findKey = null; repo.update { it.copy(sweepUntil = 0) } }
            repo.update { it.copy(diagnostics = it.diagnostics.copy(nextScan = next, scheduleReason = decision.reason, batteryNowPercent = battery())) }
            delay(5000)
        }
    }

    private fun startWindow(seconds: Int, sweep: Boolean) {
        if (stopping || scanning || !permission) return
        try {
            val s = scanner ?: bluetooth.adapter?.bluetoothLeScanner ?: return
            lastRegistration = System.currentTimeMillis()
            scanning = true
            scanStart = SystemClock.elapsedRealtime()
            windowSeconds = seconds.coerceIn(3, 60)
            // DECISIONS: stop timer is scheduled BEFORE the Wi-Fi request; a Wi-Fi failure
            // can no longer leave an open BLE window. Overruns surface via statusMessage
            // (lateWindows) rather than a diagnostics model change.
            windowJob = scope.launch { delay(windowSeconds * 1000L); handler.post { stopWindow() } }
            s.startScan(emptyList(), ScanSettings.Builder().setScanMode(if (sweep) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_LOW_POWER)
                .setReportDelay(if (sweep) 0 else 5000).build(), activeCallback)
            scanner = s
            repo.update { it.copy(diagnostics = it.diagnostics.copy(supplementalScans = it.diagnostics.supplementalScans + 1, windowActive = true)) }
            if (sweep && System.currentTimeMillis() - lastWifiRequest > 120_000) {
                lastWifiRequest = System.currentTimeMillis()
                runCatching {
                    wifi.startScan()
                }.onFailure {
                    diagnostic("Wi-Fi scan request was throttled or unavailable; cached results remain visible, the window timer is unaffected", true)
                }
            }
        } catch (_: SecurityException) { diagnostic("Bluetooth or Wi-Fi permission was revoked", true) }
        catch (_: Exception) { diagnostic("Supplemental scan unavailable", true) }
    }

    private var windowSeconds = 10
    private var lateWindows = 0

    private fun stopWindow() {
        if (!scanning) return
        try { scanner?.flushPendingScanResults(activeCallback); scanner?.stopScan(activeCallback) }
        catch (_: SecurityException) { /* Revocation is allowed; release local state below. */ }
        scanning = false
        val duration = SystemClock.elapsedRealtime() - scanStart
        if (duration - windowSeconds * 1000L > 5_000L) {
            lateWindows++
            diagnostic("A supplemental scan window overran its configured length (total overruns: $lateWindows)")
        }
        repo.update { it.copy(diagnostics = it.diagnostics.copy(scanMillis = it.diagnostics.scanMillis + duration, windowActive = false)) }
    }

    private fun stopRadios() {
        stopWindow()
        try { scanner?.stopScan(passiveCallback) }
        catch (_: SecurityException) { /* Android already revoked access. */ }
        registered = false
        repo.update { it.copy(diagnostics = it.diagnostics.copy(opportunisticRegistered = false)) }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            scope.launch {
                when (intent.action) {
                    WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> readWifi(intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false))
                    WifiManager.NETWORK_STATE_CHANGED_ACTION -> readNetwork()
                    BluetoothAdapter.ACTION_STATE_CHANGED -> {
                        val p = intent.getIntExtra(BluetoothAdapter.EXTRA_PREVIOUS_STATE, -1)
                        val c = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)
                        systemEvent("adapter_power", p, c)
                        handler.post { stopRadios(); registerPassive() }
                    }
                    BluetoothAdapter.ACTION_SCAN_MODE_CHANGED -> {
                        val p = intent.getIntExtra(BluetoothAdapter.EXTRA_PREVIOUS_STATE, -1)
                        val c = intent.getIntExtra(BluetoothAdapter.EXTRA_SCAN_MODE, -1)
                        systemEvent("discoverability", p, c)
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                        val d = intent.getParcelableExtra<android.hardware.usb.UsbDevice>(UsbManager.EXTRA_DEVICE)
                        repo.observe(GuardianObservation(ObservationSource.SYSTEM, name = d?.productName?.take(100), event = "usb_attached",
                            attributes = mapOf("class" to (d?.deviceClass ?: -1).toString(), "input" to (d?.let { (0 until it.interfaceCount).any { i -> it.getInterface(i).interfaceClass == 3 } } ?: false).toString())))
                    }
                    KeyChain.ACTION_TRUST_STORE_CHANGED -> repo.observe(GuardianObservation(ObservationSource.SYSTEM, event = "certificate_changed"))
                    else -> bluetoothEvent(intent)
                }
            }
        }
    }

    private fun bluetoothEvent(i: Intent) {
        try {
            val device = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
            val address = repo.vault.pseudonym("bt", device.address)
            val event = when (i.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> "connected"
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> "disconnected"
                BluetoothDevice.ACTION_PAIRING_REQUEST -> "pairing_request"
                "android.bluetooth.device.action.KEY_MISSING" -> if (Build.VERSION.SDK_INT >= 36) "key_missing" else return
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (i.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, 0) == BluetoothDevice.BOND_BONDED && device.bondState == BluetoothDevice.BOND_NONE) "bond_lost" else "bond_changed"
                BluetoothDevice.ACTION_FOUND -> "found"
                else -> return
            }
            repo.observe(GuardianObservation(ObservationSource.BLUETOOTH_CLASSIC, address = address, name = device.name?.take(100),
                bonded = device.bondState == BluetoothDevice.BOND_BONDED, connected = event == "connected", event = event,
                serviceUuids = device.uuids?.map { it.toString() }?.toSet() ?: emptySet(), location = freshLocation()))
            repo.state.value.devices.firstOrNull { it.address == address }?.let { radioDevices[it.key] = device }
        } catch (_: SecurityException) { diagnostic("Bluetooth connection permission was revoked", true) }
        catch (_: Exception) { diagnostic("Bluetooth connection event details unavailable", true) }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) { scope.launch { readNetwork() } }
        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) { scope.launch { readNetwork() } }
        override fun onLost(network: Network) { scope.launch { delay(500); readNetwork() } }
    }

    private fun readNetwork() {
        try {
            val all = connectivity.allNetworks
            val active = connectivity.activeNetwork
            val activeCaps = active?.let { connectivity.getNetworkCapabilities(it) }
            val wifiNet = all.firstOrNull { connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
            val wifiCaps = wifiNet?.let { connectivity.getNetworkCapabilities(it) }
            val info = wifiCaps?.transportInfo as? WifiInfo ?: wifi.connectionInfo
            val links = active?.let { connectivity.getLinkProperties(it) }
            val wifiLinks = wifiNet?.let { connectivity.getLinkProperties(it) }
            val ssid = info?.ssid?.trim('"')?.takeIf { it != "<unknown ssid>" }
            val bssid = info?.bssid?.takeIf { it != "02:00:00:00:00:00" }?.let { repo.vault.pseudonym("wifi", it) }
            val n = NetworkSnapshot(ssid, bssid, security(info?.currentSecurityType),
                gateway = wifiLinks?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null }?.gateway?.hostAddress,
                dns = links?.dnsServers?.mapNotNull { it.hostAddress }?.toSet() ?: emptySet(),
                proxy = links?.httpProxy?.let { "${it.host}:${it.port}" },
                vpnActive = all.any { connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true },
                privateDnsActive = links?.isPrivateDnsActive,
                captivePortal = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
                connected = active != null, transport = if (wifiNet != null) "Wi-Fi" else if (active == null) "Offline" else "Other network", bandMhz = info?.frequency?.takeIf { it > 0 })
            repo.observe(GuardianObservation(ObservationSource.NETWORK, network = n, location = freshLocation()))
            updateLocationLabel()
        } catch (_: Exception) { diagnostic("Network identity details unavailable", true) }
    }

    private fun security(type: Int?) = when (type) {
        WifiInfo.SECURITY_TYPE_OPEN -> NetworkSecurity.OPEN
        WifiInfo.SECURITY_TYPE_WEP -> NetworkSecurity.WEP
        WifiInfo.SECURITY_TYPE_PSK -> NetworkSecurity.WPA2
        WifiInfo.SECURITY_TYPE_SAE -> NetworkSecurity.WPA3
        WifiInfo.SECURITY_TYPE_OWE -> NetworkSecurity.ENHANCED_OPEN
        WifiInfo.SECURITY_TYPE_EAP, WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE, WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> NetworkSecurity.ENTERPRISE
        else -> NetworkSecurity.UNKNOWN
    }

    private fun readWifi(updated: Boolean) {
        try {
            val results = wifi.scanResults
            val nowElapsed = SystemClock.elapsedRealtime()
            var fresh = 0L; var stale = 0L
            results.forEach { r ->
                val age = nowElapsed - r.timestamp / 1000L
                if (age !in 0..120_000) { stale++; return@forEach }
                fresh++
                repo.observe(GuardianObservation(ObservationSource.WIFI, System.currentTimeMillis() - age,
                    address = repo.vault.pseudonym("wifi", r.BSSID), name = r.SSID?.take(100), rssi = r.level,
                    location = freshLocation(), attributes = mapOf("capabilities" to r.capabilities.take(200), "frequency" to r.frequency.toString())))
                // DECISIONS: Wi-Fi beacon Remote ID (API 33+). Re-encoding is lossless for Basic ID
                // content; beacon/ NAN reception depends on device and drone support; no proximity claim.
                if (Build.VERSION.SDK_INT >= 33) {
                    runCatching {
                        val drones = mutableListOf<RemoteIdBasicId>()
                        r.informationElements.forEach { ie ->
                            drones += WifiRemoteIdParser.parseInformationElement(ie.id, ie.bytes)
                        }
                        if (drones.isNotEmpty()) {
                            val messages = drones.take(9).map { d ->
                                ByteArray(25).also { m ->
                                    m[0] = (d.protocolVersion and 0x0f).toByte()
                                    m[1] = ((d.idType shl 4) or d.aircraftType).toByte()
                                    val id = d.identifier.toByteArray(Charsets.US_ASCII)
                                    id.copyInto(m, 2, 0, minOf(20, id.size))
                                }
                            }
                            // Single Basic ID: plain frame. Multiple: message-pack framing the
                            // engine's RemoteIdParser accepts (header byte 0xf0, size 25, count).
                            val encoded = if (messages.size == 1)
                                byteArrayOf(0x0d, 0) + messages[0]
                            else
                                byteArrayOf(0x0d, 0, 0xf0.toByte(), 25, messages.size.toByte()) + messages.flatMap { it.toList() }.toByteArray()
                            if (encoded.size <= 253) repo.observe(GuardianObservation(ObservationSource.BLE, System.currentTimeMillis() - age,
                                address = repo.vault.pseudonym("wifi", r.BSSID), rssi = r.level,
                                serviceData = mapOf(SignatureDatabase.uuid("fffa") to encoded), location = freshLocation()))
                        }
                    }.onFailure { diagnostic("A malformed drone advertisement was rejected", true) }
                }
            }
            repo.update { it.copy(diagnostics = it.diagnostics.copy(wifiResults = it.diagnostics.wifiResults + fresh,
                systemWifiBatches = it.diagnostics.systemWifiBatches + if (updated) 1 else 0,
                staleResults = it.diagnostics.staleResults + stale,
                lastScan = if (fresh > 0) System.currentTimeMillis() else it.diagnostics.lastScan)) }
        } catch (_: SecurityException) { diagnostic("Wi-Fi results require location permission and enabled location services", true) }
        catch (_: Exception) { diagnostic("Wi-Fi scan results are unavailable", true) }
    }

    private val locationListener = LocationListener { fix ->
        val age = SystemClock.elapsedRealtimeNanos() - fix.elapsedRealtimeNanos
        location = LocationFix(fix.latitude, fix.longitude, fix.accuracy, System.currentTimeMillis() - age / 1_000_000,
            approximate = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
        if (fix.hasSpeed()) movement = when { fix.speed > 4 -> Movement.DRIVING; fix.speed > 0.5 -> Movement.WALKING; else -> Movement.STATIONARY }
        repo.update { it.copy(location = location, diagnostics = it.diagnostics.copy(locationUpdates = it.diagnostics.locationUpdates + 1)) }
        updateLocationLabel()
    }

    private fun updateLocationLabel() {
        val config = repo.state.value.stored.config
        val matched = config.locations.firstOrNull { p ->
            val validSsid = repo.state.value.network?.let { n -> n.connected && n.transport == "Wi-Fi" && n.security != NetworkSecurity.UNKNOWN &&
                config.networks.any { profile -> profile.ssid == n.ssid && n.bssid in profile.approvedBssids && n.security in profile.allowedSecurity &&
                    (profile.gateway == null || profile.gateway == n.gateway) && (profile.gatewayMac == null || profile.gatewayMac == n.gatewayMac) } &&
                n.ssid in p.networkSsids } == true
            validSsid || (freshLocation()?.let { fix ->
                if (p.latitude == null || p.longitude == null) false else {
                    val d = FloatArray(1); Location.distanceBetween(fix.latitude, fix.longitude, p.latitude!!, p.longitude!!, d)
                    d[0] + fix.accuracyMeters <= p.radiusMeters
                }
            } ?: false)
        }
        repo.update { it.copy(locationLabel = matched?.label ?: "Unfamiliar / unavailable") }
    }

    private val trigger = object : TriggerEventListener() {
        override fun onTrigger(event: TriggerEvent?) {
            lastMovement = System.currentTimeMillis(); movement = Movement.WALKING
            val sensors = getSystemService(SensorManager::class.java)
            sensors.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let { sensors.requestTriggerSensor(this, it) }
        }
    }

    private fun registerSources() {
        if (stopping || !scope.isActive) return
        try {
            val filter = IntentFilter().apply {
                listOf(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION, WifiManager.NETWORK_STATE_CHANGED_ACTION,
                    BluetoothAdapter.ACTION_STATE_CHANGED, BluetoothAdapter.ACTION_SCAN_MODE_CHANGED,
                    BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED,
                    BluetoothDevice.ACTION_PAIRING_REQUEST, BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                    UsbManager.ACTION_USB_DEVICE_ATTACHED, KeyChain.ACTION_TRUST_STORE_CHANGED).forEach(::addAction)
                if (Build.VERSION.SDK_INT >= 36) addAction("android.bluetooth.device.action.KEY_MISSING")
            }
            // Exported is required for broadcasts sent by the Bluetooth stack's separate process.
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
            connectivity.registerNetworkCallback(NetworkRequest.Builder().clearCapabilities().build(), networkCallback)
            networkRegistered = true
            registerPassive()
            runCatching {
                bluetooth.adapter?.bondedDevices?.take(100)?.forEach { d ->
                    scope.launch { repo.observe(GuardianObservation(ObservationSource.BLUETOOTH_CLASSIC,
                        address = repo.vault.pseudonym("bt", d.address), name = d.name?.take(100), bonded = true,
                        serviceUuids = d.uuids?.map { it.toString() }?.toSet() ?: emptySet(), event = "bonded_known")) }
                }
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                getSystemService(LocationManager::class.java).requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 60_000L, 25f, locationListener, Looper.getMainLooper())
            }
            val sensors = getSystemService(SensorManager::class.java)
            sensors.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)?.let { sensors.requestTriggerSensor(trigger, it) }
            scope.launch { readWifi(false); readNetwork() }
        } catch (_: Exception) { diagnostic("Some observation sources could not be registered; check permissions", true) }
    }

    private fun soundTracker(key: String?) {
        val device = key?.let { radioDevices[it] } ?: run { diagnostic("Device must be recently observed before sound activation"); return }
        closeGatt(gatt)
        val serviceId = UUID.fromString("15190001-12f4-c226-88ed-2ac5579f2a85")
        val characteristicId = UUID.fromString("8e0c0001-1d68-fb92-bf61-48377421680e")
        try {
            val session = device.connectGatt(this, false, object : BluetoothGattCallback() {
                override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                    try {
                        if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
                        else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) closeGatt(g)
                    } catch (_: SecurityException) { closeGatt(g); diagnostic("Bluetooth connection permission was revoked", true) }
                }
                override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                    try {
                        val characteristic = if (status == BluetoothGatt.GATT_SUCCESS) g.getService(serviceId)?.getCharacteristic(characteristicId) else null
                        if (characteristic == null) { diagnostic("This device does not expose the supported DULT sound service"); closeGatt(g); return }
                        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                        characteristic.value = byteArrayOf(0x00, 0x03)
                        if (!g.writeCharacteristic(characteristic)) { diagnostic("Tracker sound command was rejected"); closeGatt(g) }
                    } catch (_: SecurityException) { closeGatt(g); diagnostic("Bluetooth connection permission was revoked", true) }
                }
                override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                    diagnostic(if (status == BluetoothGatt.GATT_SUCCESS) "Sound command accepted; listen for the device. Hardware behavior is unverified." else "Tracker rejected the sound command")
                    closeGatt(g)
                }
            }, BluetoothDevice.TRANSPORT_LE)
            gatt = session
            handler.postDelayed({ closeGatt(session); if (gatt === session) gatt = null }, 15_000)
            diagnostic("Connecting for user-requested DULT sound activation")
        } catch (_: SecurityException) { diagnostic("Bluetooth connection permission was revoked", true) }
        catch (_: Exception) { diagnostic("Tracker sound connection unavailable", true) }
    }

    private fun closeGatt(session: BluetoothGatt?) {
        try { session?.disconnect(); session?.close() }
        catch (_: SecurityException) { /* Permission can be revoked during a GATT operation. */ }
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("monitoring", "Monitoring status", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("events", "Security observations", NotificationManager.IMPORTANCE_DEFAULT))
    }
    private fun openIntent() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun ongoing(text: String) = NotificationCompat.Builder(this, "monitoring").setSmallIcon(com.voxguardian.app.R.drawable.ic_guardian)
        .setContentTitle("Vox Guardian monitoring").setContentText(text).setOngoing(true).setContentIntent(openIntent())
        .addAction(0, "Stop", PendingIntent.getService(this, 1, Intent(this, MonitoringService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)).build()
    private fun notifyEvent(event: ThreatEvent) {
        val builder = NotificationCompat.Builder(this, "events").setSmallIcon(com.voxguardian.app.R.drawable.ic_guardian)
            .setContentTitle(event.title).setContentText(event.explanation).setStyle(NotificationCompat.BigTextStyle().bigText(event.explanation))
            .setContentIntent(openIntent()).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(this, "events").setSmallIcon(com.voxguardian.app.R.drawable.ic_guardian)
                .setContentTitle("Vox Guardian").setContentText("Security observation. Unlock to inspect details.").build())
        if (event.action == ResponseAction.ASK) {
            listOf("Ignore event" to "ignore", "Ignore 1 hour" to "temporary", "Whitelist" to "trust").forEachIndexed { i, (label, action) ->
                val fingerprint = repo.state.value.devices.firstOrNull { it.key == event.deviceKey }?.fingerprint
                val pi = PendingIntent.getBroadcast(this, event.id.hashCode() + i, Intent(this, EventActionReceiver::class.java)
                    .setData(Uri.parse("voxguardian://event/${event.id}/$action"))
                    .setAction(action).putExtra("event", event.id).putExtra("key", event.deviceKey).putExtra("fingerprint", fingerprint), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                builder.addAction(NotificationCompat.Action.Builder(0, label, pi).setAuthenticationRequired(true).build())
            }
        }
        runCatching { getSystemService(NotificationManager::class.java).notify(event.id.hashCode(), builder.build()) }
    }

    override fun onDestroy() {
        stopping = true
        if (currentService === this) currentService = null
        handler.removeCallbacksAndMessages(null)
        repo.onEvent = null
        scope.cancel(); windowJob?.cancel(); stopRadios()
        if (receiverRegistered) runCatching { unregisterReceiver(receiver) }
        if (networkRegistered) runCatching { connectivity.unregisterNetworkCallback(networkCallback) }
        runCatching { getSystemService(LocationManager::class.java).removeUpdates(locationListener) }
        runCatching { getSystemService(SensorManager::class.java).cancelTriggerSensor(trigger, null) }
        closeGatt(gatt)
        repo.update { it.copy(monitoring = false, sweepUntil = 0, diagnostics = it.diagnostics.copy(interruptions = it.diagnostics.interruptions + 1, scheduleReason = "Monitoring stopped")) }
        super.onDestroy()
    }

    companion object {
        @Volatile private var currentService: MonitoringService? = null
        private const val ONGOING_ID = 1
        private const val STOP = "guardian.STOP"
        private const val SWEEP = "guardian.SWEEP"
        private const val FIND = "guardian.FIND"
        private const val SOUND = "guardian.SOUND"
        fun start(context: Context) = launch(context, null)
        fun sweep(context: Context) = launch(context, SWEEP)
        fun find(context: Context, key: String?, audible: Boolean = false) = launch(context, FIND, key, audible)
        fun sound(context: Context, key: String) = launch(context, SOUND, key)
        fun stop(context: Context) {
            currentService?.stopping = true
            context.guardian().edit { it.copy(monitoringRequested = false) }
            context.stopService(Intent(context, MonitoringService::class.java))
        }
        private fun launch(context: Context, action: String?, key: String? = null, audible: Boolean = false) {
            try { ContextCompat.startForegroundService(context, Intent(context, MonitoringService::class.java).setAction(action).putExtra("key", key).putExtra("audible", audible)) }
            catch (_: Exception) { context.guardian().update { it.copy(statusMessage = "Android denied background start. Open Vox Guardian and check permissions.") } }
        }
    }
}
