# Distribution preparation

The app license is Apache-2.0. Source and binary attribution are in `THIRD_PARTY_NOTICES.md` and packaged assets. No GPL/AGPL reference source or database is packaged. Gradle uses Google Maven and Maven Central for FOSS AndroidX/Kotlin/Shizuku/Gson dependencies; no proprietary runtime service is required. Upstream research clones are excluded from source control and APKs.

`fastlane/metadata/android/en-US` contains initial F-Droid-compatible listing text. `.github/workflows/build.yml` verifies source and uploads a debug artifact when placed in a user-owned GitHub repository. There is no publish action or embedded release signing key.

Before GitHub release or F-Droid submission, choose the repository URL/maintainers, review dependency and workflow provenance, arrange release signing/key backup, finish hardware acceptance, create a tag and reproducible release build, and submit appropriate fdroiddata metadata using the actual public repository. No public repository or distribution account was provided for this local workspace; no publication has been performed.

Do not distribute the development debug key as the release identity. An F-Droid-signed build and independently signed GitHub build have different update identities unless a reproducible-build signing arrangement is deliberately established.
