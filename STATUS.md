# Status

Last updated: 2026-12-06.

Vox Guardian **0.1.2** is built and delivered to the user's Pixel through Taildrop. Saved APK: `VoxGuardian-0.1.2-debug.apk` (version code 3). No physical app installation or data/key reset was performed.

The week-of-use export review found mostly routine tracker sightings and repeated Wi-Fi encounter findings. The update keeps INFO/LOW findings in History by default, preserves MEDIUM/HIGH notifications, and updates one active card per module/device or scope. Device cards offer **Add to whitelist**, followed by an explicit confirmation popup. Current identity evidence is rechecked before saving, and authentication/downgrade exceptions remain active. Fresh Wi-Fi scans now provide the composite profile needed for explicit whitelist matching.

The 0.1.2 repair addresses a startup reader limit that rejected valid accumulated history after successful decryption. It also reports sanitized failure stages/codes and validates future writes against reader limits. The exact old APK reproduced the error on the selected API 37 emulator; updating it in place to 0.1.2 recovered 5,000 observations and 800 device records plus settings, whitelist and saved evidence while retaining both existing Keystore keys. The phone's specific original exception remains unconfirmed.

Required build, all 137 JVM tests and lint passed. All 20 ordinary instrumentation tests passed on the explicitly selected Android 17/API 37 emulator; the explicit upgrade fixture was skipped in that ordinary run and its three phases each passed separately. APK signature/alignment and saved-file hash checks passed. See `TESTING.md`, `docs/STORAGE_RECOVERY_2026-12-06.md` and `docs/NOTIFICATION_REVIEW_2026-12-06.md` for evidence and limits.

Physical tracker accuracy, RF coverage, OEM background/notification behavior, root/Shizuku compatibility, Tailscale compatibility and calibrated 24/72-hour battery overhead remain acceptance items. Redacted exported events do not establish installed APK provenance or prove malicious activity, and synthetic rules/imports do not establish hardware verification.
