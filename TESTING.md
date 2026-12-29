# Testing status

All evidence below refers to recorded outputs in `outputs/` from the sessions that produced
them. Emulator and unit-test results establish software behavior only; hardware validation
items remain open per `ROADMAP.md`.

## 0.1.2 accumulated-history recovery — 2026-12-06

- Required build/unit/lint command and Android test APK build: PASS. All 137 JVM tests passed, zero failures/errors. Lint passed with existing target/dependency/style warnings.
- Reproduced the failure using the exact saved 0.1.1 APK on explicitly selected `VoxGuardian_API37`, Android 17/API 37, `emulator-5580`: a valid 5,000-observation/800-device snapshot with 60 signal samples per device decrypted correctly, but exceeded the old 150,000-node reader limit. Restart showed the storage banner while the original ciphertext hash remained unchanged. Both explicit baseline phases passed.
- Updated that populated installation in place to 0.1.2/code 3 using `adb install -r`, without uninstalling or clearing data. The explicit upgrade verifier passed: all observations/devices, samples, settings, thresholds, whitelist and saved event survived; successful decryption and an unchanged identifier pseudonym proved retention of both existing Keystore keys.
- Full API 37 instrumentation: 20 passed, zero failures/errors; one explicit upgrade fixture skipped by design during the ordinary run (21 XML test cases). Its seed/reproduction/verification phases were run separately and each passed. Existing notification/popup checks and new real-vault failure-stage/ciphertext-preservation checks passed.
- JVM regressions now cover realistic retained-history capacity, writer/reader acceptance consistency, unchanged smaller import/depth limits and privacy-safe failure classification. Invalid data and authentication failures remain fail-closed.
- Logs: `outputs/storage-0.1.2-build.txt`, `outputs/storage-capacity-baseline.txt`, `outputs/storage-upgrade-0.1.1-seed.txt`, `outputs/storage-upgrade-0.1.1-reproduction.txt`, `outputs/storage-upgrade-0.1.2-verification.txt`, `outputs/storage-0.1.2-instrumentation-api37.txt`.
- Saved artifact: `VoxGuardian-0.1.2-debug.apk`, version code 3, 25,463,906 bytes. Signature/alignment checks passed and its SHA-256 matched the tested build: `c03c0d3f9e46a332e435db45fbb624676983e343dacd2bc7fafcf0bcfb3f873d`.
- APK delivered successfully through Taildrop to the user's online Pixel connection. No physical app installation, app-data reset or key mutation was performed. The phone's exact original exception remains unconfirmed; the repaired app now exports safe load-stage/failure codes.

## 0.1.1 notification update — 2026-12-06

- `assembleDebug testDebugUnitTest lintDebug :app:assembleDebugAndroidTest`: PASS. All 130 JVM tests passed with zero failures/errors. Lint passed with existing target/dependency/style warnings; no lint errors.
- Full `:app:connectedDebugAndroidTest`: PASS, 19 tests, zero failures/errors/skips on explicitly selected `VoxGuardian_API37`, Android 17/API 37, `emulator-5580`.
- Four real notification tests cover quiet routine findings, per-module opt-in, stable cards, silent repeats, escalation, preservation of higher warnings, immediate queued posts, stale-action cancellation, legacy cleanup and monitoring-card preservation.
- Five whitelist confirmation tests cover the actual notification PendingIntent opening the popup, Cancel without mutation, explicit confirmation, changed/insufficient identity, removed event references and rejection of the legacy direct-trust broadcast. The existing ten lifecycle/storage tests also passed.
- JVM regressions cover old settings defaulting to quiet routine findings, following suppression by valid trust, retained authentication warnings, and Wi-Fi composite trust with incomplete/changed profile rejection. These synthetic tests do not authenticate a physical AP or establish RF detection coverage.
- Initial emulator verification caught a deferred dialog callback disabling the positive button. The callback ordering was fixed before the successful full rerun. The first failed log was retained separately.
- Logs: `outputs/notification-0.1.1-build.txt`, `outputs/notification-0.1.1-instrumentation-api37.txt`, `outputs/notification-0.1.1-instrumentation-api37-initial-failed.txt`.
- Saved artifact: `VoxGuardian-0.1.1-debug.apk`, version code 2, 26,378,684 bytes. APK v2 signature and alignment checks passed; saved bytes matched the built APK. SHA-256: `73061725f361e6204ce8c98f64c9d9fc690682644cc964b0a6f3aeef2e8039b2`.

No physical device was installed or tested during this update. The supplied redacted exports cannot establish installed APK provenance, physical signature accuracy, notification audibility/visibility, continuous week-long execution or measured battery overhead. The older verification records below remain historical.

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
