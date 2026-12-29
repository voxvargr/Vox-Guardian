# Notification review — 2026-12-06

The supplied diagnostics and evidence exports were reviewed to investigate repeated notifications after about a week of use. The requested behavior is to notify about untrusted repeated accompaniment and suspicious findings, while keeping routine nearby-device observations quiet.

## Export findings

The evidence export contains 105 retained events from November 27, 2026, 18:27 CST through December 6, 11:54 CST.

| Module | Count | Severity |
|---|---:|---|
| Known trackers | 73 | INFO |
| Repeated Wi-Fi encounters | 17 | MEDIUM |
| Repeated accompaniment | 1 | MEDIUM |
| Bluetooth identity changes | 1 | HIGH |
| DNS/proxy changes | 4 | LOW |
| Advertisement bursts | 5 | LOW |
| Bluetooth state changes | 4 | INFO |

All 73 tracker sightings have UNKNOWN behavior confidence. Their presence and possible/probable identity do not establish following or malicious intent. Across the export, 78 events have UNKNOWN behavior and 27 have POSSIBLE behavior.

The 17 Wi-Fi encounter records share one pseudonymous reference. They span November 29, 09:15 CST through December 6, 10:11 CST; the shortest interval is approximately 30 minutes 24 seconds. Four same-reference tracker pairs are only 7–16 milliseconds apart. Three Bluetooth state records occur within 3 milliseconds, and three advertisement-burst records within 137 milliseconds. These repeats support investigating event handling and notification presentation without identifying any device as malicious.

The single HIGH Bluetooth identity finding has PROBABLE authenticity confidence. Its underlying evidence is redacted, so this review cannot determine its cause. It shares a device reference and timestamp with the one Bluetooth accompaniment finding.

The diagnostic session starts December 4, 08:14 CST, approximately 51 hours 40 minutes before export. It reports 23,360 BLE results, 9,233 Wi-Fi results, 11,665 duplicates, eight stale results, 393 location updates, and zero recorded failures or interruptions. This shorter session does not establish uninterrupted monitoring across the entire evidence period. A 74% to 75% charge-level change cannot measure battery consumption.

## Source update

- Enabled modules notify for MEDIUM/HIGH findings by default. Routine INFO/LOW findings remain in local history; each module can opt into routine notifications.
- Repeated findings use a stable notification tag per module and device/scope. An active card updates silently at the same severity; escalation can alert again. After dismissal, a later eligible finding may create a new card and alert.
- Device notifications include **Add to whitelist**. It opens a confirmation dialog before saving; Cancel saves nothing. Confirmation rejects missing or changed device fingerprints and stale event references. Ordinary whitelist suppression continues to leave authenticity and downgrade findings eligible.
- Fresh Wi-Fi scans now retain a composite of the exact SSID and normalized advertised capabilities, matched alongside the exact local AP identity key for explicit whitelist exceptions. Previously ordinary Wi-Fi scans had blank fingerprints and could not match trust. Missing SSID/capabilities clears that evidence; channel and signal changes do not alter it. This spoofable profile does not authenticate an AP, approve a trusted-network profile or merge addresses.
- Detector evidence, shared scanning ownership, freshness checks and encrypted storage retain their existing boundaries. Notification filtering does not make unknown observations safe or promote experimental signatures to hardware-verified status.

## Verification limits

The exports identify format v1 and Android API 37, but omit app version/code, APK hash, signer, whitelist entries, per-module actions/routine notification preferences, cooldown settings and notification delivery results. Retained event counts therefore do not equal confirmed Android notification counts, and the installed build cannot be matched to this checkout from these exports alone.

Build, all 130 JVM tests and lint passed. Full instrumentation passed all 19 tests on explicitly selected `VoxGuardian_API37` (Android 17/API 37, `emulator-5580`), including the posted notification's confirmation action and cancellation/stale-identity cases. An initial dialog callback-ordering bug was caught and fixed before that successful full rerun. Detailed logs and the artifact hash are recorded in `TESTING.md`.

Physical notification behavior, OEM background survival, hardware detection and multi-day battery acceptance remain unverified. No physical device was installed or modified during this review.
