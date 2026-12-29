package com.voxguardian.app

import com.google.gson.Gson
import com.voxguardian.core.model.*
import org.junit.Assert.*
import org.junit.Test

class StateValidationTest {
    private val gson = Gson()
    @Test fun completeBackupRoundTrips() {
        val state = StoredState(config = GuardianConfig(locations = listOf(TrustedLocation("home", "Home"))))
        assertEquals(state, StoredStateValidator.decode(gson.toJson(state)))
    }
    @Test fun oldModuleSettingsDefaultToQuietRoutineObservations() {
        val legacy = gson.toJsonTree(StoredState()).asJsonObject
        val module = legacy.getAsJsonObject("config").getAsJsonObject("modules").getAsJsonObject("TRACKERS")
        module.remove("notifyRoutine")
        module.addProperty("action", "ASK")
        val restored = StoredStateValidator.decode(legacy.toString()).config.modules.getValue(ModuleId.TRACKERS)
        assertFalse(restored.notifyRoutine)
        assertTrue(restored.enabled)
        assertEquals(ResponseAction.ASK, restored.action)
        val optedIn = StoredState(config = GuardianConfig(modules = mapOf(ModuleId.TRACKERS to ModuleConfig(notifyRoutine = true))))
        assertTrue(StoredStateValidator.decode(gson.toJson(optedIn)).config.modules.getValue(ModuleId.TRACKERS).notifyRoutine)
    }
    @Test fun maliciousOrNullSettingsAreRejectedBeforeRestore() {
        val valid = gson.toJsonTree(StoredState()).asJsonObject
        val nullConfig = valid.deepCopy().apply { add("config", com.google.gson.JsonNull.INSTANCE) }
        assertThrows(Exception::class.java) { StoredStateValidator.decode(nullConfig.toString()) }
        val unknownEnum = valid.toString().replace("NOTIFY", "UNRESTRICTED_SHELL")
        assertThrows(Exception::class.java) { StoredStateValidator.decode(unknownEnum) }
        val badRange = gson.toJson(StoredState(config = GuardianConfig(scan = ScanPolicy(unfamiliarIntervalSeconds = 0))))
        assertThrows(Exception::class.java) { StoredStateValidator.decode(badRange) }
        assertThrows(Exception::class.java) { StoredStateValidator.decode("null") }
        assertThrows(Exception::class.java) { StoredStateValidator.decode(valid.toString() + " {}") }
    }
    @Test fun malformedNestedAndNonfiniteDataAreRejected() {
        assertThrows(Exception::class.java) { BoundedJson.parse("[".repeat(30) + "0" + "]".repeat(30), 4096) }
        assertThrows(Exception::class.java) { BoundedJson.parse("{\"latitude\":1e999}", 4096) }
        assertThrows(Exception::class.java) { StoredStateValidator.decode("{\"observations\":[null]}") }
    }
    @Test fun streamingPreflightRejectsResourceAbuseBeforeTreeAllocation() {
        val deep = "[".repeat(100_000) + "0" + "]".repeat(100_000)
        assertThrows(Exception::class.java) { BoundedJson.parse(deep, 1_000_000) }
        val broad = "[" + "0,".repeat(150_000) + "0]"
        assertThrows(Exception::class.java) { BoundedJson.parse(broad, 1_000_000) }
    }
    @Test fun duplicateFieldsAreRejectedAtEveryDepth() {
        assertThrows(Exception::class.java) { StoredStateValidator.decode("{\"theme\":\"Light\",\"theme\":\"Dark\"}") }
        assertThrows(Exception::class.java) { BoundedJson.parse("{\"config\":{\"scan\":{},\"scan\":{}}}", 4096) }
        assertThrows(Exception::class.java) { SignatureEnvelope.import("""{"version":1,"rules":[],"version":1}""") }
    }
    @Test fun importedRulesCannotAssertHardwareVerification() {
        val rule = SignatureRule("custom", "Candidate", "wearable", "https://example.test/evidence", "MIT",
            namePrefix = "Example", confidence = EvidenceClass.VERIFIED, hardwareValidated = true)
        val imported = SignatureEnvelope.decodeOrBundled(SignatureEnvelope.import(SignatureEnvelope.encode(listOf(rule)))).single()
        assertFalse(imported.hardwareValidated)
        assertEquals(EvidenceClass.POSSIBLE, imported.confidence)
    }
    @Test fun ruleDefaultsWorkAndExecutableFieldsAreRejected() {
        val minimal = """{"version":1,"rules":[{"id":"custom","label":"Candidate","category":"hardware","source":"local experiment","license":"MIT","namePrefix":"Example"}]}"""
        assertEquals("custom", SignatureEnvelope.decodeOrBundled(SignatureEnvelope.import(minimal)).single().id)
        assertThrows(Exception::class.java) { SignatureEnvelope.import(minimal.replace("\"namePrefix\":", "\"script\":\"su\",\"namePrefix\":")) }
        assertThrows(Exception::class.java) { SignatureEnvelope.import(" ".repeat(SignatureEnvelope.MAX_BYTES + 1)) }
        assertThrows(Exception::class.java) { SignatureEnvelope.import(minimal.replace("\"version\":1", "\"version\":2")) }
    }
}
