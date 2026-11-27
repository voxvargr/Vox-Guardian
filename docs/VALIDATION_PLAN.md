# Validation plan

Planning date: 2026-11-26. This file lists required work; it is not a passed-test report.

## Automated checks

- Compile the installable debug APK and run lint and domain unit tests.
- Feed malformed/truncated advertisement and Remote ID bytes; reject out-of-bounds payloads without dropping the engine.
- Verify normalization and deduplication include source and relevant payload, with bounded memory.
- Test independent module disable, saved Notify/Ask responses, cooldowns, retention and whitelist expiry/location scope.
- Test that whitelist never suppresses enabled authentication, impersonation or downgrade checks.
- Require independent sightings, sufficient elapsed time and geographically separated accurate contexts before following alerts. Crowd/stationary/duplicate observations must not count as travel.
- Test mesh BSSID approval, security transition mode, redacted/null network attributes, cached scan age, clock changes and permission denial.
- Test encrypted-file round trip, wrong-key/tampered-file recovery, import bounds, no executable rules, backup/export explicit initiation and deletion.

## Emulator checks

Use a dedicated Guardian AVD. Available local images at initial inspection include API31, 36, and 37.0; no physical device was attached. API32/33/34/35 require additional images or physical hardware before claiming the complete version matrix.

1. Fresh install; open every screen in light/dark/system theme and large font.
2. Decline every runtime permission; no crash, no false Monitoring success.
3. Grant Bluetooth/location/notifications in context; start/stop repeatedly; no duplicate registrations or FGS failure.
4. Revoke permissions while running; state updates and security exception is handled.
5. Manual sweep ends after the configured duration and restores adaptive behavior, including after navigation.
6. Rotate/recreate activity, background, kill process, restart and reboot; verify persisted enabled state and report interruptions honestly.
7. Force-stop requires manual relaunch; document this Android behavior, do not claim automatic recovery.
8. Toggle simulated Wi-Fi/network availability; cached scans remain labeled stale.
9. Export evidence and encrypted backup through document picker; cancel gracefully; do not silently share to external apps.
10. Clear local data; stop active collectors before deleting identifiers/history and verify encrypted preferences reset.

## Physical device matrix

Record OS/build, model, radio firmware, app hash, provider UID, permission state and test date for every run. Use only equipment and networks authorized by the tester.

| Test | Required equipment/evidence |
|---|---|
| Tracker identity | Real AirTag, Find My accessory, Find Hub tracker and Samsung/Tile families supported by rules; record observed bytes and firmware without publishing sensitive identifiers |
| False positives | Normal audio/HID/medical/fitness accessories, development boards and crowded public traces with privacy-preserving consent |
| Following | Controlled travel with tracker; minimum duration/separation met; comparator device stays at home; rotation treated as uncertainty |
| Wearables/recording hardware | Hardware/model/firmware and both positive and exclusion traces before Verified status; recording state must remain Unknown without validated evidence |
| Screen off/Doze | Measured delivered results and scan window times, battery saver and OEM restricted/unrestricted modes |
| Authenticity | Owned accessory reset/bond removal; missing-key signal is anomaly; name spoof cannot override cryptographic evidence |
| Network identity | Owned mesh, transition WPA2/3, explicit new BSSID approval, open downgrade, DNS/proxy changes and normal DHCP renewals |
| VPN | Tailscale and another existing VPN remain connected while Guardian scans; Guardian has no VPN service |
| Providers | Shizuku ADB UID2000 and root UID0; Magisk, KernelSU, KernelSU Next and APatch independently; denial/revocation and server death |
| Physical events | USB host HID versus charge/data-role changes; CA store notification; NFC on/off; supported debugging readings only |
| Drone | Known valid BLE Remote ID packet capture from owned transmitter; malformed, unsupported Wi-Fi/NAN and no nearby transmitter |

## Battery protocol

Use matching phone/OS/app settings, location context, battery health, screen time, connectivity and environmental radios. Run monitor-off control and monitor-on adaptive periods for 24 hours and 72 hours; repeat paired conditions. Record charge delta and system battery attribution together with scan windows, processing time and coverage. Do not extrapolate emulator power to a physical-phone percentage. The roughly two-percentage-point additional daily battery target remains unverified until controlled runs pass.

## Release gate

Provide APK SHA-256, reproducible commands, automated results and current capability matrix. Keep unfinished provider features unavailable and research signatures experimental. GitHub publication/F-Droid submission and signing-key custody require an actual release workflow; a local APK is not a published release. External independent security review and long-term battery acceptance remain separately recorded evidence.
