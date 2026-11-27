package com.voxguardian.core.observation

import com.voxguardian.core.model.Observation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Centralized bus for publishing and subscribing to normalized observations.
 *
 * All detectors must subscribe via [observations] rather than initiating their own scans.
 * Publications should already be normalized/deduplicated (see [ObservationNormalizer]).
 */
interface ObservationBus {
    /** Flow of all published observations; subscribers receive real-time updates. */
    val observations: SharedFlow<Observation>

    /**
     * Publishes a new observation to the bus.
     *
     * @param o The observation to publish (already normalized).
     */
    suspend fun publish(o: Observation)
}

/**
 * Default [ObservationBus] implementation using a MutableSharedFlow.
 *
 * A generous buffer absorbs scan-result bursts (e.g., a batched BLE scan callback);
 * DROP_OLDEST favors recency over blocking producers. Battery-sensitive consumers
 * should collect lazily rather than holding eager buffers.
 */
class DefaultObservationBus(private val scope: CoroutineScope) : ObservationBus {

    private val _observations = MutableSharedFlow<Observation>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    override val observations: SharedFlow<Observation> = _observations

    override suspend fun publish(o: Observation) {
        _observations.emit(o)
    }
}

