# Changelog

## 0.1.2 — 2026-12-06 — development

Repair the persisted-state reader/writer complexity mismatch exposed by restarting after an update. Full encrypted state uses a separate bounded node budget within the existing byte and model limits; signature-import limits remain unchanged. Production writes validate and preflight the serialized state before replacing the existing encrypted snapshot.

Separate startup failure stages and expose sanitized diagnostic codes instead of identifying every load failure as an encryption problem. Existing encrypted files and Keystore keys remain in place. The exact 0.1.1 APK reproduced the long-history read failure on the selected API 37 emulator while preserving readable ciphertext. An in-place update to 0.1.2 recovered the populated snapshot and preserved both keys. Build, 137 JVM tests, lint and all 20 ordinary API 37 instrumentation tests passed; the explicit upgrade phases also passed. See `docs/STORAGE_RECOVERY_2026-12-06.md` and `TESTING.md`.

## 0.1.1 — 2026-12-06 — development

Notify for MEDIUM/HIGH findings by default while retaining routine INFO/LOW observations in local history. Each module can opt into routine notifications. Repeated findings update one active card per module and device/scope silently; increased severity can alert again.

Device notifications offer **Add to whitelist** with confirmation before saving. Cancel leaves trust unchanged, stale or missing device fingerprints are rejected, and authenticity/downgrade checks remain eligible for whitelisted devices. Fresh Wi-Fi scans provide a composite SSID/capability profile alongside their exact local identity for explicit whitelist matching. Build, 130 JVM tests, lint and 19 API 37 emulator tests passed; physical acceptance remains outstanding. See `docs/NOTIFICATION_REVIEW_2026-12-06.md` and `TESTING.md` for export findings and verification limits.

## 0.1.0 — 2026-11-26 — development

Expanded the original non-compiling scaffold into a unified personal wireless awareness app. Added shared Android acquisition, adaptive scan scheduling, conservative tracker/following/network/system detection, per-module controls, trusted identities/places, encrypted local storage, evidence/backup workflows, diagnostics, Quick Settings entry points and optional read-only Shizuku/root neighbor providers.

Audited the ten requested source repositories and selected Apache-2.0 with attributed permissive protocol reuse. Added explicit confidence and hardware-validation limits; no automatic disconnection, cloud history, analytics, attack functions or VPN service.

Build/test outcomes are recorded separately in `TESTING.md`; this release has not passed physical tracker, multi-day battery or complete Android-version acceptance.
