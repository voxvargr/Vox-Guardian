/*
 * DECISIONS (review pass over qwen3-coder output, 2026-11-27):
 * - Kept Hermes' class shape/API surface; fixed inverted isNewArrival logic,
 *   added location-level day tracking (missing entirely), LRU eviction using
 *   lastUpdated, and evidence phrasing. Tests rewritten to match real contract.
 * - Baselines NEVER grant trust (spec §11); they only classify new-arrival vs
 *   regular presence to adjust severity/explanation of STATIONARY events.
 */
package com.voxguardian.core.observation

import java.util.concurrent.TimeUnit

/**
 * Multi-day per-location observation baseline used by the STATIONARY module.
 *
 * Distinguishes "new arrival" from "known regular presence" WITHOUT granting trust:
 * a device seen on many days is still not trusted, it is merely less surprising.
 * A location with fewer than [MIN_DAYS] distinct observed days cannot judge any
 * device and reports unknown instead of guessing.
 *
 * Bounded memory: at most [MAX_ENTRIES] (locationId, deviceKey) pairs, evicting
 * the least-recently-updated pair; at most [MAX_DAYS] day-buckets per pair.
 */
class LocationBaseline(private val clock: () -> Long = System::currentTimeMillis) {

    private data class DayBucket(val epochDay: Long) {
        var count: Int = 0
    }

    private data class Entry(val buckets: LinkedHashMap<Long, DayBucket>) {
        var lastUpdated: Long = 0
    }

    private val entries = HashMap<Pair<String, String>, Entry>()
    /** Distinct observation days per location, used to judge baseline maturity. */
    private val locationDays = HashMap<String, MutableSet<Long>>()

    @Synchronized
    fun observe(locationId: String, deviceKey: String, timestamp: Long = clock()) {
        if (timestamp < 0) return
        val key = locationId to deviceKey
        val day = TimeUnit.MILLISECONDS.toDays(timestamp)
        val entry = entries.getOrPut(key) { Entry(LinkedHashMap()) }
        entry.lastUpdated = timestamp
        entry.buckets.getOrPut(day) { DayBucket(day) }.count++
        // Per-entry 30-day retention.
        val cutoff = day - MAX_DAYS
        entry.buckets.keys.removeAll { it < cutoff }
        // Location maturity tracking, capped at the same window.
        locationDays.getOrPut(locationId) { LinkedHashSet() }.apply {
            add(day)
            removeAll { it < cutoff }
        }
        if (entries.size > MAX_ENTRIES) evictLeastRecentlyUpdated()
    }

    /** Days on which this specific device was observed at this location (within window). */
    @Synchronized
    fun daysObserved(locationId: String, deviceKey: String): Int {
        val cutoff = TimeUnit.MILLISECONDS.toDays(clock()) - MAX_DAYS
        return entries[locationId to deviceKey]?.buckets?.count { it.key >= cutoff } ?: 0
    }

    /** Total sighting count for this device at this location within the window. */
    @Synchronized
    fun totalSightings(locationId: String, deviceKey: String): Int {
        val cutoff = TimeUnit.MILLISECONDS.toDays(clock()) - MAX_DAYS
        return entries[locationId to deviceKey]?.buckets?.values?.filter { it.epochDay >= cutoff }
            ?.sumOf { it.count } ?: 0
    }

    /**
     * True only when the LOCATION has a mature baseline (>= [minDays] distinct observed
     * days of any device activity) AND this device has been seen on fewer than [minDays]
     * of those days. Otherwise the baseline cannot judge, and callers must fall back to
     * [isUnknown]/existing conservative rules instead of implying novelty.
     */
    @Synchronized
    fun isNewArrival(locationId: String, deviceKey: String, minDays: Int = MIN_DAYS): Boolean {
        if (locationMaturityDays(locationId) < minDays) return false
        return daysObserved(locationId, deviceKey) < minDays
    }

    /** True when this location has too little history (< [minDays] distinct days) to judge anyone. */
    @Synchronized
    fun isUnknown(locationId: String, deviceKey: String, minDays: Int = MIN_DAYS): Boolean =
        locationMaturityDays(locationId) < minDays || entries[locationId to deviceKey] == null

    /**
     * Human-readable evidence lines for the STATIONARY module. Never states surveillance
     * intent; never contains raw deviceKey/locationId values.
     */
    @Synchronized
    fun summarizeForEvidence(locationId: String, deviceKey: String): List<String> {
        val maturity = locationMaturityDays(locationId)
        val deviceDays = daysObserved(locationId, deviceKey)
        val sightings = totalSightings(locationId, deviceKey)
        val lines = mutableListOf<String>()
        if (maturity == 0) {
            lines += "No learned baseline exists for this place yet"
            lines += "Classification: unknown (no baseline)"
            return lines
        }
        lines += "Baseline: $maturity day(s) of observation history at this place"
        if (deviceDays == 0) {
            lines += "This device has not been recorded here before in the baseline window"
            lines += "Classification: new arrival (low confidence)"
            return lines
        }
        lines += "This device was seen on $deviceDays of those baseline day(s), $sightings sighting(s) total"
        lines += if (maturity < MIN_DAYS) {
            "Classification: unknown (baseline younger than $MIN_DAYS days)"
        } else if (deviceDays < MIN_DAYS) {
            "Classification: new arrival (low confidence)"
        } else {
            "Classification: recurring presence (familiarity is not trust)"
        }
        return lines
    }

    private fun locationMaturityDays(locationId: String): Int =
        locationDays[locationId]?.size ?: 0

    private fun evictLeastRecentlyUpdated() {
        val victim = entries.minByOrNull { it.value.lastUpdated } ?: return
        entries.remove(victim.key)
    }

    companion object {
        /** Minimum distinct observed days before a location's baseline can judge novelty. */
        const val MIN_DAYS = 3
        /** Observation window per entry and per location, in days. */
        const val MAX_DAYS = 30L
        /** Maximum tracked (locationId, deviceKey) pairs. */
        const val MAX_ENTRIES = 2048
    }
}
