package com.voxguardian.app

import com.voxguardian.core.observation.RemoteIdParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the byte re-encoding contract used by MonitoringService.readWifi to convert
 * Wi-Fi beacon Remote ID vendor elements into the 0x0d service-data framing the engine's
 * RemoteIdParser already accepts. No Android framework types: byte-level round trips only.
 */
class WifiRemoteIdReEncodeTest {

    private fun basicId(identifier: String, idType: Int = 2, aircraft: Int = 1, version: Int = 2) =
        byteArrayOf(
            version.toByte(),
            ((idType shl 4) or aircraft).toByte()
        ) + identifier.toByteArray(Charsets.US_ASCII).copyOf(20) + byteArrayOf(0, 0, 0)

    @Test fun singleBasicIdRoundTripsThroughPlainFrame() {
        val message = basicId("WI-FI123")
        val encoded = byteArrayOf(0x0d, 0) + message
        val parsed = RemoteIdParser.parseServiceData(encoded)
        assertEquals(1, parsed.size)
        assertEquals("WI-FI123", parsed[0].identifier)
        assertEquals(2, parsed[0].idType)
        assertEquals(1, parsed[0].aircraftType)
        assertEquals(2, parsed[0].protocolVersion)
    }

    @Test fun multipleBasicIdsRequirePackFraming() {
        val m1 = basicId("DRONE-A1"); val m2 = basicId("DRONE-B2")
        // Plain concatenation must NOT decode as two (engine reads only the first message).
        val plain = byteArrayOf(0x0d, 0) + m1 + m2
        assertEquals(1, RemoteIdParser.parseServiceData(plain).size)
        // Pack framing decodes both.
        val packed = byteArrayOf(0x0d, 0, 0xf0.toByte(), 25, 2) + m1 + m2
        val parsed = RemoteIdParser.parseServiceData(packed)
        assertEquals(2, parsed.size)
        assertEquals(setOf("DRONE-A1", "DRONE-B2"), parsed.map { it.identifier }.toSet())
    }

    @Test fun longIdentifiersAreTruncatedToTwentyBytes() {
        val message = basicId("0123456789012345678901234")
        val parsed = RemoteIdParser.parseServiceData(byteArrayOf(0x0d, 0) + message)
        assertEquals("01234567890123456789", parsed.single().identifier)
    }

    @Test fun emptyAndMalformedFramesAreRejected() {
        assertTrue(RemoteIdParser.parseServiceData(ByteArray(26)).isEmpty())
        val bad = byteArrayOf(0x0d, 0) + basicId("X"); bad[2] = 0x30.toByte() // invalid version nibble
        assertTrue(RemoteIdParser.parseServiceData(bad).isEmpty())
    }
}
