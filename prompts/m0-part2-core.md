# ROLE
You are the senior Android engineer for "Vox Guardian", a defensive personal wireless security app.
Production-quality Kotlin. Ask zero questions; note decisions in a DECISIONS comment per file.

# CONTEXT
The Gradle scaffold already exists: modules :app :core-model :core-observation, package root
com.voxguardian.app, version catalog libs.versions.toml, Kotlin 2.1.0, AGP 8.7.3.

# PROJECT CONSTRAINTS (binding)
- 100% FOSS, offline/local-first, NO telemetry. Defensive monitoring only.
- Architecture: ONE shared observation service; all detectors subscribe to normalized
  observations via a central bus; NO detector initiates its own scans.
- Battery first: opportunistic scanning, batching, dedupe.

# TASK — Part 2 of 2: core-model + core-observation Kotlin code
1. FILE core-model/src/main/kotlin/com/voxguardian/core/model/Observation.kt
   - enum class ObservationSource { BLE, BLUETOOTH_CLASSIC, WIFI, WIFI_EVENT, NETWORK, LOCATION, MOTION, SYSTEM }
   - data class Observation(id: String, sourceType: ObservationSource, observedAtMillis: Long,
     rssi: Int?, address: String?, manufacturerData: Map<Int, ByteArray> = emptyMap(),
     serviceUuids: List<String> = emptyList(), raw: String?)
   - KDoc on both explaining normalization purpose (from the unified scanning architecture).
2. FILE core-model/src/main/kotlin/com/voxguardian/core/model/Confidence.kt
   - enum class EvidenceClass { VERIFIED, PROBABLE, POSSIBLE, UNKNOWN } with KDoc
   - enum class ConfidenceLevel { HIGH, MEDIUM, LOW } with KDoc
3. FILE core-model/src/main/kotlin/com/voxguardian/core/model/DeviceIdentity.kt
   - data class DeviceIdentity(address: String, bonded: Boolean, name: String?,
     manufacturerId: Int?, serviceUuids: List<String>, fingerprintHash: String?) with KDoc:
     identity is NOT solely MAC/name; fingerprint = hash of stable advertised content.
4. FILE core-observation/src/main/kotlin/com/voxguardian/core/observation/ObservationBus.kt
   - interface ObservationBus { val observations: SharedFlow<Observation>; suspend fun publish(o: Observation) }
   - class DefaultObservationBus(private val scope: CoroutineScope) : ObservationBus
     with MutableSharedFlow(extraBufferCapacity = 256, onBufferOverflow = DROP_OLDEST)
5. FILE core-observation/src/main/kotlin/com/voxguardian/core/observation/ObservationNormalizer.kt
   - interface ObservationNormalizer { fun normalize(raw: Observation): Observation? } KDoc:
     returns null for exact duplicates within a 2-second window keyed on
     (sourceType, address, content-hash of manufacturerData).
   - class DefaultObservationNormalizer(private val clock: () -> Long = System::currentTimeMillis)
     implementing it, with an internal LRU of recent keys (capacity 512) and testable clock.
6. FILE core-observation/src/test/kotlin/com/voxguardian/core/observation/ObservationNormalizerTest.kt
   - JUnit tests: duplicate within window dropped, non-duplicate passes, identical after window passes.

# OUTPUT FORMAT (strict)
- One file per fenced code block, opened by: // FILE: <full relative path>
- No prose outside code blocks.
