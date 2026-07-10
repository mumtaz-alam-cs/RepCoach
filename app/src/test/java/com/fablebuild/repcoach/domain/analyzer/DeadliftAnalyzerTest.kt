package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.Landmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadliftAnalyzerTest {

    private fun analyzer() = DeadliftAnalyzer(smoothingAlpha = 1f)

    private var timestampMs = 0L

    private fun nextTimestamp(): Long {
        timestampMs += 600L
        return timestampMs
    }

    private fun pose(
        shoulder: Landmark,
        hip: Landmark,
        knee: Landmark,
        ankle: Landmark = Landmark(0.5f, 0.9f),
    ): BodyPose {
        val landmarks = MutableList(BodyPose.LANDMARK_COUNT) { Landmark(0f, 0f, 0f, 0f) }
        landmarks[BodyPose.RIGHT_SHOULDER] = shoulder
        landmarks[BodyPose.RIGHT_HIP] = hip
        landmarks[BodyPose.RIGHT_KNEE] = knee
        landmarks[BodyPose.RIGHT_ANKLE] = ankle
        return BodyPose(landmarks, nextTimestamp())
    }

    /** Upright lockout: shoulder, hip, knee, ankle stacked vertically. */
    private fun standing() = pose(
        shoulder = Landmark(0.5f, 0.25f),
        hip = Landmark(0.5f, 0.5f),
        knee = Landmark(0.5f, 0.7f),
    )

    /** Good bottom position: deep hinge (~99°), bent knees (~151°), torso ~59° from vertical. */
    private fun goodBottom() = pose(
        shoulder = Landmark(0.3f, 0.4f),
        hip = Landmark(0.55f, 0.55f),
        knee = Landmark(0.48f, 0.72f),
    )

    /** Classic fault: knees locked (180°), torso near horizontal (~85° from vertical). */
    private fun stiffLegged() = pose(
        shoulder = Landmark(0.25f, 0.48f),
        hip = Landmark(0.5f, 0.5f),
        knee = Landmark(0.5f, 0.7f),
    )

    @Test
    fun `full hinge cycle counts one rep with clean form`() {
        val analyzer = analyzer()
        var reps = 0
        var criticals = 0
        listOf(standing(), goodBottom(), standing()).forEach {
            val result = analyzer.analyze(it)
            if (result.repCompleted) reps++
            criticals += result.feedback.count { fb -> fb.severity == FormFeedback.Severity.CRITICAL }
        }
        assertEquals(1, reps)
        assertEquals("clean form should produce no critical warnings", 0, criticals)
    }

    @Test
    fun `straight knees with a horizontal torso trigger the rounding-back warning`() {
        val analyzer = analyzer()
        analyzer.analyze(standing())
        val result = analyzer.analyze(stiffLegged())
        assertTrue(
            "expected rounding warning, got ${result.feedback}",
            result.feedback.any {
                it.severity == FormFeedback.Severity.CRITICAL && it.message.contains("Rounding")
            },
        )
    }

    @Test
    fun `low visibility asks for a side-on position`() {
        val landmarks = MutableList(BodyPose.LANDMARK_COUNT) { Landmark(0f, 0f, 0f, 0f) }
        val result = analyzer().analyze(BodyPose(landmarks, nextTimestamp()))
        assertTrue(result.feedback.any { it.message.contains("side-on") })
    }
}
