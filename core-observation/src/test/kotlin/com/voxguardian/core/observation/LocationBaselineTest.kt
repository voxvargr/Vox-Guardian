package com.voxguardian.core.observation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class LocationBaselineTest {

    private val dayMs = TimeUnit.DAYS.toMillis(1)
    private var now = TimeUnit.DAYS.toMillis(19_000) // arbitrary stable epoch-day base

    private fun adv(days: Int) { now += days * dayMs }

    @Test
    fun newDeviceAfterMatureBaselineIsNewArrival() {
        val lb = LocationBaseline { now }
        // Mature the location: one resident device observed over 5 distinct days.
        repeat(5) { adv(1); lb.observe("home", "resident", now) }
        // A different device appears on day 6.
        adv(1)
        lb.observe("home", "stranger", now)

        assertTrue(lb.isNewArrival("home", "stranger"))
        assertFalse(lb.isUnknown("home", "stranger"))
        assertFalse(lb.isNewArrival("home", "resident"))
    }

    @Test
    fun deviceSeenOnThreeOrMoreDaysIsNotNewArrival() {
        val lb = LocationBaseline { now }
        // Baseline maturity via another device.
        repeat(4) { adv(1); lb.observe("work", "resident", now) }
        // Stranger seen on 3 distinct days.
        adv(1)
        repeat(3) { lb.observe("work", "regular-stranger", now); adv(1) }

        assertFalse(lb.isNewArrival("work", "regular-stranger"))
        assertTrue(lb.totalSightings("work", "regular-stranger") >= 3)
    }

    @Test
    fun immatureLocationIsUnknownForEveryone() {
        val lb = LocationBaseline { now }
        adv(1)
        lb.observe("cafe", "first-ever", now)

        assertTrue(lb.isUnknown("cafe", "first-ever"))
        assertFalse(lb.isNewArrival("cafe", "first-ever"))
    }

    @Test
    fun bucketsOlderThanThirtyDaysPruned() {
        val lb = LocationBaseline { now }
        lb.observe("home", "device", now - 31L * dayMs)
        lb.observe("home", "device", now)
        // The 31-day-old bucket fell outside the 30-day window.
        assertEquals(1, lb.daysObserved("home", "device"))
        assertEquals(1, lb.totalSightings("home", "device"))
    }

    @Test
    fun capEnforcementEvictsLeastRecentlyUpdated() {
        val lb = LocationBaseline { now }
        // Fill with distinct devices, each touched exactly once (same lastUpdated by construction order).
        for (i in 0 until LocationBaseline.MAX_ENTRIES + 10) {
            adv(0) // advance time slightly so lastUpdated ordering is deterministic
            now += 1
            lb.observe("lab", "dev-$i", now)
        }
        // The earliest-inserted device is the least recently updated and must be gone.
        assertEquals(0, lb.daysObserved("lab", "dev-0"))
        // The most recent device must survive.
        assertTrue(lb.daysObserved("lab", "dev-${LocationBaseline.MAX_ENTRIES + 9}") > 0)
        // Re-touching an old entry protects it from subsequent eviction.
        lb.observe("lab", "dev-5", now)
        lb.observe("lab", "fresh-evict-me", now + 1)
        assertEquals(1, lb.daysObserved("lab", "dev-5"))
        assertEquals(0, lb.daysObserved("lab", "dev-1"))
    }

    @Test
    fun evidenceLinesNeverContainRawIdentifiers() {
        val lb = LocationBaseline { now }
        repeat(4) { adv(1); lb.observe("secretplace", "secretdevice", now) }
        adv(1)
        lb.observe("secretplace", "anothersecret", now)

        for (line in lb.summarizeForEvidence("secretplace", "anothersecret") +
             lb.summarizeForEvidence("secretplace", "secretdevice")) {
            assertFalse(line.contains("secretplace"))
            assertFalse(line.contains("secretdevice"))
            assertFalse(line.contains("anothersecret"))
        }
    }

    @Test
    fun unknownLocationEvidenceExplainsItself() {
        val lb = LocationBaseline { now }
        val lines = lb.summarizeForEvidence("nowhere", "nobody")
        assertTrue(lines.any { it.contains("unknown") || it.contains("No learned baseline") })
    }
}
