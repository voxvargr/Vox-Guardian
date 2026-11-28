# GitHub publication audit

Audit date: 2026-11-27. Scope: the local source tree, ignored development/research files, reachable Git history, upload exclusions, source provenance, wrapper integrity and CI workflow. No files were uploaded or pushed by this audit.

## Findings and corrections

- No credentials or private keys were detected in the publishable source or reachable commit history by the secret scanner and manual review. Existing commits contain a local placeholder author email, not a detected live personal email. History was preserved; old development helpers remain visible in historical commits.
- The full-folder scan identified a credential-like value in the ignored AirGuard research checkout and example patterns in the downloaded scanner's own README. These directories are excluded from the source package. Do not upload the entire workstation folder or force-add ignored files.
- Excluded local generation prompts, workstation-specific build/scheduler scripts, old source-repair utilities and auto-commit helpers from Git's publication set. Their local copies were preserved. Kept the portable verification and repository-cloning tools.
- Expanded `.gitignore` for build products, local IDE settings, logs, archives, signing material, environment/credential files and local database/evidence/backup exports.
- Corrected Pigtail and BLE-Hound signature provenance and reproduced their MIT notices. Synchronized source and packaged notices, including OpenDroneID Wi-Fi attribution.
- The previous wrapper JAR did not match Gradle's published 8.9 wrapper checksum. This mismatch was not proof of malicious code. Replaced the JAR and matching launcher scripts with the official 8.9 versions, verified the JAR checksum and pinned the distribution checksum.
- Pinned every GitHub Actions dependency to its checked upstream commit, disabled checkout credential persistence, retained read-only workflow permissions and limited build artifact retention to seven days.
- Added consistent source line-ending rules and marked `gradlew` executable in Git. The project builds without the excluded development helpers.

## Verification

FOSS Gitleaks 8.30.1 was downloaded from its official GitHub release and checked against that release's SHA-256 checksum list. Scans and reports were local; reports redact matched values. The scanner's binary, downloaded reference sources, reports and build output are excluded from publication.

`assembleDebug testDebugUnitTest lintDebug` passed with the verified wrapper. All 114 unit tests passed with zero failures or errors. Root and packaged `LICENSE` and `THIRD_PARTY_NOTICES.md` copies match. The clean source snapshot is separately scanned before producing the upload archive.

## Upload boundary

Publish the audited source snapshot or commit the reviewed source changes and upload through Git. Do not drag the complete project directory into a browser upload: Git ignore rules do not sanitize arbitrary folder/ZIP uploads. Never include `.git/`, `outputs/`, `vendor-repos/`, caches, private signing keys, settings backups or device observation exports.

This is a publication-hygiene review, not a guarantee that no secret can exist or an independent security certification of the Android application. Hardware detection and battery acceptance limits remain documented separately in `CAPABILITY_MATRIX.md` and `TESTING.md`.
