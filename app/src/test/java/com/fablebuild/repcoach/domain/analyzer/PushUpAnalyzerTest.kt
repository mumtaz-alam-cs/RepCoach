package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.Landmark
import com.fablebuild.repcoach.domain.model.RepPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class PushUpAnalyzerTest {

    private fun analyzer() = PushUpAnalyzer(smoothingAlpha = 1f)

    private var timestampMs = 0L

    private fun nextTimestamp(): Long {
        timestampMs += 600L
        return timestampMs
    }

    /**
     * Side-view plank facing right: shoulder→hip→knee lie on a horizontal line
     * (or the hip drops when [sagging]). The wrist is placed by rotating the
     * elbow→shoulder direction by [elbowAngleDeg].
     */
    private fun plankPose(elbowAngleDeg: Float, sagging: Boolean = false): BodyPose {
        val landmarks = MutableList(BodyPose.LANDMARK_COUNT) { Landmark(0f, 0f, 0f, 0f) }
        val shoulder = Landmark(0.3f, 0.5f)
        val elbow = Landmark(0.3f, 0.65f)
        val theta = Math.toRadians(elbowAngleDeg.toDouble())
        val wrist = Landmark(
            (0.3 + 0.15 * sin(theta)).toFloat(),
            (0.65 - 0.15 * cos(theta)).toFloat(),
        )
        landmarks[BodyPose.RIGHT_SHOULDER] = shoulder
        landmarks[BodyPose.RIGHT_ELBOW] = elbow
        landmarks[BodyPose.RIGHT_WRIST] = wrist
        landmarks[BodyPose.RIGHT_HIP] = Landmark(0.55f, if (sagging) 0.62f else 0.5f)
        landmarks[BodyPose.RIGHT_KNEE] = Landmark(0.8f, 0.5f)
        return BodyPose(landmarks, nextTimestamp())
    }

    @Test
    fun `full push-up cycle counts one rep`() {
        val analyzer = analyzer()
        val reps = listOf(175f, 120f, 85f, 120f, 175f)
            .count { analyzer.analyze(plankPose(it)).repCompleted }
        assertEquals(1, reps)
    }

    @Test
    fun `sagging hips trigger a critical posture warning even between reps`() {
        val result = analyzer().analyze(plankPose(elbowAngleDeg = 175f, sagging = true))
        assertTrue(
            "expected posture warning, got ${result.feedback}",
            result.feedback.any {
                it.severity == FormFeedback.Severity.CRITICAL && it.message.contains("Straighten")
            },
        )
    }

    @Test
    fun `straight body line produces no posture warning`() {
        val result = analyzer().analyze(plankPose(elbowAngleDeg = 175f))
        assertTrue(result.feedback.isEmpty())
    }

    @Test
    fun `lowering is eccentric and pressing up is concentric`() {
        val analyzer = analyzer()
        assertEquals(RepPhase.IDLE, analyzer.analyze(plankPose(175f)).phase)
        assertEquals(RepPhase.ECCENTRIC, analyzer.analyze(plankPose(120f)).phase)
        assertEquals(RepPhase.CONCENTRIC, analyzer.analyze(plankPose(85f)).phase)
        assertEquals(RepPhase.CONCENTRIC, analyzer.analyze(plankPose(120f)).phase)
    }
}
