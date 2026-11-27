package com.voxguardian.core.observation

import com.voxguardian.core.model.Observation
import java.security.MessageDigest
import java.util.UUID

interface ObservationNormalizer {
    fun normalize(raw: Observation): Observation?
    companion object { const val WINDOW_MS = 2_000L }
}

/** Bounded duplicate cache. Independent source/payload/service changes remain visible. */
class DefaultObservationNormalizer(private val clock: () -> Long = System::currentTimeMillis) : ObservationNormalizer {
    private val seenKeys = LinkedHashMap<String, Long>(64, .75f, true)
    internal val retainedKeyCount: Int get() = synchronized(seenKeys) { seenKeys.size }
    companion object { const val CAPACITY = 512 }

    override fun normalize(raw: Observation): Observation? {
        val bytes = buildString {
            append(raw.sourceType); append('|'); append(raw.address?.uppercase()); append('|')
            raw.manufacturerData.toSortedMap().forEach { (company, payload) -> append(company); append(':'); append(payload.contentToString()); append('|') }
            append(raw.serviceUuids.map { it.lowercase() }.sorted()); append('|'); append(raw.raw)
        }.toByteArray()
        val key = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return synchronized(seenKeys) {
            val now = clock()
            val existing = seenKeys[key]
            if (existing != null && now - existing in 0 until ObservationNormalizer.WINDOW_MS) null
            else {
                if (seenKeys.size >= CAPACITY && key !in seenKeys) seenKeys.remove(seenKeys.keys.first())
                seenKeys[key] = now
                raw.copy(id = raw.id.ifBlank { UUID.randomUUID().toString() }, address = raw.address?.uppercase(),
                    serviceUuids = raw.serviceUuids.map { it.lowercase() }.distinct(),
                    manufacturerData = raw.manufacturerData.mapValues { it.value.copyOf() })
            }
        }
    }
}
