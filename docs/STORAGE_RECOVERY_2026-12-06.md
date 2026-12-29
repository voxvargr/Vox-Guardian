# Storage opening review — 2026-12-06

The user reported the encrypted-storage opening banner immediately after updating to 0.1.1. An ordinary in-place package update should retain the app's encrypted file and Android Keystore entries. The banner alone does not establish that the encryption key was lost: the previous startup code used the same message for decryption, JSON parsing, model validation, engine rebuilding and startup persistence failures.

## Confirmed source defect

The runtime could write an encrypted snapshot up to 8 MiB, retaining as many as 5,000 observations and 2,048 device records with up to 60 signal samples each. On restart, the decrypted JSON passed through a separate 150,000-node complexity limit. A valid accumulated history could exceed that reader limit while remaining within the byte and model limits enforced by the writer.

The update stops the old process and exposes that reader mismatch during the next startup. This is a storage compatibility failure after successful decryption, rather than evidence that changing the APK changes the encryption key. The history filename, Keystore aliases, AES-GCM format and authenticated-data value were unchanged by 0.1.1.

## Baseline reproduction

The exact saved `VoxGuardian-0.1.1-debug.apk` (version code 2) was installed on the explicitly selected, dedicated Android 17/API 37 emulator. Its SHA-256 is `73061725f361e6204ce8c98f64c9d9fc690682644cc964b0a6f3aeef2e8039b2`.

`StorageUpgradeFixtureTest` was compiled against that baseline. Its explicit seed phase wrote a model-valid synthetic snapshot through the actual default encrypted vault: 5,000 observations, 800 device records with 60 signal samples each, three module settings, detection thresholds, a whitelist entry and a saved-event sentinel. The seed phase passed: the original key successfully decrypted the complete snapshot, while the old reader rejected its JSON complexity.

After restarting the same 0.1.1 package, the explicit failure phase also passed. The app showed its generic storage error, the original ciphertext hash was unchanged, and the existing key still decrypted the complete saved data. This reproduces the source defect without corrupting ciphertext or replacing keys.

Baseline evidence: `outputs/storage-upgrade-baseline-test-build.txt`, `outputs/storage-upgrade-0.1.1-seed.txt`, `outputs/storage-upgrade-0.1.1-reproduction.txt` and `outputs/storage-capacity-baseline.txt`. The explicit upgrade fixture is skipped in ordinary test runs before it accesses fixture state.

## Verified repair

- Full-state parsing uses a separate 2,000,000-node budget within the existing 8 MiB envelope and model collection limits. The default 150,000-node limit for signatures and other bounded imports remains in place.
- Production serialization validates the state and runs the same bounded preflight before replacing an existing encrypted snapshot. A state the reader would reject cannot be silently persisted as a successful write.
- Startup failures are separated by stage, with sanitized failure codes in diagnostics v2. These codes distinguish storage/decryption failures from parsing, validation, rebuilding and persistence failures without exporting raw exception messages, identifiers or decrypted history.
- Failure continues to preserve existing data. No reset, key replacement, plaintext fallback or automatic recovery that discards history is introduced.

Build, all 137 JVM tests and lint passed. The actual populated 0.1.1 installation was updated in place to 0.1.2/code 3 without uninstalling or clearing data. Its explicit upgrade verifier passed, retaining all 5,000 observations, 800 devices, signal samples, settings, thresholds, whitelist and saved event. Decryption and the unchanged identifier pseudonym confirmed retention of the existing history and identifier keys.

The complete API 37 regression run passed all 20 ordinary instrumentation tests with zero failures/errors. One explicit upgrade fixture was skipped by design in that ordinary run; its baseline seed, failed-startup reproduction and repaired-upgrade verification were each run separately and passed. `TESTING.md` records logs and the saved APK hash. The verified repair APK was sent through Taildrop to the user's Pixel; no physical app installation or app-data reset was performed.

## Limits of the conclusion

This is a confirmed source defect and emulator reproduction. The screenshot and earlier redacted exports do not expose the phone's underlying exception, retained observation/device counts, encrypted file or installed APK provenance. They do not prove that this is the phone's exact failure, that its encryption key is missing or that its data has been lost. No physical device was installed or modified during the reproduction. Existing phone data should remain intact while the repaired reader and better diagnostics are assessed.
