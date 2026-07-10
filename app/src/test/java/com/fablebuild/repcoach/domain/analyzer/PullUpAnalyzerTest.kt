package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.Landmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.assertFailsWith

class PullUpAnalyzerTest {

    private fun analyzer(type: ExerciseType = ExerciseType.PULL_UP) =
        PullUpAnalyzer(exerciseType = type, smoothingAlpha = 1f)

    private var timestampMs = 0L

    private fun nextTimestamp(): Long {
        timestampMs += 600L
        return timestampMs
    }

    /**
     * Hanging pose: the wrist is fixed at bar height (y = 0.2) and the shoulder
     * is placed by rotating the elbow→wrist (straight up) direction by
     * [elbowAngleDeg]. The nose is above the wrist when [chinOverBar].
     */
    private fun hangPose(elbowAngleDeg: Float, chinOverBar: Boolean = false): BodyPose {
        val landmarks = MutableList(BodyPose.LANDMARK_COUNT) { Landmark(0f, 0f, 0f, 0f) }
        val wrist = Landmark(0.5f, 0.2f)
        val elbow = Landmark(0.5f, 0.32f)
        val theta = Math.toRadians(elbowAngleDeg.toDouble())
        val shoulder = Landmark(
            (0.5 + 0.12 * sin(theta)).toFloat(),
            (0.32 - 0.12 * cos(theta)).toFloat(),
        )
        landmarks[BodyPose.RIGHT_WRIST] = wrist
        landmarks[BodyPose.RIGHT_ELBOW] = elbow
        landmarks[BodyPose.RIGHT_SHOULDER] = shoulder
        landmarks[BodyPose.NOSE] = if (chinOverBar) Landmark(0.55f, 0.15f) else Landmark(0.5f, 0.5f)
        return BodyPose(landmarks, nextTimestamp())
    }

    @Test
    fun `pull-up with chin over the bar counts one rep`() {
        val analyzer = analyzer()
        var reps = 0
        listOf(
            hangPose(175f),
            hangPose(100f),
            hangPose(50f, chinOverBar = true),
            hangPose(100f),
            hangPose(175f),
        ).forEach { if (analyzer.analyze(it).repCompleted) reps++ }
        assertEquals(1, reps)
    }

    @Test
    fun `full arm cycle without clearing the bar counts zero reps and calls it out`() {
        val analyzer = analyzer(ExerciseType.CHIN_UP)
        var reps = 0
        var noRepCalled = false
        listOf(175f, 100f, 50f, 100f, 175f).forEach { angle ->
            val result = analyzer.analyze(hangPose(angle, chinOverBar = false))
            if (result.repCompleted) reps++
            if (result.feedback.any { it.message.contains("No rep") }) noRepCalled = true
        }
        assertEquals(0, reps)
        assertTrue(noRepCalled)
    }

    @Test
    fun `prompts for the chin while stuck at the bottom of the pull`() {
        val analyzer = analyzer()
        analyzer.analyze(hangPose(175f))
        val result = analyzer.analyze(hangPose(50f, chinOverBar = false))
        assertTrue(result.feedback.any { it.message.contains("chin over the bar", ignoreCase = true) })
    }

    @Test
    fun `rejects exercise types it does not handle`() {
        assertFailsWith<IllegalArgumentException> {
            PullUpAnalyzer(exerciseType = ExerciseType.DEADLIFT)
        }
    }
}
