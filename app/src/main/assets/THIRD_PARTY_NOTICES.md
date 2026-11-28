# Third-party notices

Vox Guardian original code is distributed under Apache License 2.0. Research checkouts in `vendor-repos/` retain their own licenses and are excluded from the application build. See `docs/UPSTREAM_AUDIT.md` for pinned commits, exact examined paths, exclusions and database licensing policy.

## Gradle wrapper

The Gradle 8.9 wrapper JAR and launcher scripts originate from `gradle/gradle` tag `v8.9.0`, under Apache-2.0. Launcher copyright: 2015–2021 the original authors. The upstream launcher notices are retained. The JAR SHA-256 is `498495120a03b9a6ab5d155f5de3c8f0d986a449153702fb80fc80e134484f17`, verified against Gradle's published wrapper checksum. The distribution checksum is pinned in `gradle-wrapper.properties`.

## AirGuard protocol definitions

Origin: https://github.com/seemoo-lab/AirGuard

Commit: `d515c534be7aac370de33e7bae0136a7b995e0cf`

Reviewed/adaptation source: `app/src/main/java/de/seemoo/at_tracking_detection/database/models/device/types/{AppleFindMy,AirTag,AirPods,GoogleFindMyNetwork,SamsungTracker,Tile,Chipolo,PebbleBee}.kt` and `DeviceManager.kt`.

Copyright: AirGuard contributors / Secure Mobile Networking Lab, Technische Universität Darmstadt, as identified by the upstream project. License: Apache-2.0 (upstream `LICENSE`). Vox Guardian uses adapted protocol identifiers and defensive identification constraints rather than packaging AirGuard's app, statistics service, maps, UI or scanning workers. Hardware coverage and upstream validation do not transfer automatically.

Destination: `core-observation/src/main/kotlin/com/voxguardian/core/observation/SignatureDatabase.kt`. Modifications include bounded input validation, conservative family labels, minimum-length checks, a data-rule interface and separate behavior analysis. Original notices and source pointers are retained in the source header.

## OpenDroneID framing reference

Origin: https://github.com/opendroneid/receiver-android

Commit: `a2d8e03561fdf94330fed81ebe95366c4388107d`

Reviewed/adaptation source: `Android/app/src/main/java/org/opendroneid/android/bluetooth/{BluetoothScanner,OpenDroneIdParser}.java` and `Constants.java`.

Copyright (C) 2019 Intel Corporation, with later contributors as recorded upstream. License: Apache-2.0. Protocol framing facts may be adapted in the local signature parser. No proprietary Google Maps/Location dependencies, logging layer, complete scanner or receiver UI are included.

Destination: bounded Remote ID framing/Basic ID parser in `core-observation/src/main/kotlin/com/voxguardian/core/observation/SignatureDatabase.kt`. Kotlin adaptation supports only the explicitly implemented message forms and must not imply the complete receiver's hardware or protocol coverage.

## Shizuku API runtime

Origin: https://github.com/RikkaApps/Shizuku-API

Audited source commit: `5ab1d6f844ca6d24fff691bdaa3bc44c308ce1ca`. Runtime artifacts: `dev.rikka.shizuku:api:13.1.5`, `dev.rikka.shizuku:provider:13.1.5` if present in the resolved app dependency graph. Their artifact version is independently pinned; the source HEAD is an audit reference, not a claim that Maven binaries were built from that HEAD.

MIT License

Copyright (c) 2021 RikkaW

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

Vox Guardian's narrow user service is an original implementation using the official API. It does not import Network Scanner's GPL user service.

## Android and Kotlin libraries

AndroidX Core, Activity, Lifecycle, Compose, Material 3, Room, DataStore and WorkManager, where resolved: Copyright The Android Open Source Project; Apache License 2.0. Kotlin standard library and kotlinx.coroutines: Copyright JetBrains s.r.o. and contributors; Apache License 2.0. These are open-source libraries and do not require Google Play Services. Apache License 2.0 text is provided in the repository `LICENSE`.

Gson (`com.google.code.gson:gson:2.11.0`): Copyright Google Inc.; Apache License 2.0. Gson provides local JSON encoding/decoding and does not contact a service. Preserve the bundled dependency notices, including annotations and other transitive artifacts, when packaging releases.

Test-only JUnit 4 is Eclipse Public License 1.0; Hamcrest is BSD-3-Clause. They are used to run tests and are not a core service dependency. Additional resolved licenses must be preserved in packaged artifacts; this file does not waive embedded META-INF notices.

## Reviewed only, excluded from packaged app

- BLE-Scanner, AGPL-3.0: no source, tables, test emulators or assets copied.
- Roamer Lens Guard, Apache-2.0, copyright 2026 Roamer.one contributors: evidence/validation design review; no complete registry, store or application copied.
- Network Scanner, GPL-3.0: no implementation, tests or vendor databases copied.
- WiFiAnalyzer, GPL-3.0-or-later: no implementation, tests, vendor resources or databases copied.
- Shizuku application, Apache-2.0: optional externally installed service; no manager/server code embedded.

A source-reviewed signature is not a physically verified detection. Candidate camera/wearable rules must not assert active recording. No advertising, analytics, telemetry, account or automatic external update client is imported from upstream applications.

## OpenDroneID Wi-Fi beacon framing adaptation

Origin: https://github.com/opendroneid/receiver-android

Commit: `a2d8e03561fdf94330fed81ebe95366c4388107d`

Adaptation sources: `Android/app/src/main/java/org/opendroneid/android/bluetooth/WiFiBeaconScanner.java`, `OpenDroneIdDataManager.java`, `OpenDroneIdParser.java`, and `Android/app/src/main/java/org/opendroneid/android/Constants.java`.

Copyright (C) 2021 Skydio Inc (Wi-Fi beacon implementation). Copyright (C) 2019 Intel Corporation (shared protocol parser/constants). License: Apache-2.0; source header and repository `LICENSE` retain its terms.

Destination: `core-observation/src/main/kotlin/com/voxguardian/core/observation/WifiRemoteIdParser.kt`. Adapted facts are IEEE 802.11 vendor IE 221, OUI `FA:0B:BC`, vendor type `0D`, counter offset, 25-byte messages and maximum nine-message packs. The Kotlin adaptation adds strict bounds/exact framing and reuses only the local Basic ID parser. It does not import upstream scanning loops, logging, locations, Google services or reflection. Android's public information-element APIs are available since API 30; no privileged interface is required for exposed scan results. Actual beacon reception depends on phone/firmware scan results and is not hardware validated by synthetic parser tests.

## Pigtail candidate signature adaptations

Origin: https://github.com/benbaker76/Pigtail

Commit: `2f3e262be7665e9a4194ae1120084b01a3094004`

Adaptation sources:

- `src/BleTracker.cpp`: Samsung Find My Mobile service UUID `0000FD69-0000-1000-8000-00805F9B34FB` (the upstream file credits AirGuard for offline-finding UUIDs; the AirGuard notice above is retained).
- `src/BleGlasses.h`: company identifiers `0x01AB`, `0x058E`, `0x0D53` and `0x03C2`.
- `src/BleGlasses.cpp`: vendor-family labels and manufacturer-field classification context.

Destination: `core-observation/src/main/kotlin/com/voxguardian/core/observation/SignatureDatabase.kt`, rules `samsung-findmobile`, `meta-glasses`, `essilor-glasses` and `snap-spectacles`.

Changes: independently implemented data rules with source attribution, bounded matching and POSSIBLE confidence. The Meta rule currently matches `0x01AB`; `0x058E` is mentioned in its label, not implemented as an additional matching rule. Upstream confidence percentages, ESP32 firmware, scanners and behavioral implementation are not copied. Manufacturer IDs identify a vendor family and cannot establish a particular glasses product, a camera, active recording or malicious intent. No hardware validation is claimed.

The following license is reproduced from the pinned upstream `LICENSE`:
MIT License

Copyright (c) 2025 Ben Baker

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## BLE-Hound candidate hardware name adaptations

Origin: https://github.com/GH0ST3CH/BLE-Hound

Commit: `88d3c68f830f992c82232b22713f3062ae935a77`

Adaptation source: `app/src/main/java/com/ghostech/blehound/MainActivity.kt`, `classifyDevice` name-based Flipper and ESP32/development-board hints.

Destination: `core-observation/src/main/kotlin/com/voxguardian/core/observation/SignatureDatabase.kt`, rules `flipper-zero` and `esp32-devboard`.

Changes: the current rules use only the narrower advertised-name prefixes `Flipper` and `ESP32`, cap identity evidence at POSSIBLE, and describe candidates without assigning malicious intent. Broad MAC/UUID heuristics, other signature tables, application code, independent scanning services, advertisements and `OffensiveToolsActivity.kt` are not imported. Names are spoofable and these hints are not hardware-verified product identifications.

The following license is reproduced from the pinned upstream `LICENSE`:
MIT License

Copyright (c) 2026 GH0ST3CH

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
