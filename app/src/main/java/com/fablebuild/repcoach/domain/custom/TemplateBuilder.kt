package com.fablebuild.repcoach.domain.custom

import com.fablebuild.repcoach.domain.analyzer.AngleMath
import com.fablebuild.repcoach.domain.analyzer.HysteresisRepCounter
import com.fablebuild.repcoach.domain.model.BodyPose
import kotlin.math.sqrt

/** One recorded frame: timestamp + the 8 standard joint angles (NaN = joint not visible). */
data class AngleFrame(
    val timestampMs: Long,
    val angles: FloatArray,
)

/** A successfully learned movement, ready to save. */
data class BuiltTemplate(
    val template: ExerciseTemplate,
    val detectedReps: Int,
    val primaryJointLabel: String,
)

/**
 * Learns a rep-countable movement from a reference recording of 3+ good reps.
 *
 * How: sample all 8 standard joint angles per frame → the joint with the
 * largest motion range is the movement's primary signal → hysteresis thresholds
 * come from that signal's own percentiles → the other joints' positions at the
 * bottom of the movement become a form envelope checked during workouts.
 */
object TemplateBuilder {

    private const val MIN_FRAMES = 30
    private const val MIN_PRIMARY_RANGE_DEG = 40f
    private const val MIN_VALID_FRACTION = 0.6f
    private const val MIN_DETECTED_REPS = 2

    fun sampleFrame(pose: BodyPose, minVisibility: Float = 0.5f): AngleFrame {
        val angles = FloatArray(StandardJoints.ALL.size)
        StandardJoints.ALL.forEachIndexed { index, joint ->
            angles[index] = if (joint.isVisible(pose, minVisibility)) {
                val (first, vertex, last) = joint.landmarksOf(pose)
                AngleMath.jointAngle(first, vertex, last)
            } else {
                Float.NaN
            }
        }
        return AngleFrame(pose.timestampMs, angles)
    }

    fun build(name: String, frames: List<AngleFrame>): Result<BuiltTemplate> {
        if (frames.size < MIN_FRAMES) {
            return Result.failure(
                IllegalArgumentException("Recording too short — hold the pose in frame and do at least 3 reps."),
            )
        }

        // Smooth each channel and measure its usable motion range.
        val channelCount = StandardJoints.ALL.size
        val smoothed = Array(channelCount) { channel ->
            smoothChannel(frames.map { it.angles[channel] })
        }

        var bestChannel = -1
        var bestRange = 0f
        for (channel in 0 until channelCount) {
            val valid = smoothed[channel].filter { !it.isNaN() }
            if (valid.size < frames.size * MIN_VALID_FRACTION) continue
            val range = percentile(valid, 0.9f) - percentile(valid, 0.1f)
            if (range > bestRange) {
                bestRange = range
                bestChannel = channel
            }
        }
        if (bestChannel < 0 || bestRange < MIN_PRIMARY_RANGE_DEG) {
            return Result.failure(
                IllegalArgumentException(
                    "Couldn't detect a repeating movement — make sure your whole body is visible and the reps are big, deliberate motions.",
                ),
            )
        }

        val raw = smoothed[bestChannel]
        val valid = raw.filter { !it.isNaN() }
        val p10 = percentile(valid, 0.1f)
        val p90 = percentile(valid, 0.9f)

        // Does the movement start near its max (curl-like) or its min (raise-like)?
        val leadIn = raw.take((frames.size * 0.15f).toInt().coerceAtLeast(3)).filter { !it.isNaN() }
        val startsHigh = leadIn.isNotEmpty() && leadIn.average() >= (p10 + p90) / 2.0
        val inverted = !startsHigh

        // Everything below operates in counter-signal space (inverted if needed).
        fun toSignal(angle: Float): Float = if (inverted) 180f - angle else angle
        val signal = raw.map { if (it.isNaN()) Float.NaN else toSignal(it) }
        val sLow = minOf(toSignal(p10), toSignal(p90))
        val sHigh = maxOf(toSignal(p10), toSignal(p90))
        val sRange = sHigh - sLow

        val lowThreshold = sLow + 0.2f * sRange
        val highThreshold = sHigh - 0.15f * sRange
        val partialBelow = (lowThreshold + highThreshold) / 2f

        // Verify the template actually counts the recorded reps.
        val counter = HysteresisRepCounter(
            highThresholdDeg = highThreshold,
            lowThresholdDeg = lowThreshold,
            partialAttemptBelowDeg = partialBelow,
            minRepDurationMs = 300L,
            adaptToRangeOfMotion = false,
        )
        var reps = 0
        var bottomStreak = false
        val bottomFrameIndices = mutableListOf<Int>()
        signal.forEachIndexed { index, value ->
            if (value.isNaN()) return@forEachIndexed
            val update = counter.update(value, frames[index].timestampMs)
            if (update.repCompleted) reps++
            // Collect frames at the bottom of the movement for the form envelope.
            val atBottom = value <= sLow + 0.1f * sRange
            if (atBottom && !bottomStreak) bottomStreak = true
            if (atBottom) bottomFrameIndices += index
            if (!atBottom) bottomStreak = false
        }
        if (reps < MIN_DETECTED_REPS) {
            return Result.failure(
                IllegalArgumentException(
                    "Only detected $reps rep(s) — record at least 3 slow, full-range reps.",
                ),
            )
        }

        val envelope = buildEnvelope(smoothed, bottomFrameIndices, excludeChannel = bestChannel)

        val template = ExerciseTemplate(
            name = name,
            primaryJointIndex = bestChannel,
            inverted = inverted,
            highThresholdDeg = highThreshold,
            lowThresholdDeg = lowThreshold,
            partialBelowDeg = partialBelow,
            envelope = envelope,
        )
        return Result.success(
            BuiltTemplate(
                template = template,
                detectedReps = reps,
                primaryJointLabel = StandardJoints.ALL[bestChannel].label,
            ),
        )
    }

    private fun buildEnvelope(
        smoothed: Array<List<Float>>,
        bottomFrames: List<Int>,
        excludeChannel: Int,
    ): List<EnvelopeCheck> {
        if (bottomFrames.size < 5) return emptyList()
        val checks = mutableListOf<EnvelopeCheck>()
        smoothed.forEachIndexed { channel, values ->
            if (channel == excludeChannel) return@forEachIndexed
            val samples = bottomFrames.mapNotNull { index ->
                values[index].takeUnless { it.isNaN() }
            }
            if (samples.size < 5) return@forEachIndexed
            val mean = samples.average().toFloat()
            val std = sqrt(samples.map { (it - mean) * (it - mean) }.average()).toFloat()
            checks += EnvelopeCheck(
                jointIndex = channel,
                meanAtBottomDeg = mean,
                toleranceDeg = maxOf(18f, 2.5f * std),
            )
        }
        return checks
    }

    private fun smoothChannel(values: List<Float>, alpha: Float = 0.3f): List<Float> {
        var ema = Float.NaN
        return values.map { value ->
            if (value.isNaN()) return@map ema // hold last good value; NaN until first sample
            ema = if (ema.isNaN()) value else ema + alpha * (value - ema)
            ema
        }
    }

    private fun percentile(sorted: List<Float>, fraction: Float): Float {
        if (sorted.isEmpty()) return Float.NaN
        val ordered = sorted.sorted()
        val index = ((ordered.size - 1) * fraction).toInt().coerceIn(0, ordered.size - 1)
        return ordered[index]
    }
}
