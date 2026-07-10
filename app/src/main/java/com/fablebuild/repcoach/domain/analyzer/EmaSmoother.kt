package com.fablebuild.repcoach.domain.analyzer

/**
 * Exponential moving average over a stream of angles, damping single-frame
 * landmark jitter before it reaches the rep state machine.
 *
 * @param alpha weight of the newest sample in (0, 1]; 1 disables smoothing.
 */
internal class EmaSmoother(private val alpha: Float) {
    private var value: Float? = null

    fun smooth(raw: Float): Float {
        val next = value?.let { it + alpha * (raw - it) } ?: raw
        value = next
        return next
    }

    fun reset() {
        value = null
    }
}
