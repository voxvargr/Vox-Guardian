# Android Personal Wireless Security & Privacy Monitor

## 1. Project objective

Develop a comprehensive, battery-efficient, free and open-source Android application that combines wireless threat detection, anti-stalking protection, counter-surveillance awareness, connection authenticity verification and network security monitoring into a single application.

The application should replace the need for multiple background security applications by using shared scanning engines and centralized threat analysis.

Prioritize security, privacy, detection accuracy, battery efficiency, modularity and existing open-source code reuse.

## 2. Fundamental requirements

- Fully free and open-source.
- Local-first and offline-capable.
- No advertisements, telemetry, analytics, subscriptions or accounts.
- No proprietary service dependencies.
- Native Android application.
- Support Android 12–17 initially and newer versions when available.
- Full basic functionality without root.
- Optional Shizuku integration.
- Optional root integration, including KernelSU, KernelSU Next, Magisk and APatch.
- Material 3 interface with light, dark and system themes.
- Modular detection architecture.
- Independently configurable detection modules.
- Minimal background battery consumption.
- Compatible with existing VPN applications, including Tailscale.
- Do not occupy Android's VPN slot.
- Do not require Google Play Services for core functionality.
- Automatically resume enabled monitoring after reboot where Android permits.
- Suitable for distribution through GitHub and F-Droid.

## 3. Existing open-source repositories

Before implementing functionality, thoroughly audit the following repositories. Reuse compatible source code, detection signatures, databases, algorithms, tests and architecture whenever practical.

Do not simply combine multiple applications or run their independent scanning services. Consolidate their functionality into shared services.

### AirGuard — primary anti-tracking foundation

https://github.com/seemoo-lab/AirGuard

License: Apache 2.0.

Investigate and reuse:

- Bluetooth tracker identification.
- Anti-stalking algorithms.
- Background scanning.
- Tracker movement correlation.
- Location-based detection.
- Address rotation handling.
- Tracker proximity finding.
- Supported tracker sound activation.
- Battery optimization.
- Notification logic.
- Existing tracker signatures.

Evaluate whether forking AirGuard and expanding its architecture would be more efficient than building a new application.

### BLE-Hound — broad device identification

https://github.com/GH0ST3CH/BLE-Hound

License: MIT.

Investigate and reuse:

- BLE classification.
- Device fingerprinting.
- Tracker identification.
- Smart glasses detection.
- Wireless surveillance hardware signatures.
- Suspicious electronics signatures.
- Drone detection.
- Manufacturer identification.
- RSSI monitoring.
- Whitelist functionality.

Exclude all offensive functionality, Bluetooth spam transmission and attack capabilities.

### Pigtail — behavioral detection

https://github.com/benbaker76/Pigtail

License: MIT.

ESP32-based project; port suitable algorithms and signatures to Kotlin rather than directly importing hardware-specific firmware.

Investigate:

- Bluetooth and Wi-Fi presence monitoring.
- Device persistence scoring.
- Suspicious proximity patterns.
- Tracker identification.
- Smart glasses signatures.
- Surveillance hardware identification.
- Watchlists and ignore lists.
- Device observation history.

### BLE-Scanner — recording equipment identification

https://github.com/BenGeorgie55/BLE-Scanner

License: AGPL 3.0.

ESP32-based project.

Investigate:

- Smart glasses identification.
- Camera signatures.
- Wireless microphone signatures.
- Audio recording equipment signatures.
- Detection databases.
- False-positive mitigation.

Validate signatures independently before enabling alerts.

### Roamer Lens Guard — privacy-focused wearable detection

https://github.com/ManuGrig/roamer-lens-guard

https://roamer.one/lens-guard/

License: Apache 2.0.

Investigate:

- Evidence-based wearable identification.
- Camera-capable device classification.
- Detection confidence.
- Positive and exclusion signatures.
- Encrypted local incident storage.
- Duty-cycled scanning.
- Privacy-preserving evidence exports.
- Hardware validation procedures.

This is a research-stage project. Do not treat its candidate device signatures as verified detections.

### Network Scanner — local network discovery

https://github.com/usamaiqb/network-scanner

License: GPL 3.0.

Investigate:

- Local network discovery.
- Shizuku integration.
- Root integration.
- ARP table access.
- IP-to-MAC address mapping.
- Local device identification.
- Hostname resolution.
- Network inventory and service identification.

### WiFiAnalyzer — Wi-Fi scanning

https://github.com/VREMSoftwareDevelopment/WiFiAnalyzer

License: GPL 3.0.

Investigate:

- Wi-Fi scan result processing.
- Access point identification.
- Security protocol identification.
- BSSID monitoring.
- Wi-Fi frequency and channel information.
- Vendor identification.
- Signal strength monitoring.
- Android Wi-Fi scan restrictions.

### OpenDroneID — drone detection

https://github.com/opendroneid/receiver-android

License: Apache 2.0.

Investigate:

- Bluetooth Remote ID reception.
- Wi-Fi Remote ID reception.
- Wi-Fi NAN support.
- Remote ID message parsing.
- Hardware compatibility.

### Shizuku API

https://github.com/RikkaApps/Shizuku-API

https://github.com/RikkaApps/Shizuku

Use the official API for optional privileged functionality.

### Source reuse requirements

- Audit all repository licenses and third-party dependencies before importing code.
- Preserve copyright notices and attribution.
- Maintain a THIRD_PARTY_NOTICES file.
- Record the originating repository, commit, files and license for imported functionality.
- Independently verify detection databases and their licensing.
- Prefer compatible permissively licensed implementations when equivalent functionality exists.
- Do not introduce licensing conflicts.
- Select a final FOSS license after completing the compatibility audit.
- Remove unnecessary analytics, research telemetry, offensive tools and external service dependencies from reused components.

## 4. Unified scanning architecture

Create one centralized observation and scanning service.

All detection modules must consume observations from this shared service rather than initiate independent scans.

Architecture:

Android system events and existing scan results → Observation engine → Adaptive scan scheduler → Device identification → Behavioral analysis → Threat detection → Whitelist evaluation → Action handler → Notifications and local history.

Support observations from:

- Bluetooth Low Energy.
- Bluetooth Classic discovery and connection events.
- Wi-Fi scan results.
- Wi-Fi connection events.
- Local network state.
- Passive location updates.
- Low-power motion sensors.
- Supported privileged system events.
- Optional physical connection monitoring.

Normalize and deduplicate observations before forwarding them to detection modules.

## 5. Reuse existing Android system scans

Battery efficiency is a major priority.

### Bluetooth

- Use SCAN_MODE_OPPORTUNISTIC where appropriate.
- Receive available results from existing BLE scans.
- Use hardware-offloaded filtering when supported.
- Batch scan results to reduce processor wakeups.
- Initiate independent scans only when existing observations are insufficient.
- Separate filtered known-device detection from broader unknown-device discovery.
- Account for screen-off scanning restrictions.
- Monitor Bluetooth Classic connection events without continuously initiating discovery.

### Wi-Fi

- Listen for SCAN_RESULTS_AVAILABLE_ACTION.
- Reuse successful system-generated Wi-Fi scan results.
- Access cached scan results and evaluate their freshness.
- Respect Android scan throttling.
- Only request additional scans when necessary.

### Location and motion

- Prefer passive Android location updates.
- Use trusted Wi-Fi networks as location context.
- Use low-power motion detection where available.
- Support configurable geofences.
- Avoid continuous GPS usage.
- Clearly distinguish unavailable, stale and approximate location information.

Official Android references:

https://developer.android.com/reference/android/bluetooth/le/ScanSettings

https://developer.android.com/develop/connectivity/bluetooth/ble/background

https://developer.android.com/develop/connectivity/wifi/wifi-scan

https://developer.android.com/reference/android/bluetooth/BluetoothDevice

## 6. Adaptive scanning and trusted locations

Allow users to define:

- Home.
- Work.
- Custom trusted locations.
- Trusted Wi-Fi networks.
- Location-specific whitelists.
- Geofence radius.
- Individual scan frequency per location.

Suggested default intervals for supplemental scans:

| Environment | Interval |
|---|---:|
| Home | 15 minutes |
| Work | 10 minutes |
| Other trusted locations | 10 minutes |
| Unfamiliar location | 2 minutes |
| Walking | 1 minute |
| Driving | 2 minutes |
| Suspicious device detected | 15 seconds temporarily |
| Manual security sweep | High-frequency scanning |

All intervals must be configurable.

These intervals represent scheduling targets, not guaranteed Android execution times.

Opportunistic scanning should remain available in every enabled monitoring context.

Additional requirements:

- Trusted locations reduce scanning frequency but never disable protection automatically.
- Connection-authenticity checks execute immediately upon connection events, regardless of location.
- Temporarily increase scanning when suspicious activity is detected.
- Return to normal intervals after a configurable timeout.
- Reduce scanning when stationary.
- Increase scanning when significant movement occurs.
- Allow per-location overrides.
- Use configurable scan window durations.
- Prevent excessive scan registration and restart cycles.
- Display actual scan coverage and scheduling delays.

## 7. Bluetooth security and privacy modules

Every module must have an independent enable/disable toggle, a short description and an applicable configurable response action.

### Tracker detection

Support identification of:

- Apple AirTags.
- Apple Find My accessories.
- Google Find Hub trackers.
- Samsung Galaxy SmartTags.
- Tile trackers.
- Chipolo.
- Pebblebee.
- Moto Tag.
- Tracking-enabled earbuds.
- Other documented Bluetooth tracking devices.

Distinguish between ordinary tracker presence and suspicious tracking behavior.

### Unknown device following detection

Identify unfamiliar devices repeatedly accompanying the user.

Evaluate:

- Time observed.
- Number of independent sightings.
- Changes in user location.
- Distance traveled.
- Signal strength trends.
- Persistence.
- Repeated encounters.
- Device identity confidence.
- Possible address rotation.
- Trusted-location exceptions.

Avoid treating devices observed only in crowded public locations as confirmed threats.

### Stationary surveillance awareness

Identify suspicious devices repeatedly appearing near trusted locations.

Compare observations against established local baselines.

Detect newly appearing devices, persistent unfamiliar devices and unusual changes in observation patterns.

### Recording-capable device detection

Support evidence-based identification of:

- Ray-Ban Meta glasses.
- Oakley Meta glasses.
- Snap Spectacles.
- Other smart glasses.
- Camera-equipped AI wearables.
- Camera-equipped pendants.
- Bluetooth-enabled cameras.
- Wireless microphones.
- Portable recording hardware.

Never claim that a detected device is actively recording unless reliable, independently validated evidence supports that claim.

### Suspicious wireless hardware detection

Maintain optional awareness rules for:

- Known Bluetooth-enabled skimmer patterns.
- Wireless keylogging hardware.
- Flipper Zero.
- Programmable Bluetooth development hardware.
- Bluetooth-enabled GPS and vehicle trackers.
- Bluetooth-enabled OBD-II tracking hardware.
- Commercial tracking beacons.
- Other documented suspicious wireless electronics.

Device ownership or presence alone is not evidence of malicious activity. Generic development boards must not automatically trigger high-severity warnings.

### Bluetooth impersonation detection

When connecting or reconnecting to saved or paired devices, compare their current identities against stored trusted profiles.

Where available, evaluate:

- Device name.
- Bonded identity.
- Bluetooth identity address.
- Manufacturer data.
- Service UUIDs.
- Service data.
- Supported profiles.
- Pairing and bonding status.
- Authentication failures.
- Encryption status.
- Unexpected changes in device capabilities.
- Missing encryption keys.
- Duplicate advertisements.

Monitor Android ACTION_KEY_MISSING on supported versions.

Cryptographic bonding evidence must take precedence over device names and spoofable fingerprints.

### Additional Bluetooth monitoring

Include independently configurable checks for:

- Unexpected pairing attempts.
- Repeated reconnection attempts.
- Unexpected Bluetooth keyboards and mice.
- Unexpected HID connections.
- Bluetooth discoverability changes.
- Unexpected contacts or messages sharing profiles.
- Unauthorized tethering.
- Unexpected audio profile activation.
- Bluetooth security downgrades.
- Abnormal advertisement flooding.
- Bluetooth pairing spam.
- Bluetooth being unexpectedly enabled or disabled.

Implement only checks supported by actual platform capabilities.

### Device proximity finder

Provide a manual Bluetooth device locator using:

- Live RSSI.
- Smoothed signal strength.
- Signal strength history.
- Configurable audible proximity feedback.
- Supported, user-initiated tracker sound activation.

Do not present RSSI estimates as precise physical distances.

## 8. Wi-Fi and network security modules

### Wi-Fi Evil Twin detection

Create a trusted identity profile for approved wireless networks.

Compare newly established connections using available attributes:

- SSID.
- BSSID.
- Security protocol.
- Authentication method.
- Router identity.
- Gateway address.
- Gateway MAC address.
- DHCP information.
- DNS configuration.
- Network capabilities.
- Wi-Fi band.
- Geographic context.
- Enterprise certificate validation where accessible.

Support multiple approved BSSIDs for mesh networks, extenders and enterprise access points.

Do not automatically trust unfamiliar access points solely because their SSID matches.

### Network security downgrade detection

Monitor:

- WPA3 to WPA2 transitions.
- Encrypted to open network transitions.
- Unexpected authentication method changes.
- Other supported security downgrades.

Account for legitimate transition-mode networks.

### Local network intrusion awareness

Include optional monitoring for:

- ARP spoofing indicators.
- Gateway impersonation.
- Unexpected IP-to-MAC mapping changes.
- Rogue DHCP indicators.
- Unexpected IPv6 router advertisements or gateway changes.
- Unfamiliar local network devices.
- Newly appearing local services.
- Unexpected network proxy configuration.
- DNS configuration changes.
- Potential DNS hijacking indicators.

Only perform active local network discovery on networks the user owns or is authorized to inspect.

Avoid continuous packet capture.

### Connection privacy monitoring

Include:

- Unexpected VPN disconnection.
- Unexpected VPN activation.
- Private DNS configuration changes.
- Encrypted DNS availability changes.
- Unexpected captive portals.
- Open or unencrypted network connections.
- Permanent hardware MAC use instead of randomized MAC use.
- Unexpected network changes.
- Unexpected hotspot activation.
- Unfamiliar devices connected to the user's hotspot.
- Unexpected tethering activity.

### Wi-Fi behavioral monitoring

Include:

- Repeated unfamiliar mobile hotspots across unrelated locations.
- Potential wireless following patterns.
- Suspicious access point identity duplication.
- Potential deauthentication indicators.

Treat unexplained disconnects as anomalies, not proof of deauthentication attacks. Advanced detection requires suitable hardware or validated privileged interfaces.

## 9. Additional physical and wireless security

Create a separate optional settings section for:

- Unexpected USB data connections.
- Unexpected USB keyboard or mouse connections.
- Supported USB security-state changes.
- Wireless debugging activation.
- Unexpected USB debugging changes.
- Drone Remote ID detection.
- Supported NFC security events.
- Trusted CA certificate changes.
- Unexpected changes to wireless system settings.

Do not require microphone access, continuous audio recording or camera permissions for core monitoring.

Mark unsupported or hardware-dependent modules appropriately.

## 10. Individual detection controls

Do not create global protection levels, security presets or mandatory protection profiles.

Instead, every detection module should contain:

- Feature name.
- Short description.
- Enable/disable toggle.
- Saved response action.
- Optional advanced configuration.
- Permission or capability requirements.
- Detection status.

Available response actions:

### Notify

- Record the event.
- Display a notification.
- Explain what triggered the detection.
- Show confidence and relevant evidence.
- Offer appropriate user actions.

### Ask

Display a notification allowing the user to choose an applicable response:

- Ignore this event.
- Temporarily ignore the device.
- Add to whitelist.
- Disconnect.
- Inspect details.
- Start proximity finding.

Where pre-connection blocking is unavailable, clearly indicate that the connection has already occurred.

### Disconnect

- Disconnect the applicable connection from the user's phone.
- Log the action.
- Notify the user.
- Prevent rapid disconnect/reconnect loops.
- Require sufficient detection confidence.
- Never silently disable critical connectivity.

Only offer Disconnect where a connection exists and the required system capabilities are available.

For passive observations of nearby devices, offer Notify or Ask only.

Default to Notify or Ask. Automatic disconnection must be explicitly enabled by the user.

## 11. Intelligent whitelist system

Support:

- Global device whitelist.
- Location-specific device whitelist.
- Temporary whitelist.
- Network whitelist.
- Trusted access point list.
- Paired Bluetooth device suggestions.
- Trusted VPN identities.
- User-defined device labels.
- Per-module exceptions.
- Optional expiration dates.

Whitelisting must not depend solely on MAC addresses or device names.

Where technically appropriate, use combinations of:

- Bonded device identity.
- Manufacturer data.
- Protocol-specific identifiers.
- Service information.
- Device fingerprints.
- User-confirmed trust relationships.

Whitelisting suppresses ordinary detection alerts but must not suppress enabled impersonation, authentication or security downgrade checks.

A location-whitelisted device may still trigger following alerts if it begins accompanying the user outside that location.

Automatic baseline learning must not automatically grant permanent trust.

## 12. Device identification and threat scoring

Maintain separate confidence values for:

- Device identity.
- Device capabilities.
- Suspicious behavior.
- Connection authenticity.
- Detection reliability.

Use evidence classifications such as:

- Verified.
- Probable.
- Possible.
- Unknown.

Do not confuse a high-confidence device identification with high-confidence malicious intent.

Combine independent observations where appropriate.

Example:

An unknown Bluetooth device and an unfamiliar mobile hotspot repeatedly appear across several unrelated locations.

Record a correlated wireless following event, but explain that the observations do not prove coordination or malicious activity.

Prevent false positives using:

- Minimum observation requirements.
- Time thresholds.
- Geographic separation.
- Known-location baselines.
- Common-device exclusions.
- Address randomization handling.
- Duplicate event consolidation.
- Detection cooldowns.
- Hysteresis.
- User feedback.

## 13. Root and Shizuku integration

Implement privileged functionality as optional capability providers, not separate application versions.

### Standard Android provider

Use documented Android APIs wherever possible.

This must remain the default operating path.

### Shizuku provider

Where validated, investigate:

- Additional connection information.
- ARP and neighbor table access.
- Privileged system diagnostics.
- Additional Bluetooth and Wi-Fi state information.
- Supported connection disconnection commands.
- Additional saved-network information.
- Additional system-state monitoring.

Distinguish between ADB-level Shizuku and root-level Shizuku.

### Root provider

Support common root environments, including KernelSU and KernelSU Next.

Investigate:

- More detailed Bluetooth authentication events.
- Additional Bluetooth stack diagnostics.
- Reusing system Bluetooth observations.
- Additional Wi-Fi and network diagnostics.
- Kernel neighbor table monitoring.
- Supported targeted connection disconnection.
- Improved background reliability.
- Additional security configuration monitoring.

Root access must not be used unnecessarily.

Do not:

- Disable SELinux.
- Modify Bluetooth firmware.
- Disable Android authentication protections.
- Extract saved Wi-Fi passwords or Bluetooth encryption keys.
- Continuously record HCI logs.
- Enable persistent packet capture.
- Automatically enable wireless debugging.
- Introduce unrestricted privileged shell execution.

Use narrowly scoped, validated privileged operations.

Prefer read-only integrations and event subscriptions.

If optional system-level hooks are necessary, implement them separately with explicit user consent, compatibility checks and a safe removal process.

Benchmark whether privileged scan integration actually reduces battery consumption before making it a recommended configuration.

## 14. Battery optimization

Prioritize:

- Existing system scan reuse.
- Opportunistic BLE scanning.
- Hardware-assisted filtering.
- Batched scan processing.
- Adaptive scan scheduling.
- Cached observations.
- Motion-aware scanning.
- Event-driven connection monitoring.
- Efficient database writes.
- Automatic data expiration.
- Deduplication.
- Minimal background processor wakeups.
- No permanent CPU wakelocks.
- No continuous GPS.
- No unnecessary network requests.

Provide an internal diagnostics screen containing:

- System-generated scan results received.
- Independently initiated scans.
- Scan duration.
- Scan coverage.
- Detection processing time.
- Background execution time.
- Location update frequency.
- Available battery consumption measurements.
- Scan throttling events.
- Permission failures.
- Service interruptions.

Measure battery overhead over controlled 24-hour and 72-hour tests.

Initial performance goal: no more than approximately two percentage points of additional battery consumption per 24 hours under typical adaptive-monitoring conditions.

This is an optimization target, not a guaranteed result.

## 15. User interface

### Dashboard

Display:

- Monitoring status.
- Current trusted or unfamiliar location.
- Connected Bluetooth devices.
- Connected Wi-Fi network.
- Recent suspicious events.
- Active detection modules.
- Last successful scan.
- Battery and scanning statistics.
- Root and Shizuku availability.
- Manual security sweep button.

### Bluetooth section

Display enabled detection features, nearby classified devices, connection security and individual module configuration.

### Network section

Display Wi-Fi authenticity information, nearby access points, local network monitoring and individual module configuration.

### Additional security section

Display USB, NFC, drone, debugging and other supported monitoring controls.

### Devices section

Provide:

- Nearby devices.
- Known devices.
- Unknown devices.
- Connected devices.
- Suspicious observations.
- Watchlisted devices.
- Whitelisted devices.
- Device details.
- Signal strength graphs.
- Observation history.

### Trusted locations section

Allow users to configure locations, network associations, scan intervals, exceptions and baselines.

### History section

Provide:

- Security timeline.
- Detection history.
- Connection history.
- Actions taken.
- Whitelist changes.
- Filterable events.
- Optional offline location visualization.
- Evidence exports.

### Settings section

Include:

- Bluetooth.
- Network.
- Additional security.
- Scanning and battery.
- Trusted locations.
- Whitelists.
- Notifications.
- Permissions.
- Root and Shizuku.
- Detection database.
- Privacy and storage.
- Import and export.
- Diagnostics.
- About and open-source licenses.

### Quick Settings tile

Allow configurable access to:

- Start or stop monitoring.
- Start a manual security sweep.
- Open the dashboard.

## 16. Manual security sweep

Provide a user-initiated mode that temporarily increases scan coverage.

Include:

- Bluetooth tracker detection.
- Nearby Bluetooth devices.
- Recording-capable devices.
- Suspicious wireless hardware.
- Nearby Wi-Fi access points.
- Current network authenticity checks.
- Supported drone detection.
- Optional authorized local network discovery.

Allow configurable duration.

Automatically restore normal scanning settings when finished.

## 17. Privacy and data storage

- Store observations locally.
- Encrypt sensitive security history using Android Keystore-backed encryption.
- Minimize retained device identifiers.
- Use locally keyed pseudonymous identifiers where practical.
- Never upload location or device observation history.
- No cloud synchronization by default.
- Allow users to disable location history independently.
- Support configurable retention.
- Allow complete local data deletion.
- Encrypt settings backups.
- Exclude sensitive databases from unencrypted Android backups.
- Redact sensitive identifiers from diagnostic logs.
- Require explicit user initiation for evidence exports.

Suggested retention defaults:

- Routine observations: 7 days.
- Suspicious events: 30 days.
- Explicitly saved evidence: until manually deleted.
- Trusted device identities: until removed.

## 18. Detection signature database

Create a versioned, extensible local signature database.

Support:

- Manufacturer IDs.
- Service UUIDs.
- Service data.
- Manufacturer payload patterns.
- Advertised names.
- Wi-Fi fingerprints.
- Vendor identifiers.
- Positive matching rules.
- Exclusion rules.
- Behavioral requirements.
- Confidence levels.
- Source attribution.
- Hardware validation status.
- Firmware compatibility.
- Minimum matching requirements.

Allow:

- Custom detection rules.
- Manual database imports.
- Manual exports.
- Optional signed database updates.
- Update rollback.
- Disabling individual rules.
- Reporting false positives locally.

Database updates must contain data only, not executable code.

Keep all automatic network updates disabled by default.

## 19. Suggested technical architecture

Preferred stack:

- Kotlin.
- Jetpack Compose.
- Material 3.
- Kotlin Coroutines.
- StateFlow and Flow.
- Room database.
- DataStore.
- Android Keystore.
- WorkManager for deferrable maintenance.
- Foreground services where legitimately required.
- PendingIntent-based BLE scanning where suitable.
- Gradle Kotlin DSL.

Suggested module structure:

- app
- core-model
- core-observation
- core-scanner
- core-scheduler
- core-database
- core-security
- core-privacy
- core-signatures
- core-notifications
- core-actions
- core-whitelist
- core-location
- core-diagnostics
- detector-trackers
- detector-following
- detector-wearables
- detector-bluetooth-security
- detector-wifi-security
- detector-network
- detector-physical-security
- detector-drone
- provider-android
- provider-shizuku
- provider-root
- ui-dashboard
- ui-settings
- ui-devices
- ui-history

Do not overengineer the initial implementation. Combine closely related modules when appropriate while maintaining clear boundaries.

Every detector should consume normalized observations through a common interface.

No individual detector should independently control wireless scanning.

## 20. Development milestones

### Milestone 0 — Research and feasibility

- Clone and audit referenced repositories.
- Review code quality and licenses.
- Determine whether AirGuard is a suitable base.
- Identify reusable components.
- Create a feature capability matrix.
- Determine Android-version-specific restrictions.
- Define standard, Shizuku and root capabilities.
- Produce a concrete implementation plan.

### Milestone 1 — Application foundation

- Application interface.
- Settings persistence.
- Permission management.
- Unified scanning engine.
- Opportunistic Bluetooth scanning.
- Existing Wi-Fi scan reuse.
- Device inventory.
- Local database.
- Basic whitelist.
- Trusted locations.
- Adaptive scheduling.
- Scanning diagnostics.

### Milestone 2 — Anti-tracking and surveillance awareness

- Known tracker detection.
- Unknown device following detection.
- Stationary surveillance awareness.
- Smart glasses detection.
- Recording hardware classification.
- Suspicious hardware identification.
- Proximity finder.
- Threat scoring.
- Notification actions.

### Milestone 3 — Connection and network security

- Bluetooth impersonation checks.
- Bluetooth authentication monitoring.
- Wi-Fi Evil Twin detection.
- Network security downgrade detection.
- DNS and proxy monitoring.
- VPN monitoring.
- Local network inventory.
- Supported ARP and gateway monitoring.
- Individual response actions.

### Milestone 4 — Privileged enhancements

- Shizuku provider.
- Root provider.
- Additional system diagnostics.
- Supported automatic disconnection.
- Privileged network observations.
- Bluetooth event integration feasibility.
- Compatibility testing.
- Battery impact comparison.

### Milestone 5 — Additional monitoring

- USB security.
- Debugging monitoring.
- Drone Remote ID.
- Supported NFC monitoring.
- Certificate changes.
- Hotspot monitoring.
- Additional wireless security checks.

### Milestone 6 — Refinement and distribution

- Battery optimization.
- False-positive testing.
- Security audit.
- Accessibility testing.
- Evidence exports.
- Encrypted backups.
- Signed detection database updates.
- Documentation.
- GitHub releases.
- F-Droid preparation.

## 21. Testing requirements

Test:

- Rooted and non-rooted Android devices.
- Shizuku with ADB and root privileges.
- KernelSU and KernelSU Next.
- Android versions 12–17.
- Bluetooth enabled and disabled.
- Wi-Fi enabled and disabled.
- Screen-off operation.
- Doze and battery saver.
- Background process termination.
- Reboot recovery.
- Permission revocation.
- Randomized device addresses.
- Known Bluetooth trackers.
- Normal Bluetooth accessories.
- Crowded public environments.
- Trusted locations.
- Legitimate mesh network roaming.
- Controlled impersonation scenarios on owned equipment.
- VPN compatibility.
- Tailscale compatibility.
- Database corruption recovery.
- Malformed Bluetooth advertisements.
- Malformed signature imports.
- Automatic disconnection safeguards.

Include automated unit tests and integration tests with synthetic observations.

Use controlled hardware testing before marking detection signatures verified.

Maintain a capability matrix identifying each feature as verified, experimental, partially supported, unavailable or planned.

Do not represent simulated functionality as working hardware detection.

## 22. Explicitly excluded functionality

Do not expand the application into:

- Antivirus software.
- General malware scanning.
- A VPN.
- A firewall.
- An ad blocker.
- An Android debloating utility.
- Continuous packet capture.
- Continuous GPS tracking.
- Cloud surveillance.
- Bluetooth or Wi-Fi attack tools.
- Wireless jamming.
- Deauthentication transmission.
- Bluetooth spam transmission.
- Password cracking.
- Unauthorized access to third-party devices.

The purpose is defensive monitoring of the user's own connections and privacy awareness of observable wireless activity.

## 23. Coding agent instructions

Before writing substantial amounts of new code:

1. Inspect all existing project files.
2. Audit the provided open-source repositories.
3. Identify reusable implementations.
4. Establish license compatibility.
5. Select the most practical foundation.
6. Document the architectural decisions.
7. Identify technical limitations.
8. Begin implementing the milestones.

Do not reinvent proven functionality without a documented reason.

Work autonomously through implementation, compilation, testing and debugging.

Make reasonable implementation decisions without repeatedly requesting approval for minor details.

Ask for clarification only when an unresolved decision substantially affects security, licensing, privacy or fundamental project direction.

Maintain:

- README.md
- AGENTS.md
- ARCHITECTURE.md
- ROADMAP.md
- CHANGELOG.md
- SECURITY.md
- PRIVACY.md
- THREAT_MODEL.md
- CAPABILITY_MATRIX.md
- THIRD_PARTY_NOTICES.md
- TESTING.md

Keep documentation synchronized with actual implementation.

Build installable debug APKs at each major milestone.

Never claim a feature works unless it has been implemented and appropriately tested.

The final goal is a reliable, unified, battery-efficient personal wireless intrusion detection and counter-surveillance awareness application for Android.
