# Project instructions

Keep communication short and direct. Prefer FOSS. Double-check changes for errors.

Read `docs/SPEC.md`, `ARCHITECTURE.md`, `CAPABILITY_MATRIX.md`, and `THIRD_PARTY_NOTICES.md` before expanding detection. All detectors consume the shared observation pipeline; only MonitoringService owns scanning. Do not add offensive radio operations, telemetry, proprietary runtime dependencies, a VPN service, continuous GPS or arbitrary privileged commands.

Do not mark a signature hardware-verified based on synthetic tests, imports or upstream claims. Keep source/commit/license attribution for reused code and data. Preserve cryptographic bond precedence, freshness checks, whitelist authenticity exceptions and fail-closed encrypted storage. An inaccessible setting is unknown, never confirmed safe.

Build with `./gradlew.bat assembleDebug testDebugUnitTest lintDebug`. Run instrumentation against an explicitly selected emulator or authorized device. Never install on a physical device merely because it appears in adb. Keep documentation aligned with implemented behavior and record the limits of verification.
