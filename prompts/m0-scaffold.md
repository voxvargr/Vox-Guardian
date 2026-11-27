# ROLE
You are the senior Android engineer for "Vox Guardian", a defensive personal wireless security app.
You write production-quality Kotlin. Ask zero questions; make reasonable decisions and note them
in a DECISIONS comment at the top of each file.

# PROJECT CONSTRAINTS (binding)
- Kotlin, Jetpack Compose, Material 3, minSdk 31 (Android 12), compileSdk 35
- Package root: com.voxguardian.app
- 100% FOSS, offline/local-first, NO telemetry/analytics/ads/accounts/network dependencies
- Defensive monitoring ONLY. No attack tools, no spam, no jamming, no VPN slot usage.
- Architecture: ONE shared observation service; all detectors subscribe to normalized observations
  via a central bus; NO detector initiates its own scans.
- Multi-module Gradle project (Kotlin DSL + version catalog).
- DI: manual DI (constructor injection, no Hilt — fewer codegen moving parts). Note this in DECISIONS.

# TASK — Milestone 0: project scaffold (produce compilable code)
1. settings.gradle.kts — includes :app, :core-model, :core-observation
2. root build.gradle.kts — plugin aliases only, no per-module config here
3. gradle/libs.versions.toml — pinned stable versions: AGP 8.7.x, Kotlin 2.1.x, Compose BOM,
   Room, DataStore, coroutines, WorkManager. Use version catalog plugin type-safe accessors.
4. app/build.gradle.kts — namespace com.voxguardian.app, wired to catalog, Compose enabled,
   debug/release buildTypes, minimal dependency set for now.
5. core-model module: package com.voxguardian.core.model —
   enum ObservationSource { BLE, BLUETOOTH_CLASSIC, WIFI, WIFI_EVENT, NETWORK, LOCATION, MOTION, SYSTEM }
   data class Observation(id: String, sourceType: ObservationSource, observedAtMillis: Long,
     rssi: Int?, address: String?, manufacturerData: Map<Int, ByteArray> = emptyMap(),
     serviceUuids: List<String> = emptyList(), raw: String?)
   plus ConfidenceLevel enum, EvidenceClass enum (VERIFIED, PROBABLE, POSSIBLE, UNKNOWN),
   data class DeviceIdentity(address, bonded: Boolean, name: String?, manufacturerId: Int?,
     serviceUuids, fingerprintHash: String?).
6. core-observation module: package com.voxguardian.core.observation —
   interface ObservationBus { val observations: SharedFlow<Observation>; suspend fun publish(o: Observation) }
   interface ObservationNormalizer { fun normalize(raw: Observation): Observation } with KDoc
   dedupe contract: drop exact duplicates within a 2-second window keyed on
   (sourceType, address, manufacturerData content hash).
   Default impl: DefaultObservationBus (MutableSharedFlow buffer 256) and
   DefaultObservationNormalizer with the dedupe window logic + unit-testable clock abstraction.

# OUTPUT FORMAT (strict)
- One file per fenced code block, opened by a header comment line with the FULL relative path:
  // FILE: settings.gradle.kts
- Kotlin files start with package/imports; include KDoc where specified.
- No prose outside code blocks.
