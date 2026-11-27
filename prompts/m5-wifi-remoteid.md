# ROLE
Senior Android engineer on Vox Guardian. Production Kotlin, no questions, DECISIONS comment per file.

# TARGET (verbatim from the real codebase)
Function `readWifi(updated: Boolean)` in app/.../MonitoringService.kt currently:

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
            }
            repo.update { it.copy(diagnostics = it.diagnostics.copy(wifiResults = it.diagnostics.wifiResults + fresh,
                systemWifiBatches = it.diagnostics.systemWifiBatches + if (updated) 1 else 0,
                staleResults = it.diagnostics.staleResults + stale,
                lastScan = if (fresh > 0) System.currentTimeMillis() else it.diagnostics.lastScan)) }
        } catch (_: SecurityException) { diagnostic("Wi-Fi results require location permission and enabled location services", true) }
        catch (_: Exception) { diagnostic("Wi-Fi scan results are unavailable", true) }
    }

# ENGINE FACTS (verified in real source)
- Drone detection path in GuardianEngine.consume, runs ONLY for ObservationSource.BLE observations:
    val remote = obs.serviceData.entries.firstOrNull { it.key.equals(SignatureDatabase.uuid("fffa"), true) }?.value?.let(RemoteIdParser::parseServiceData).orEmpty()
    if (remote.isNotEmpty()) candidates += event(obs, ModuleId.DRONE, ...)
- SignatureDatabase.uuid("fffa") == "0000fffa-0000-1000-8000-00805f9b34fb"
- RemoteIdParser.parseServiceData(data) contract (verified):
    data.size >= 27, data[0]==0x0d, message = data.copyOfRange(2, size),
    single-message path: parseMessage(message.take(25)),
    pack path: message[0] high nibble==0xf, message[1]==25, message[2]=count, then count*25 bytes.
  parseMessage(bytes) contract: bytes.size==25, bytes[0] high nibble must be 0, version =
  bytes[0] and 0xf in 1..2, idType = bytes[1] ushr 4 in 1..4, identifier = bytes[2..21] ASCII.
- WifiRemoteIdParser (core module) on API 33+: WifiRemoteIdParser.parseInformationElement(e.id, e.bytes)
  returns List<RemoteIdBasicId>. ScanResult.informationElements: List<InformationElement> with
  fields id and bytes. Gate everything with if (Build.VERSION.SDK_INT >= 33).
- RemoteIdBasicId(identifier: String, idType: Int, aircraftType: Int, protocolVersion: Int).

# TASK
Emit the COMPLETE modified readWifi function that additionally, per access point, parses
Wi-Fi vendor information elements for drone Remote ID and emits drone observations the engine
already understands. Requirements:
- After the existing per-AP observe call, if Build.VERSION.SDK_INT >= 33:
  iterate r.informationElements; for each ie, val drones = WifiRemoteIdParser.parseInformationElement(ie.id, ie.bytes)
  if drones.isNotEmpty(): re-encode the parsed list into ONE concatenated 0x0d-framed byte array
  the engine can parse:
    out = byteArrayOf(0x0d) + byteArrayOf(counter) + all 25-byte messages concatenated
    each message: m[0] = (protocolVersion and 0x0f).toByte(), m[1] = ((idType shl 4) or aircraftType).toByte(),
    m[2..21] = identifier US-ASCII truncated/padded to 20 bytes, m[22..24] = 0
  Cap the total at 253 bytes (drop whole messages that would overflow; require at least one fits).
  Then repo.observe a SECOND GuardianObservation with source = ObservationSource.BLE,
  timestamp = System.currentTimeMillis() - age, address = the SAME pseudonymized wifi BSSID,
  rssi = r.level, serviceData = mapOf("0000fffa-0000-1000-8000-00805f9b34fb" to encoded),
  location = freshLocation(). Do NOT set event/name/bonded/connected.
- Wrap the new block in its own runCatching so a malformed IE never breaks the Wi-Fi loop;
  on failure call diagnostic("A malformed drone advertisement was rejected", true).
- Keep everything else in the function EXACTLY as it is (diagnostics counters untouched).
- DECISIONS comment (short) above the function stating: re-encoding is lossless for Basic ID
  content, Wi-Fi beacon Remote ID availability depends on device support, no proximity claim.

# OUTPUT
ONE fenced kotlin block: the complete modified readWifi function only. No other output.
