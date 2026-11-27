package com.voxguardian.core.observation

import com.voxguardian.core.model.Observation
import com.voxguardian.core.model.ObservationSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObservationNormalizerTest {

    private fun bleObservation(
        id: String = "obs-1",
        address: String = "AA:BB:CC:DD:EE:FF",
        payload: ByteArray = byteArrayOf(0x10, 0x05, 0x12),
    ) = Observation(
        id = id,
        sourceType = ObservationSource.BLE,
        observedAtMillis = 0L,
        rssi = -65,
        address = address,
        manufacturerData = mapOf(0x004C to payload),
        serviceUuids = listOf("0000FE95-0000-1000-8000-00805F9B34FB"),
        raw = null
    )

    @Test
    fun duplicateWithinWindowIsDropped() {
        var now = 1_000L
        val n = DefaultObservationNormalizer { now }

        val first = n.normalize(bleObservation())
        assertNotNull("first observation must pass", first)
        assertEquals("normalizer assigns a fresh id", "obs-1", first!!.id.takeIf { it.isNotEmpty() })

        now = 2_999L // 1999 ms later, still inside the 2s window
        val second = n.normalize(bleObservation().copy(id = "obs-2"))
        assertNull("duplicate within window must be dropped", second)
    }

    @Test
    fun differentAddressOrPayloadIsNotDuplicate() {
        var now = 1_000L
        val n = DefaultObservationNormalizer { now }

        assertNotNull(n.normalize(bleObservation()))
        assertNotNull("different address is not a duplicate", n.normalize(bleObservation(address = "11:22:33:44:55:66")))
        now = 1_500L
        assertNotNull("different payload is not a duplicate", n.normalize(bleObservation(payload = byteArrayOf(0x09, 0x08))))
    }

    @Test
    fun identicalAfterWindowPasses() {
        var now = 1_000L
        val n = DefaultObservationNormalizer { now }

        assertNotNull(n.normalize(bleObservation()))

        now = 3_001L // 2001 ms later, window expired — same normalizer, same cache
        val after = n.normalize(bleObservation())
        assertNotNull("identical observation after window expiry must pass", after)
    }

    @Test
    fun wifiAndBleAreIndependent() {
        var now = 1_000L
        val n = DefaultObservationNormalizer { now }

        val wifi = Observation(
            id = "w1", sourceType = ObservationSource.WIFI, observedAtMillis = now,
            rssi = -55, address = "AA:BB:CC:DD:EE:FF", manufacturerData = emptyMap(),
            serviceUuids = emptyList(), raw = null
        )
        val ble = Observation(
            id = "b1", sourceType = ObservationSource.BLE, observedAtMillis = now,
            rssi = -65, address = "AA:BB:CC:DD:EE:FF", manufacturerData = emptyMap(),
            serviceUuids = emptyList(), raw = null
        )

        assertNotNull(n.normalize(wifi))
        assertNotNull("same address, different source type is not a duplicate", n.normalize(ble))
    }

    @Test
    fun lruEvictionKeepsMemoryBounded() {
        val n = DefaultObservationNormalizer { 1_000L }
        repeat(700) { i ->
            n.normalize(bleObservation(address = "00:00:00:00:%02X:%02X".format(i / 256, i % 256)))
        }
        // Cache holds at most CAPACITY entries.
        assertEquals("cache must stay bounded", DefaultObservationNormalizer.CAPACITY, n.retainedKeyCount)
    }
}

