package com.voxguardian.core.observation

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class WifiRemoteIdParserTest {
    private fun basic(identifier: String = "TEST-UAS-123"): ByteArray = ByteArray(25).apply {
        this[0] = 0x02; this[1] = 0x12
        identifier.toByteArray(Charsets.US_ASCII).copyInto(this, 2)
    }
    private fun ie(message: ByteArray = basic()) = byteArrayOf(0xfa.toByte(), 0x0b, 0xbc.toByte(), 0x0d, 0x01) + message
    private fun pack(messages: List<ByteArray>) = ie(byteArrayOf(0xf2.toByte(), 25, messages.size.toByte()) + messages.fold(byteArrayOf()) { acc, bytes -> acc + bytes })
    private fun parse(bytes: ByteArray) = WifiRemoteIdParser.parseInformationElement(221, bytes)

    @Test fun vendorBeaconBasicIdUsesAuditedOuiAndFraming() {
        val result = parse(ie()).single()
        assertEquals("TEST-UAS-123", result.identifier)
        assertEquals(1, result.idType)
        assertEquals(2, result.aircraftType)
        assertEquals(2, result.protocolVersion)
    }
    @Test fun differentElementOuiOrVendorTypeDoesNotMatch() {
        assertTrue(WifiRemoteIdParser.parseInformationElement(0, ie()).isEmpty())
        for (offset in 0..3) {
            val bytes = ie(); bytes[offset] = (bytes[offset].toInt() xor 1).toByte()
            assertTrue(parse(bytes).isEmpty())
        }
    }
    @Test fun truncationOversizeAndTrailingSingleMessageBytesAreRejected() {
        val bytes = ie()
        for (length in 0 until bytes.size) assertTrue(parse(bytes.copyOf(length)).isEmpty())
        assertTrue(parse(bytes + 0).isEmpty())
        assertTrue(parse(ByteArray(256)).isEmpty())
    }
    @Test fun supportedPackCanContainBasicIdAndOtherMessageTypes() {
        val location = ByteArray(25).apply { this[0] = 0x12 }
        val result = parse(pack(listOf(basic("ONE"), location, basic("TWO"))))
        assertEquals(listOf("ONE", "TWO"), result.map { it.identifier })
    }
    @Test fun maximumNineMessagePackIsBoundedAndDeduplicated() {
        assertEquals(9, parse(pack((1..9).map { basic("ID-$it") })).size)
        assertEquals(1, parse(pack(List(9) { basic() })).size)
        assertTrue(parse(pack(List(10) { basic() })).isEmpty())
    }
    @Test fun malformedPackCountsLengthsAndNestedPacksAreRejected() {
        val good = pack(listOf(basic()))
        for (bad in listOf(good.copyOf(good.size - 1), good + 0,
            good.copyOf().apply { this[6] = 24 }, good.copyOf().apply { this[7] = 0 },
            good.copyOf().apply { this[7] = 10 }, pack(listOf(ByteArray(25).apply { this[0] = 0xf2.toByte() })))) {
            assertTrue(parse(bad).isEmpty())
        }
    }
    @Test fun unsupportedVersionsTypesAndMalformedBasicIdentifiersAreRejected() {
        for (bad in listOf(ie(basic().apply { this[0] = 0x03 }), ie(basic().apply { this[0] = 0x12 }),
            ie(basic().apply { this[1] = 0x02 }), ie(basic().apply { this[2] = 0x01 }),
            pack(listOf(basic())).apply { this[5] = 0xf3.toByte() }, pack(listOf(basic().apply { this[0] = 0x03 })))) {
            assertTrue(parse(bad).isEmpty())
        }
    }
    @Test fun byteBufferParsingPreservesPositionLimitAndMark() {
        val bytes = byteArrayOf(0x55) + ie() + byteArrayOf(0x66)
        val buffer = ByteBuffer.wrap(bytes).apply { position(1); limit(bytes.size - 1); mark() }.asReadOnlyBuffer()
        val originalPosition = buffer.position(); val originalLimit = buffer.limit()
        assertEquals("TEST-UAS-123", WifiRemoteIdParser.parseInformationElement(221, buffer).single().identifier)
        assertEquals(originalPosition, buffer.position()); assertEquals(originalLimit, buffer.limit())
        buffer.reset(); assertEquals(originalPosition, buffer.position())
    }
    @Test fun bleServiceDataCannotBeMisinterpretedAsWifiVendorIe() {
        assertTrue(parse(byteArrayOf(0x0d, 1) + basic()).isEmpty())
    }
}
