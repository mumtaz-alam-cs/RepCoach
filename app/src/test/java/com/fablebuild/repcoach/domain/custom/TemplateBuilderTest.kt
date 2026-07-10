package com.fablebuild.repcoach.domain.custom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplateBuilderTest {

    /**
     * Synthetic recording: one channel oscillates as a triangle wave (like a
     * joint cycling through reps), the rest hold still at 90°.
     */
    private fun triangleFrames(
        movingChannel: Int,
        highDeg: Float,
        lowDeg: Float,
        cycles: Int = 4,
        framesPerCycle: Int = 40,
        frameGapMs: Long = 100L,
    ): List<AngleFrame> {
        val frames = mutableListOf<AngleFrame>()
        var timestamp = 0L
        repeat(cycles) {
            for (i in 0 until framesPerCycle) {
                val half = framesPerCycle / 2
                val value = if (i < half) {
                    highDeg - (highDeg - lowDeg) * i / half
                } else {
                    lowDeg + (highDeg - lowDeg) * (i - half) / half
                }
                val angles = FloatArray(StandardJoints.ALL.size) { 90f }
                angles[movingChannel] = value
                frames += AngleFrame(timestamp, angles)
                timestamp += frameGapMs
            }
        }
        // End back at the top so the final rep closes.
        val finalAngles = FloatArray(StandardJoints.ALL.size) { 90f }
        finalAngles[movingChannel] = highDeg
        frames += AngleFrame(timestamp, finalAngles)
        return frames
    }

    @Test
    fun `learns a knee-driven movement and counts its reps`() {
        val kneeChannel = StandardJoints.ALL.indexOfFirst { it.label == "left knee" }
        val result = TemplateBuilder.build(
            name = "Test squat",
            frames = triangleFrames(kneeChannel, highDeg = 170f, lowDeg = 80f),
        )
        assertTrue("expected success, got $result", result.isSuccess)
        val built = result.getOrThrow()
        assertEquals(kneeChannel, built.template.primaryJointIndex)
        assertEquals("left knee", built.primaryJointLabel)
        assertFalse("starts at the top → not inverted", built.template.inverted)
        assertTrue("expected ≥3 reps, got ${built.detectedReps}", built.detectedReps >= 3)
        assertTrue("secondary joints should form an envelope", built.template.envelope.isNotEmpty())
    }

    @Test
    fun `detects an inverted movement that starts at the bottom`() {
        val shoulderChannel = StandardJoints.ALL.indexOfFirst { it.label == "right shoulder" }
        // Starts at 20° (arms down) and rises to 150° — raise-like.
        val frames = triangleFrames(shoulderChannel, highDeg = 150f, lowDeg = 20f)
            .map { frame ->
                // Triangle starts at the HIGH value; flip the channel so the
                // movement starts at its minimum instead.
                val flipped = frame.angles.copyOf()
                flipped[shoulderChannel] = 170f - flipped[shoulderChannel]
                AngleFrame(frame.timestampMs, flipped)
            }
        val result = TemplateBuilder.build(name = "Raise", frames = frames)
        assertTrue("expected success, got $result", result.isSuccess)
        assertTrue(result.getOrThrow().template.inverted)
    }

    @Test
    fun `rejects a recording with no repeating movement`() {
        val stillFrames = (0 until 100).map { index ->
            AngleFrame(index * 100L, FloatArray(StandardJoints.ALL.size) { 90f })
        }
        assertTrue(TemplateBuilder.build("Nothing", stillFrames).isFailure)
    }

    @Test
    fun `rejects a recording that is too short`() {
        val frames = (0 until 10).map { index ->
            AngleFrame(index * 100L, FloatArray(StandardJoints.ALL.size) { 90f })
        }
        assertTrue(TemplateBuilder.build("Short", frames).isFailure)
    }
}
