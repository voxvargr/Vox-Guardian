# Android platform feasibility

Research date: 2026-11-26. These are platform capabilities and implementation constraints, not evidence that the app has passed physical-device tests. See the current capability matrix for implemented status.

## Android versions and local tools

Android 12 is API 31/32; 13 is 33; 14 is 34; 15 is 35; 16 is 36; 17 is 37. Android 17 is released. Sources: [API levels](https://developer.android.com/guide/topics/manifest/uses-sdk-element), [Android 17 announcement](https://developer.android.com/blog/posts/android-17-is-here).

The local SDK is `F:\AndroidSdk`. Installed platforms found during research: 34, 35, 36, 37.0, 37.2. Images include 31, 36 and 37.0. `android-37.0/source.properties` identifies a non-preview API 37.0 platform. Java is `F:\Android\jbr`. The emulator executable is `F:\AndroidSdk\emulator\emulator.exe`. No ADB device was attached at initial inspection. An existing API36 AOSP AVD belongs to FootageManager; use a separate Guardian AVD for destructive tests.

Minimum SDK 31 is suitable. Compiling against 35 does not establish Android 17 compatibility; future OS runs and newer public event availability must be tested separately. An eventual target 37 change needs the new local-network runtime permission for active LAN operations. Do not request that permission while targeting <=36. Source: [local network protections](https://developer.android.com/privacy-and-security/local-network-permission).

## Shared scans and execution

Use one owner for Android callbacks and scan lifecycle. Detectors consume observations only. BLE opportunistic mode observes scans started by other clients and offers no coverage guarantee. Keep the actual success/result time, requested scan window, interruptions, and observation age distinct. Hardware batching and filters depend on controller support. An empty or generic filter must not be presented as known-device hardware filtering. Source: [ScanSettings](https://developer.android.com/reference/android/bluetooth/le/ScanSettings).

Unfiltered BLE callback scans stop with screen off. Explicit meaningful manufacturer/service filters are necessary for the filtered path. A `PendingIntent` scan can wake a process for matching advertisements; a callback scan dies with its process. Neither implies unrestricted background execution. Source: [BluetoothLeScanner](https://developer.android.com/reference/android/bluetooth/le/BluetoothLeScanner), [background BLE](https://developer.android.com/develop/connectivity/bluetooth/ble/background).

Android 12+ limits background foreground-service launches. Start monitoring from a visible activity or explicit notification/tile user action. Boot is an exemption subject to service-type and permission restrictions. Handle denied launch and missing prerequisites by displaying a paused state; a sticky return value does not guarantee recovery. Source: [FGS launch restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start).

Android 14+ requires the declared service type and its permission. `connectedDevice` requires at least one documented prerequisite, for example granted `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`, and describes external-device interaction. Pure BLE background work should evaluate the scan API alternative. A location FGS has additional permission and while-in-use constraints. The foreground notification must remain truthful about gaps. Source: [service types](https://developer.android.com/develop/background-work/services/fgs/service-types).

Android 15 prohibits boot launches for dataSync, camera, mediaPlayback, phoneCall, mediaProjection and microphone types; connectedDevice is not in that list. This is not a guarantee against OEM restrictions, force-stop, battery restriction, or revoked permissions. Source: [Android 15 FGS restrictions](https://developer.android.com/about/versions/15/behavior-changes-15).

Reuse `SCAN_RESULTS_AVAILABLE_ACTION` and require `EXTRA_RESULTS_UPDATED` before counting a completed fresh scan. Cached result timestamps must be checked against monotonic time, not wall-clock time. On modern Android, scan access needs fine location and location services even where nearby-Wi-Fi permission covers other operations. Foreground/background scan throttling prevents minute-level guaranteed Wi-Fi scheduling. Source: [Wi-Fi scan guide](https://developer.android.com/develop/connectivity/wifi/wifi-scan).

Do not assert `neverForLocation` for Bluetooth if observations are used to infer location context or following behavior. That assertion can filter some beacon results. Request sensitive permissions in context and allow the user to retain non-location modules. Source: [Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions).

## Connection evidence and safe actions

`BluetoothDevice.ACTION_KEY_MISSING` is public on API36+ with Bluetooth connect permission. It reports failed encryption-key establishment and can also follow factory reset, bond removal, or rare address collision. Record a security anomaly, not proven impersonation. Lower OS versions do not supply equivalent ordinary-app evidence. Paired identity is stronger than a name but an advertisement fingerprint is spoofable. Source: [BluetoothDevice](https://developer.android.com/reference/android/bluetooth/BluetoothDevice).

Ordinary apps targeting API29+ cannot disconnect arbitrary Wi-Fi with `WifiManager.disconnect()`; it always fails outside documented privileged/owner exemptions. The API36 suggestion-specific blocking operation only controls a connection suggested by that app. Do not offer working automatic disconnect without a validated provider and an existing applicable connection. Standard response can open Android connection settings. Source: [WifiManager](https://developer.android.com/reference/android/net/wifi/WifiManager).

Default network callbacks observe the network that applies to this app, which can be VPN. Track physical Wi-Fi with a separate callback if needed. Unregister callbacks on shutdown. Presence of VPN transport does not cryptographically identify Tailscale or another vendor. Source: [network state](https://developer.android.com/develop/connectivity/network-ops/reading-network-state), [ConnectivityManager](https://developer.android.com/reference/android/net/ConnectivityManager).

LinkProperties exposes DNS addresses, default routes, DHCP-server information where available, HTTP proxy, and private-DNS state. A private-DNS change is configuration evidence; it does not verify all traffic uses encrypted DNS or prove hijacking. Source: [LinkProperties](https://developer.android.com/reference/android/net/LinkProperties).

## Additional security feasibility

| Feature | Standard Android evidence | Limit and privileged research |
|---|---|---|
| USB host hardware | Current UsbManager device list; attachment activity intent and detached broadcast; interface classes permit HID awareness | USB host metadata is not general USB data-role/security state. No automatic permission to communicate with attached device. |
| Debugging | Public global developer-options state where available | Current public ADB_ENABLED contract returns zero for third-party apps; do not translate zero into Disabled. Wireless ADB key is non-SDK. Shizuku/root read must be version-validated. |
| NFC | Adapter state changes | No general passive monitoring of other apps' NFC exchanges. Foreground reader/dispatch APIs are not global security-event taps. |
| CA trust | TRUST_STORE_CHANGED broadcast | A changed store does not establish malicious CA, nor prove a certificate installed by another user/profile. |
| Hotspot/tethering | Limited public state depending on API/permission | Connected-client enumeration and global tethering control are restricted; label unavailable unless a tested provider supplies them. |
| ARP/IPv6/DHCP | LinkProperties route/DHCP changes | Reading arbitrary neighbor tables and validated IP-to-MAC mappings is restricted. Route changes alone do not prove spoofing or rogue DHCP. |
| Remote ID | Parse supported BLE advertisements when actually received | BLE capability does not imply Wi-Fi NAN reception; controller/firmware/API and parser validation remain necessary. |

Sources: [UsbManager](https://developer.android.com/reference/android/hardware/usb/UsbManager), [Settings.Global](https://developer.android.com/reference/android/provider/Settings.Global), [NfcAdapter](https://developer.android.com/reference/android/nfc/NfcAdapter), [KeyChain](https://developer.android.com/reference/android/security/KeyChain). These constrain the table; provider validation still determines actual app support.

## Optional privilege boundaries

Official Shizuku API distinguishes server UID 2000 (ADB) from UID 0 (root). Binder must be alive, permission granted, and service API compatible before a request. Shizuku availability alone grants no feature. ADB privileges differ by Android/OEM/SELinux; user service code is not a normal app context. Use typed allowlisted operations rather than a shell command field. Source: [official Shizuku API guide](https://github.com/RikkaApps/Shizuku-API).

For root managers, test the operation rather than assuming the manager brand proves access. Read-only `id` and neighbor-table snapshots can form a bounded probe if explicitly initiated. Do not disable SELinux, dump keys, capture HCI continuously, or enable debugging. Version-specific disconnect requires postcondition verification, confidence thresholds, cooldown, visible notification and explicit per-module opt-in. No privileged scan battery benefit is established without paired measurements.

## Acceptance language

Synthetic unit tests prove detector logic under supplied input. Emulator tests prove lifecycle/UI behavior only for that image. Physical trackers, screen-off scan delivery, Shizuku/root variants, VPN compatibility and 24/72-hour battery impact require their own recorded tests. Until those exist, mark experimental or unverified. Names/manufacturer IDs alone never prove recording or malicious intent.
