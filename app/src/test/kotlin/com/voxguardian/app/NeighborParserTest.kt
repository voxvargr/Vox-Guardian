package com.voxguardian.app

import org.junit.Assert.*
import org.junit.Test

class NeighborParserTest {
    private fun line(ip: String = "192.168.1.1", mac: String = "02:11:22:33:44:55", iface: String = "wlan0", state: String = "REACHABLE") = "$ip dev $iface lladdr $mac $state"

    @Test fun reachableStaleDelayProbePermanentRowsAreParsed() {
        for (state in listOf("REACHABLE", "STALE", "DELAY", "PROBE", "PERMANENT")) {
            assertEquals(NeighborMapping("192.168.1.1", "02:11:22:33:44:55", "wlan0", state), NeighborParser.parse(line(state = state)).single())
        }
    }
    @Test fun numericIpv6AndRouterFlagsAreAccepted() {
        val result = NeighborParser.parse(line("fe80::1", state = "router STALE")).single()
        assertEquals("fe80:0:0:0:0:0:0:1", result.ip)
        assertEquals("STALE", result.state)
        assertEquals("wlan0", result.interfaceName)
    }
    @Test fun failedIncompleteAndMissingMacRowsAreIgnored() {
        assertTrue(NeighborParser.parse(listOf(line(state = "FAILED"), line(state = "INCOMPLETE"), "192.168.1.2 dev wlan0 FAILED").joinToString("\n")).isEmpty())
    }
    @Test fun invalidMacsMulticastBroadcastAndZeroAreRejected() {
        for (mac in listOf("00:00:00:00:00:00", "ff:ff:ff:ff:ff:ff", "01:00:5e:00:00:01", "33:33:00:00:00:01", "02:11:22:33:44", "GG:11:22:33:44:55")) {
            assertTrue(mac, NeighborParser.parse(line(mac = mac)).isEmpty())
        }
    }
    @Test fun addressesNeverAllowHostnamesOrAmbiguousNumericForms() {
        for (ip in listOf("localhost", "example.com", "0x7f000001", "127.1", "3232235777", "192.168.001.1", "256.1.1.1", "https://example.com", "fe80::1%wlan0", "1:2", ":::", "::ffff:127.0.0.1")) {
            assertTrue(ip, NeighborParser.parse(line(ip)).isEmpty())
        }
    }
    @Test fun conflictingSameInterfaceMappingsAreExcludedCompletely() {
        val output = listOf(line(), line(mac = "04:11:22:33:44:55"), line(), line("192.168.1.2")).joinToString("\n")
        assertEquals(listOf("192.168.1.2"), NeighborParser.parse(output).map { it.ip })
    }
    @Test fun conflictingEquivalentIpv6SpellingsAreAlsoExcluded() {
        val output = line("fe80::1") + "\n" + line("fe80:0:0:0:0:0:0:1", mac = "04:11:22:33:44:55")
        assertTrue(NeighborParser.parse(output).isEmpty())
    }
    @Test fun sameAddressOnDifferentInterfacesRemainsSeparate() {
        val output = line() + "\n" + line(iface = "wlan1", mac = "04:11:22:33:44:55")
        assertEquals(2, NeighborParser.parse(output).size)
    }
    @Test fun duplicateIdenticalRowsConsolidateAndNormalizeMacCase() {
        val output = line(mac = "02:AA:BB:CC:DD:EE") + "\n" + line(mac = "02:aa:bb:cc:dd:ee", state = "STALE")
        assertEquals("02:aa:bb:cc:dd:ee", NeighborParser.parse(output).single().mac)
    }
    @Test fun malformedStateFlagsAndInterfaceNamesFailClosed() {
        for (bad in listOf(line(state = "REACHABLE STALE"), line(state = "REACHABLE arbitrary"), line(iface = "wlan0;id"), line(iface = "x".repeat(33)), line().replace("lladdr", "MAC"), line().replace("dev", "device"))) {
            assertTrue(bad, NeighborParser.parse(bad).isEmpty())
        }
    }
    @Test fun snapshotInputSizeAndLineCountAreBounded() {
        assertThrows(IllegalArgumentException::class.java) { NeighborParser.parse("x".repeat(NeighborParser.MAX_INPUT_BYTES + 1)) }
        assertThrows(IllegalArgumentException::class.java) { NeighborParser.parse(List(513) { line() }.joinToString("\n")) }
        assertEquals(1, NeighborParser.parse(List(512) { line() }.joinToString("\n") + "\n").size)
    }
    @Test fun emptyWhitespaceAndUnrelatedCommandOutputAreNotMappings() {
        assertTrue(NeighborParser.parse("").isEmpty())
        assertTrue(NeighborParser.parse("\t \n0\nRTNETLINK answers: Permission denied\n").isEmpty())
    }
}
