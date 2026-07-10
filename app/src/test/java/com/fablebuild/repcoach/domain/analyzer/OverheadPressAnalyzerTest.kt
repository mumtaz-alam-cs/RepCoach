package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.Landmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class OverheadPressAnalyzerTest {

    private fun analyzer() = OverheadPressAnalyzer(smoothingAlpha = 1f)

    private var timestampMs = 0L

    private fun nextTimestamp(): Long {
        timestampMs += 600L
        return timestampMs
    }

    /**
     * Pressing rig: the shoulder sits *below* the elbow (arm overhead-ish) so a
     * growing elbow angle drives the wrist upward past the nose. [noseY] sets
     * the "head height" the wrist must clear.
     */
    private fun pressPose(elbowAngleDeg: Float, noseY: Float = 0.45f): BodyPose {
        val landmarks = MutableList(BodyPose.LANDMARK_COUNT) { Landmark(0f, 0f, 0f, 0f) }
        val elbow = Landmark(0.5f, 0.5f)
        val shoulder = Landmark(0.5f, 0.62f)
        val theta = Math.toRadians(elbowAngleDeg.toDouble())
        // elbow→shoulder direction is (0, 1); rotate it by the elbow angle.
        val wrist = Landmark(
            (0.5 - 0.12 * sin(theta)).toFloat(),
            (0.5 + 0.12 * cos(theta)).toFloat(),
        )
        landmarks[BodyPose.RIGHT_SHOULDER] = shoulder
        landmarks[BodyPose.RIGHT_ELBOW] = elbow
        landmarks[BodyPose.RIGHT_WRIST] = wrist
        landmarks[BodyPose.NOSE] = Landmark(0.5f, noseY)
        return BodyPose(landmarks, nextTimestamp())
    }

    @Test
    fun `press to lockout overhead counts one rep`() {
        val analyzer = analyzer()
        var reps = 0
        listOf(80f, 120f, 170f, 120f, 80f).forEach { angle ->
            if (analyzer.analyze(pressPose(angle)).repCompleted) reps++
        }
        assertEquals(1, reps)
    }

    @Test
    fun `lockout that never rises above the head does not count`() {
        val analyzer = analyzer()
        var reps = 0
        var noRepCalled = false
        // Nose placed impossibly high so the wrist never clears it.
        listOf(80f, 120f, 170f, 120f, 80f).forEach { angle ->
            val result = analyzer.analyze(pressPose(angle, noseY = 0.05f))
            if (result.repCompleted) reps++
            if (result.feedback.any { it.message.contains("No rep") }) noRepCalled = true
        }
        assertEquals(0, reps)
        assertTrue(noRepCalled)
    }
}
