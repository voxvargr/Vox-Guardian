package com.voxguardian.core.observation

import com.voxguardian.core.model.*
import org.junit.Assert.*
import org.junit.Test

class SignatureAndSchedulerTest {
    private fun advertisement(payload: ByteArray, company: Int = 0x004c) =
        GuardianObservation(ObservationSource.BLE, manufacturerData = mapOf(company to payload))

    @Test fun appleManufacturerAloneIsNotATracker() {
        assertNull(SignatureDatabase().classify(advertisement(byteArrayOf(0x10, 0x05, 0x10))))
    }
    @Test fun validAirtagPatternAndTypeMatchConservatively() {
        val bytes = ByteArray(27); bytes[0] = 0x12; bytes[1] = 0x19; bytes[2] = 0x10
        val identity = SignatureDatabase().classify(advertisement(bytes))!!
        assertEquals("apple-airtag", identity.ruleId)
        assertFalse(identity.hardwareValidated)
        assertEquals(EvidenceClass.PROBABLE, identity.confidence)
    }
    @Test fun malformedAndShortAdvertisementsAreRejected() {
        for (length in 0..26) {
            val bytes = ByteArray(length)
            if (length > 0) bytes[0] = 0x12
            if (length > 1) bytes[1] = 0x19
            if (length > 2) bytes[2] = 0x10
            assertNull(SignatureDatabase().classify(advertisement(bytes)))
        }
    }
    @Test fun genericEddystoneIsNotFindHub() {
        val service = SignatureDatabase.uuid("feaa")
        for (frame in listOf(0x00, 0x10, 0x20, 0x30)) {
            val bytes = ByteArray(22); bytes[0] = frame.toByte()
            assertNull(SignatureDatabase().classify(GuardianObservation(ObservationSource.BLE, serviceData = mapOf(service to bytes))))
        }
    }
    @Test fun findHubRequiresFrameAndLength() {
        val service = SignatureDatabase.uuid("feaa")
        val bytes = ByteArray(22); bytes[0] = 0x40
        assertEquals("google-findhub", SignatureDatabase().classify(GuardianObservation(ObservationSource.BLE, serviceData = mapOf(service to bytes)))?.ruleId)
        assertNull(SignatureDatabase().classify(GuardianObservation(ObservationSource.BLE, serviceData = mapOf(service to bytes.copyOf(2)))))
    }
    @Test fun samsungNeedsTrackerBitsAndSafeLength() {
        val service = SignatureDatabase.uuid("fd5a")
        val bytes = ByteArray(12); bytes[0] = 0x10
        assertEquals("samsung-smarttag", SignatureDatabase().classify(GuardianObservation(ObservationSource.BLE, serviceData = mapOf(service to bytes)))?.ruleId)
        bytes[0] = 0x20
        assertNull(SignatureDatabase().classify(GuardianObservation(ObservationSource.BLE, serviceData = mapOf(service to bytes))))
    }
    @Test fun disabledRuleDoesNotMatch() {
        val obs = GuardianObservation(ObservationSource.BLE, serviceUuids = setOf(SignatureDatabase.uuid("fe33")))
        assertNull(SignatureDatabase().classify(obs, setOf("chipolo")))
    }
    @Test fun importedRuleValidationRejectsDuplicatesAndMalformedMasks() {
        val rule = SignatureDatabase.bundledRules().first()
        assertThrows(IllegalArgumentException::class.java) { SignatureDatabase(listOf(rule, rule)) }
        assertThrows(IllegalArgumentException::class.java) { SignatureDatabase(listOf(rule.copy(payloadHex = "zz"))) }
        assertThrows(IllegalArgumentException::class.java) { SignatureDatabase(listOf(rule.copy(maskHex = "ff"))) }
        assertThrows(IllegalArgumentException::class.java) { SignatureDatabase(listOf(rule.copy(serviceUuid = "oops"))) }
    }
    @Test fun exclusionsBeatPositiveMatchesAndNamesCannotBeVerified() {
        val rule = SignatureRule("wearable", "Candidate", "wearable", "local validation needed", "CC0-1.0", namePrefix = "Meta", excludeNamePrefixes = setOf("Meta Quest"), confidence = EvidenceClass.VERIFIED)
        val db = SignatureDatabase(listOf(rule))
        assertNull(db.classify(GuardianObservation(ObservationSource.BLE, name = "Meta Quest 3")))
        assertEquals(EvidenceClass.POSSIBLE, db.classify(GuardianObservation(ObservationSource.BLE, name = "Meta glasses"))?.confidence)
    }
    @Test fun remoteIdBasicIdDecodesOnlySupportedWellFormedFrames() {
        val bytes = ByteArray(27); bytes[0] = 0x0d; bytes[2] = 0x02; bytes[3] = 0x12
        "SERIAL123".toByteArray().copyInto(bytes, 4)
        assertEquals("SERIAL123", RemoteIdParser.parseServiceData(bytes).single().identifier)
        assertTrue(RemoteIdParser.parseServiceData(bytes.copyOf(26)).isEmpty())
        bytes[0] = 0x0e
        assertTrue(RemoteIdParser.parseServiceData(bytes).isEmpty())
    }
    @Test fun schedulerKeepsOpportunisticProtectionInTrustedPlaces() {
        val decision = AdaptiveScanScheduler.decide(ScanPolicy(), trustedLocation = TrustedLocation("home", "Home", intervalSeconds = 900))
        assertEquals(900, decision.intervalSeconds)
        assertTrue(decision.opportunistic)
    }
    @Test fun boostExpiresAndSweepRestoresNormalTargets() {
        val policy = ScanPolicy()
        assertEquals(15, AdaptiveScanScheduler.decide(policy, now = 1_000, suspiciousUntil = 2_000).intervalSeconds)
        assertEquals(120, AdaptiveScanScheduler.decide(policy, now = 3_000, suspiciousUntil = 2_000).intervalSeconds)
        assertEquals(15, AdaptiveScanScheduler.decide(policy, now = 1_000, sweepUntil = 2_000).intervalSeconds)
        assertEquals(120, AdaptiveScanScheduler.decide(policy, now = 3_000, sweepUntil = 2_000).intervalSeconds)
    }
    @Test fun schedulerBoundsBadImportedIntervalsAndWindows() {
        val decision = AdaptiveScanScheduler.decide(ScanPolicy(unfamiliarIntervalSeconds = -100, scanWindowSeconds = 999))
        assertEquals(15, decision.intervalSeconds)
        assertEquals(14, decision.windowSeconds)
        assertEquals(60, AdaptiveScanScheduler.decide(ScanPolicy(), movement = Movement.WALKING).intervalSeconds)
        assertEquals(300, AdaptiveScanScheduler.decide(ScanPolicy(), movement = Movement.STATIONARY).intervalSeconds)
    }
    @Test fun samsungFindMobileServiceMatches() {
        val obs = GuardianObservation(ObservationSource.BLE, serviceUuids = setOf(SignatureDatabase.uuid("fd69")))
        val identity = SignatureDatabase().classify(obs)!!
        assertEquals("samsung-findmobile", identity.ruleId)
        assertEquals("tracker", identity.category)
    }
    @Test fun glassesCompanyIdsMatchTheirFamilies() {
        for ((id, company) in listOf("meta-glasses" to 0x01AB, "essilor-glasses" to 0x0D53, "snap-spectacles" to 0x03C2)) {
            assertEquals(id, SignatureDatabase().classify(advertisement(byteArrayOf(0x01), company))?.ruleId)
        }
    }
    @Test fun secondMetaCompanyIdIsDocumentedNotMatched() {
        assertNull(SignatureDatabase().classify(advertisement(byteArrayOf(0x01), 0x058E)))
    }
    @Test fun flipperNamePrefixIsCaseInsensitive() {
        // match() uses startsWith(ignoreCase = true), so lowercase names also match the rule prefix.
        assertEquals("flipper-zero", SignatureDatabase().classify(GuardianObservation(ObservationSource.BLE, name = "Flipper Zero"))?.ruleId)
        assertEquals("flipper-zero", SignatureDatabase().classify(GuardianObservation(ObservationSource.BLE, name = "flipper zero"))?.ruleId)
    }
    @Test fun unknownManufacturerDoesNotMatchGlasses() {
        assertNull(SignatureDatabase().classify(advertisement(byteArrayOf(0x01), 0x1234)))
    }
}
