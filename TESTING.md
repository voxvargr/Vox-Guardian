# Testing status

All evidence below refers to recorded outputs in `outputs/` from the sessions that produced
them. Emulator and unit-test results establish software behavior only; hardware validation
items remain open per `ROADMAP.md`.

## Build verification

| Check | Result | Evidence |
|---|---|---|
| `assembleDebug` + `testDebugUnitTest` full pass | PASS (exit 0) | `outputs/verify-after-codex.txt` |
| `assembleDebug testDebugUnitTest lintDebug assembleDebugAndroidTest assembleRelease` | PASS, BUILD SUCCESSFUL | `outputs/final-verification.txt` |
| Release (R8 minified) APK builds | PASS | `outputs/final-verification.txt` |
| Post-session re-verification build | PASS in 16s | `outputs/verify-after-codex.txt` |

## Unit tests

- 83 unit tests passing across `:app`, `:core-model`, `:core-observation`
- Coverage areas: following-detector thresholds, whitelist safeguards, mesh roaming,
  malformed advertisements, cooldown behavior, neighbor parsing, signature signing,
  state validation, observation normalization, Wi-Fi Remote ID parsing

## Instrumented (emulator) tests

| API level | Result | Evidence |
|---|---|---|
| Android 12 (API 31) | OK (10 tests) | `outputs/instrumentation31.txt` |
| Android 16 (API 36) | OK (10 tests) | `outputs/instrumentation36-final.txt` |
| Android 17 (API 37) | OK (10 tests) | `outputs/instrumentation37.txt` |

Instrumented suites: `MonitoringLifecycleTest` (start/sweep/stop lifecycle),
`SecurityStorageTest` (Keystore encryption, tamper rejection, backups, retention,
save-under-load).

## UI verification (in progress — interrupted)

Session ended mid-UI-walkthrough on the API 36 emulator (`emulator-5554`) using
uiautomator dumps. Captured so far: dashboard (`ui-overview36.xml`),
module list (`ui-modules36.xml`), settings screen (`ui-settings36.xml`,
`ui-more36.xml`). Screenshots: `outputs/overview36.png`, `outputs/modules36.png`.
Remaining: verify theme toggles (light/dark/system) render and persist, walk
Devices/History/Trusted-locations sections, Quick Settings tile.

## Not yet tested (requires hardware/physical setup)

- Real tracker hardware validation (AirTag, SmartTag, Tile, Chipolo, Pebblebee, etc.)
- Root/Shizuku paths on physical devices (KernelSU, KernelSU Next, Magisk, APatch)
- VPN compatibility (Tailscale) on-device
- 24h / 72h battery overhead measurement (target ≤ 2 pp/day)
- Screen-off / Doze / battery-saver / reboot / permission-revocation on physical devices
