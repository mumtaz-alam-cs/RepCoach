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

class BicepCurlAnalyzerTest {

    // smoothingAlpha = 1 disables EMA lag so each synthetic frame is taken at face value.
    private fun analyzer() = BicepCurlAnalyzer(smoothingAlpha = 1f)

    private var timestampMs = 0L

    // Advance like a real ~1.7 fps-per-keyframe movement so the min-rep-duration
    // check sees human-speed cycles.
    private fun nextTimestamp(): Long {
        timestampMs += 600L
        return timestampMs
    }

    /**
     * Builds a 33-landmark pose whose right (or left) elbow angle is exactly [angleDeg].
     * Shoulder (0.5, 0.3) and elbow (0.5, 0.5) keep the upper arm vertical (no drift);
     * the wrist is placed by rotating the elbow→shoulder direction by [angleDeg].
     * All other landmarks have zero visibility, mimicking an off-frame body part.
     */
    private fun poseWithElbowAngle(
        angleDeg: Float,
        visibility: Float = 1f,
        useLeftArm: Boolean = false,
    ): BodyPose {
        val landmarks = MutableList(BodyPose.LANDMARK_COUNT) { Landmark(0f, 0f, 0f, 0f) }
        val theta = Math.toRadians(angleDeg.toDouble())
        val shoulder = Landmark(0.5f, 0.3f, 0f, visibility)
        val elbow = Landmark(0.5f, 0.5f, 0f, visibility)
        val wrist = Landmark(
            (0.5 + 0.2 * sin(theta)).toFloat(),
            (0.5 - 0.2 * cos(theta)).toFloat(),
            0f,
            visibility,
        )
        if (useLeftArm) {
            landmarks[BodyPose.LEFT_SHOULDER] = shoulder
            landmarks[BodyPose.LEFT_ELBOW] = elbow
            landmarks[BodyPose.LEFT_WRIST] = wrist
        } else {
            landmarks[BodyPose.RIGHT_SHOULDER] = shoulder
            landmarks[BodyPose.RIGHT_ELBOW] = elbow
            landmarks[BodyPose.RIGHT_WRIST] = wrist
        }
        return BodyPose(landmarks, nextTimestamp())
    }

    private fun countReps(analyzer: BicepCurlAnalyzer, angles: List<Float>): Int =
        angles.count { analyzer.analyze(poseWithElbowAngle(it)).repCompleted }

    @Test
    fun `full cycle counts exactly one rep`() {
        val reps = countReps(analyzer(), listOf(175f, 120f, 60f, 35f, 90f, 150f, 172f))
        assertEquals(1, reps)
    }

    @Test
    fun `two full cycles count two reps`() {
        val cycle = listOf(175f, 120f, 35f, 100f, 172f)
        val reps = countReps(analyzer(), cycle + cycle)
        assertEquals(2, reps)
    }

    @Test
    fun `jitter around the extended threshold counts zero reps`() {
        val reps = countReps(analyzer(), listOf(175f, 158f, 165f, 155f, 170f, 159f, 168f))
        assertEquals(0, reps)
    }

    @Test
    fun `bending without reaching full flexion counts zero reps and warns about partial rep`() {
        val analyzer = analyzer()
        var reps = 0
        val allFeedback = mutableListOf<FormFeedback>()
        listOf(175f, 120f, 90f, 130f, 170f).forEach { angle ->
            val result = analyzer.analyze(poseWithElbowAngle(angle))
            if (result.repCompleted) reps++
            allFeedback += result.feedback
        }
        assertEquals(0, reps)
        assertTrue(
            "expected a partial-rep warning, got $allFeedback",
            allFeedback.any { it.message.contains("Partial rep") },
        )
    }

    @Test
    fun `low visibility yields IDLE with move-into-frame feedback`() {
        val result = analyzer().analyze(poseWithElbowAngle(120f, visibility = 0.2f))
        assertEquals(RepPhase.IDLE, result.phase)
        assertTrue(result.feedback.any { it.message.contains("Move into frame") })
    }

    @Test
    fun `left arm is tracked when only the left arm is visible`() {
        val analyzer = analyzer()
        var reps = 0
        listOf(175f, 120f, 35f, 100f, 172f).forEach { angle ->
            if (analyzer.analyze(poseWithElbowAngle(angle, useLeftArm = true)).repCompleted) reps++
        }
        assertEquals(1, reps)
    }

    @Test
    fun `elbow drift during a rep triggers a critical warning`() {
        val analyzer = analyzer()
        analyzer.analyze(poseWithElbowAngle(175f))

        // Mid-rep frame with the upper arm leaning 45° from vertical (elbow swung forward)
        // and a ~90° elbow bend.
        val landmarks = MutableList(BodyPose.LANDMARK_COUNT) { Landmark(0f, 0f, 0f, 0f) }
        landmarks[BodyPose.RIGHT_SHOULDER] = Landmark(0.5f, 0.3f)
        landmarks[BodyPose.RIGHT_ELBOW] = Landmark(0.65f, 0.45f)
        landmarks[BodyPose.RIGHT_WRIST] = Landmark(0.5f, 0.6f)
        val result = analyzer.analyze(BodyPose(landmarks, nextTimestamp()))

        assertTrue(
            "expected an elbow-drift warning, got ${result.feedback}",
            result.feedback.any {
                it.severity == FormFeedback.Severity.CRITICAL && it.message.contains("elbow")
            },
        )
    }

    @Test
    fun `phases follow idle - concentric - eccentric - idle through a rep`() {
        val analyzer = analyzer()
        assertEquals(RepPhase.IDLE, analyzer.analyze(poseWithElbowAngle(175f)).phase)
        assertEquals(RepPhase.CONCENTRIC, analyzer.analyze(poseWithElbowAngle(100f)).phase)
        assertEquals(RepPhase.ECCENTRIC, analyzer.analyze(poseWithElbowAngle(35f)).phase)
        assertEquals(RepPhase.ECCENTRIC, analyzer.analyze(poseWithElbowAngle(120f)).phase)
        assertEquals(RepPhase.IDLE, analyzer.analyze(poseWithElbowAngle(172f)).phase)
    }

    @Test
    fun `reset returns the machine to the start state`() {
        val analyzer = analyzer()
        analyzer.analyze(poseWithElbowAngle(175f))
        analyzer.analyze(poseWithElbowAngle(35f))
        analyzer.reset()
        // After reset a fresh full cycle still counts exactly one rep.
        val reps = countReps(analyzer, listOf(175f, 35f, 172f))
        assertEquals(1, reps)
    }
}
