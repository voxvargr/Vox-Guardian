# Vox Guardian architecture

The existing scaffold is being expanded into one native, local-first Android app. The specification is in `docs/SPEC.md`. This architecture is an implementation decision, not evidence of hardware validation.

## Foundation and reuse

Use the existing Kotlin/Compose scaffold, rather than forking AirGuard's full app. AirGuard's tracker protocol implementations and behavioral safeguards are the primary reference. Its separate research, mapping and application services do not fit the single observation pipeline. The pinned repository/license audit is maintained in `docs/UPSTREAM_AUDIT.md` and `THIRD_PARTY_NOTICES.md`.

New code is Apache-2.0. Import only compatible, individually reviewed components with provenance. GPL and AGPL reference applications inform feasibility only; their source and databases are not bundled. Protocol candidates never become hardware-verified merely because an upstream project contains them.

## Boundaries

- `core-model`: immutable observations, evidence, module settings, trusted identities, events.
- `core-observation`: normalization, pure detection rules, signature matching, following analysis, whitelist safeguards and adaptive scheduling. No radio or Android service ownership.
- `app`: Android observation provider, one user-visible monitoring service, encrypted persistence, notifications and actions, optional narrowly scoped privilege providers, Compose UI and Quick Settings tile.

System events, BLE and cached Wi-Fi results enter one serialized observation pipeline. Detectors consume normalized observations and return evidence; they cannot start scanning. One scheduler controls opportunistic BLE and bounded supplemental windows. BLE scanning does not transmit spam or attacks. Wi-Fi results are reused with their monotonic timestamps, and additional requests respect platform throttling. Connection events bypass supplemental scan scheduling.

## Safety and privacy

Identity, capability, suspicious behavior, authenticity and reliability are separate evidence fields. Presence alone does not establish stalking, recording or malicious intent. Rotating addresses are not merged solely by common manufacturer/service fingerprints. Whitelists suppress ordinary awareness alerts but never authentication, impersonation or downgrade findings. Connection interruption is exposed only for an implemented capability, existing connection, sufficient evidence, explicit opt-in and cooldown.

Identifiers are locally keyed pseudonyms where practical. Sensitive persisted state is AES-GCM encrypted with a non-exportable Android Keystore key, written atomically, excluded from Android backup and removed by explicit deletion. User exports use the Storage Access Framework; diagnostic exports redact identities. Encrypted backups use a user passphrase and authenticated encryption. No analytics, remote history, continuous GPS, permanent wakelock, VPN service or proprietary runtime dependencies.

Full-state serialization and startup parsing share a bounded preflight policy: an 8 MiB envelope, a separate 2,000,000-node state budget, and validated model collection limits. Smaller signature imports keep their 150,000-node default. Production writes validate and preflight before replacing ciphertext, preventing a successful write that its reader would reject. Startup diagnostics distinguish failure stages with sanitized codes; errors preserve existing encrypted data and do not regenerate its key or fall back to plaintext. The reproduced 0.1.1 mismatch and verification boundaries are recorded in `docs/STORAGE_RECOVERY_2026-12-06.md`.

## Execution and verification

Monitoring is user-started with a persistent notification. Boot recovery is best effort under Android restrictions; force-stop, revoked permissions, disabled radios and OEM process control are visible limitations. Scan intervals are targets. Coverage counters describe registered scans and received results, not guaranteed RF coverage.

Notification presentation is separate from detection and history. Enabled modules notify for MEDIUM/HIGH findings by default; routine INFO/LOW notifications require per-module opt-in. A stable tag per module and device/scope updates one active card silently for repeated findings, while severity escalation can alert again. Device notifications open a whitelist confirmation dialog; cancellation saves nothing, and confirmation rechecks the stored event and current device fingerprint. Whitelisting preserves authenticity and downgrade exceptions.

Pure rules are tested using synthetic observations. Emulator UI/service/storage tests establish app behavior only. Tracker identification, root/Shizuku compatibility, Android-version coverage and 24/72-hour battery targets require the corresponding physical tests before being marked verified. `CAPABILITY_MATRIX.md` and `TESTING.md` record those distinctions.
