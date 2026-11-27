# Security policy

This defensive monitoring app reports evidence and uncertainty. It cannot guarantee that a device is genuine, that a nearby device is recording, that no stalker is present or that Android delivered all relevant events.

Do not post raw location, radio identifiers, encrypted backups or pairing information in public reports. For a local issue, preserve the app version, Android API level, enabled module, redacted diagnostic export and exact reproduction steps. A public upstream issue/release channel has not yet been established for this local project; publication requires repository ownership and distribution review.

Use documented standard Android APIs by default. Optional privileged operations are parameter-free fixed read-only diagnostics, bounded by time and output size. Never interpolate observations, filenames or user input into privileged commands. Never disable SELinux, weaken authentication, extract passwords/encryption keys, enable debugging automatically or enable persistent packet capture.

Every imported signature is data only and validated for bounded size, categories, patterns, UUIDs and provenance. An author-supplied validation claim is not independent hardware verification. Whitelists cannot suppress enabled bond/authentication/impersonation/downgrade checks. Automatic connection interruption is not exposed until a narrowly scoped provider passes device testing and action safeguards.

Before releases: rerun unit/instrumentation/lint checks, audit runtime dependencies and exported components, verify backup exclusion and fail-closed corruption handling, run Android-version and physical radio tests, and complete the controlled battery measurements in `docs/VALIDATION_PLAN.md`.
