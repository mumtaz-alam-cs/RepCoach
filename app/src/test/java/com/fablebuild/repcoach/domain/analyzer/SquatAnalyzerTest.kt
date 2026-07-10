package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.Landmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SquatAnalyzerTest {

    private fun analyzer() = SquatAnalyzer(smoothingAlpha = 1f)

    private var timestampMs = 0L

    private fun nextTimestamp(): Long {
        timestampMs += 600L
        return timestampMs
    }

    private fun pose(
        shoulder: Landmark,
        hip: Landmark,
        knee: Landmark = Landmark(0.5f, 0.7f),
        ankle: Landmark = Landmark(0.5f, 0.9f),
    ): BodyPose {
        val landmarks = MutableList(BodyPose.LANDMARK_COUNT) { Landmark(0f, 0f, 0f, 0f) }
        landmarks[BodyPose.RIGHT_SHOULDER] = shoulder
        landmarks[BodyPose.RIGHT_HIP] = hip
        landmarks[BodyPose.RIGHT_KNEE] = knee
        landmarks[BodyPose.RIGHT_ANKLE] = ankle
        return BodyPose(landmarks, nextTimestamp())
    }

    /** Standing tall: hip, knee, ankle stacked → knee angle 180°. */
    private fun standing() = pose(
        shoulder = Landmark(0.5f, 0.25f),
        hip = Landmark(0.5f, 0.5f),
    )

    /** Deep squat, chest up: knee ≈ 99°, torso ~17° from vertical. */
    private fun deepSquat() = pose(
        shoulder = Landmark(0.55f, 0.45f),
        hip = Landmark(0.62f, 0.68f),
    )

    /** Deep squat folded forward: torso ~60° from vertical. */
    private fun foldedSquat() = pose(
        shoulder = Landmark(0.85f, 0.55f),
        hip = Landmark(0.62f, 0.68f),
    )

    @Test
    fun `full squat cycle counts one rep with clean form`() {
        val analyzer = analyzer()
        var reps = 0
        var criticals = 0
        listOf(standing(), deepSquat(), standing()).forEach {
            val result = analyzer.analyze(it)
            if (result.repCompleted) reps++
            criticals += result.feedback.count { fb -> fb.severity == FormFeedback.Severity.CRITICAL }
        }
        assertEquals(1, reps)
        assertEquals(0, criticals)
    }

    @Test
    fun `folding forward mid-squat triggers the chest-up warning`() {
        val analyzer = analyzer()
        analyzer.analyze(standing())
        val result = analyzer.analyze(foldedSquat())
        assertTrue(
            "expected chest-up warning, got ${result.feedback}",
            result.feedback.any {
                it.severity == FormFeedback.Severity.CRITICAL && it.message.contains("Chest up")
            },
        )
    }
}
