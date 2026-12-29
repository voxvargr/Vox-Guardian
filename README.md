# Vox Guardian

An Apache-2.0 native Android personal wireless privacy monitor. One shared observation pipeline supports Bluetooth tracker awareness, repeated-accompaniment analysis, connection identity checks, network changes and optional physical-device events. Kotlin, Compose and Material 3; Android 12 minimum.

This is a development build. Hardware signatures, full Android 12–17 compatibility, root-manager compatibility and 24/72-hour battery targets must pass the physical test plan before production acceptance. See `CAPABILITY_MATRIX.md` and `TESTING.md`. Presence does not establish stalking, recording or malicious intent.

## Build

Install a JDK 17+, Android SDK platform 35, platform-tools and build-tools. Set `ANDROID_HOME` and `JAVA_HOME`, then run:

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug --console=plain
```

The APK is `app/build/outputs/apk/debug/app-debug.apk`. Debug signing is for testing. Release signing credentials are deliberately not stored in the repository. Gradle dependency downloads require connectivity on the first build; monitoring does not require an account, Google Play Services or a cloud service.

## Use

Grant Nearby devices, notifications and location permissions from the app. Wi-Fi observations require enabled Android location services. Start monitoring from the dashboard; a persistent notification provides Stop. The app receives filtered opportunistic BLE observations and system Wi-Fi results, and schedules bounded additional BLE windows. Android can delay scanning, stop the process or withhold radio results; diagnostics report registered scans, actual results and failures.

Each detection module has its own toggle and Notify/Ask action. By default, only MEDIUM/HIGH findings notify; ordinary tracker sightings and other INFO/LOW observations stay in local history. Enable routine notifications separately for a module if wanted. Repeated findings update one active card per module and device/scope silently; increased severity can alert again. A device notification's **Add to whitelist** action opens a confirmation dialog; Cancel leaves trust unchanged.

Configure trusted devices, explicitly approved network BSSIDs and trusted places yourself. An SSID match never grants trust. Authentication and downgrade alerts remain active for whitelisted devices. Passive accurate location requires separate background-location permission; location history is disabled by default. No continuous GPS is requested.

Manual sweeps and the proximity finder temporarily increase BLE scanning. RSSI is shown as a trend, never a precise distance. Sound activation is an experimental, user-requested DULT operation and requires a device exposing the exact supported service. Authorized LAN inventory requires per-run consent and is limited to TCP 80/443 on a directly connected /24–/30 Wi-Fi subnet; it does not enumerate every device or prove intrusion.

Shizuku and root are optional read-only diagnostic providers. Root access is requested only when the user explicitly requests a root neighbor snapshot. No unrestricted shell, password/key extraction, persistent capture or automatic disconnection is provided. No VPN slot is occupied, so existing VPNs can continue operating; physical Tailscale acceptance is pending.

## Privacy and source

Local history is AES-GCM encrypted with Android Keystore. Identifiers are locally keyed pseudonyms. Sensitive Android backups are disabled. Evidence/diagnostic exports are explicit and redacted; encrypted backups require a passphrase. No ads, analytics, telemetry, accounts, automatic network database updates or proprietary services. Read `PRIVACY.md`, `SECURITY.md` and `THREAT_MODEL.md`.

The requested upstream sources were inspected and pinned in `docs/UPSTREAM_AUDIT.md`. Only reviewed permissive protocol material and dependencies are reused; `THIRD_PARTY_NOTICES.md` records provenance. GPL/AGPL reference apps are not bundled. The complete original brief is preserved in `docs/SPEC.md`.
