package com.fablebuild.repcoach.domain.analyzer

import kotlin.math.max
import kotlin.math.min

/**
 * The rep state machine shared by all exercises.
 *
 * Every tracked exercise is a cycle of one primary angle: it starts HIGH
 * (arm extended / standing / dead hang), travels below the low threshold
 * (curled / chest down / chin up / hip hinged), and returns above the high
 * threshold — which completes exactly one rep.
 *
 * Accuracy mechanisms, layered:
 *
 * 1. **Hysteresis band** — noise oscillating around either single threshold can
 *    never complete a rep, because completion requires crossing *both*.
 * 2. **Cascading transitions** — after a dropped camera frame the angle can jump
 *    far enough to pass HIGH → DESCENDING → LOW in one [update]; guards are
 *    mutually exclusive per angle, so the loop settles in ≤ 3 passes.
 * 3. **Minimum rep duration** ([minRepDurationMs]) — a full cycle faster than a
 *    human can move is a tracking glitch; it's rejected (and flagged `tooFast`
 *    so the analyzer can coach "slow down" when it's borderline-human).
 * 4. **Range-of-motion adaptation** — after each completed rep the thresholds
 *    drift toward percentiles of the user's *observed* motion (bounded around
 *    the defaults), so someone with a shallower or deeper natural range still
 *    counts reliably.
 * 5. **Stuck-state recovery** — if the user is clearly cycling (≥ 50° of motion)
 *    but never crosses the default thresholds, after [STUCK_RECOVERY_MS] the
 *    thresholds re-center on what was actually observed instead of counting
 *    nothing forever.
 */
internal class HysteresisRepCounter(
    highThresholdDeg: Float,
    lowThresholdDeg: Float,
    /** A reversal that got below this angle counts as a real (failed) rep attempt. */
    private val partialAttemptBelowDeg: Float,
    /** Full cycles faster than this are rejected as tracking glitches. 0 disables. */
    private val minRepDurationMs: Long = 0L,
    /** Enables mechanisms 4 and 5. Requires real timestamps in [update]. */
    private val adaptToRangeOfMotion: Boolean = true,
) {
    enum class Phase { HIGH, DESCENDING, LOW, ASCENDING }

    data class Update(
        /** True on exactly the frame that closes a full HIGH → LOW → HIGH cycle. */
        val repCompleted: Boolean,
        /** Turned back toward HIGH without reaching LOW, after a genuine attempt. */
        val partialAttempt: Boolean,
        /** Started returning but dropped back to LOW without reaching HIGH. */
        val incompleteReturn: Boolean,
        /** A full cycle happened but too fast to be a real rep; it was not counted. */
        val tooFast: Boolean,
        val phase: Phase,
    )

    private val initialHighDeg = highThresholdDeg
    private val initialLowDeg = lowThresholdDeg

    /** Current (possibly adapted) thresholds; reset() restores the defaults. */
    var highDeg: Float = highThresholdDeg
        private set
    var lowDeg: Float = lowThresholdDeg
        private set

    var phase: Phase = Phase.HIGH
        private set

    // Extremes within the current rep cycle (for partial detection + adaptation).
    private var cycleMinDeg = Float.MAX_VALUE
    private var cycleMaxDeg = -Float.MAX_VALUE
    private var cycleStartMs = 0L

    // Extremes across the whole session (for stuck-state recovery).
    private var sessionMinDeg = Float.MAX_VALUE
    private var sessionMaxDeg = -Float.MAX_VALUE

    fun update(angleDeg: Float, timestampMs: Long = 0L): Update {
        sessionMinDeg = min(sessionMinDeg, angleDeg)
        sessionMaxDeg = max(sessionMaxDeg, angleDeg)

        var repCompleted = false
        var partialAttempt = false
        var incompleteReturn = false
        var tooFast = false

        var transitioned = true
        while (transitioned) {
            transitioned = false
            when (phase) {
                Phase.HIGH -> {
                    if (angleDeg < highDeg) {
                        phase = Phase.DESCENDING
                        cycleMinDeg = angleDeg
                        cycleMaxDeg = angleDeg
                        cycleStartMs = timestampMs
                        transitioned = true
                    }
                }

                Phase.DESCENDING -> {
                    trackCycleExtremes(angleDeg)
                    when {
                        angleDeg <= lowDeg -> {
                            phase = Phase.LOW
                            transitioned = true
                        }

                        angleDeg >= highDeg -> {
                            phase = Phase.HIGH
                            if (cycleMinDeg < partialAttemptBelowDeg) {
                                partialAttempt = true
                            }
                        }
                    }
                }

                Phase.LOW -> {
                    trackCycleExtremes(angleDeg)
                    if (angleDeg > lowDeg) {
                        phase = Phase.ASCENDING
                        transitioned = true
                    }
                }

                Phase.ASCENDING -> {
                    trackCycleExtremes(angleDeg)
                    when {
                        angleDeg >= highDeg -> {
                            phase = Phase.HIGH
                            val cycleMs = timestampMs - cycleStartMs
                            if (minRepDurationMs > 0 && timestampMs > 0 && cycleMs < minRepDurationMs) {
                                tooFast = true
                            } else {
                                repCompleted = true
                                if (adaptToRangeOfMotion) adaptThresholds()
                            }
                        }

                        angleDeg <= lowDeg -> {
                            phase = Phase.LOW
                            incompleteReturn = true
                        }
                    }
                }
            }
        }

        maybeRecoverFromStuckThresholds(timestampMs)

        return Update(repCompleted, partialAttempt, incompleteReturn, tooFast, phase)
    }

    fun reset() {
        phase = Phase.HIGH
        highDeg = initialHighDeg
        lowDeg = initialLowDeg
        cycleMinDeg = Float.MAX_VALUE
        cycleMaxDeg = -Float.MAX_VALUE
        cycleStartMs = 0L
        sessionMinDeg = Float.MAX_VALUE
        sessionMaxDeg = -Float.MAX_VALUE
    }

    private fun trackCycleExtremes(angleDeg: Float) {
        cycleMinDeg = min(cycleMinDeg, angleDeg)
        cycleMaxDeg = max(cycleMaxDeg, angleDeg)
    }

    /**
     * Personalizes the thresholds to the lifter: drift toward percentile-style
     * targets inside the observed cycle range, bounded so a single weird rep
     * can't drag the thresholds somewhere unusable.
     */
    private fun adaptThresholds() {
        val range = cycleMaxDeg - cycleMinDeg
        if (range < MIN_ADAPT_RANGE_DEG) return
        val targetLow = (cycleMinDeg + 0.2f * range)
            .coerceIn(initialLowDeg - 15f, initialLowDeg + 25f)
        val targetHigh = (cycleMaxDeg - 0.15f * range)
            .coerceIn(initialHighDeg - 25f, initialHighDeg + 10f)
        lowDeg = 0.7f * lowDeg + 0.3f * targetLow
        highDeg = 0.7f * highDeg + 0.3f * targetHigh
    }

    /**
     * If the user has been mid-cycle for a long time while clearly moving
     * through a large range, the default thresholds don't fit their body or
     * camera angle — re-center on the observed motion so counting can start.
     */
    private fun maybeRecoverFromStuckThresholds(timestampMs: Long) {
        if (!adaptToRangeOfMotion || timestampMs <= 0L || phase == Phase.HIGH) return
        if (timestampMs - cycleStartMs < STUCK_RECOVERY_MS) return
        val range = sessionMaxDeg - sessionMinDeg
        if (range < STUCK_MIN_RANGE_DEG) return
        lowDeg = sessionMinDeg + 0.25f * range
        highDeg = sessionMaxDeg - 0.2f * range
        cycleStartMs = timestampMs
    }

    private companion object {
        const val MIN_ADAPT_RANGE_DEG = 40f
        const val STUCK_RECOVERY_MS = 8_000L
        const val STUCK_MIN_RANGE_DEG = 50f
    }
}
