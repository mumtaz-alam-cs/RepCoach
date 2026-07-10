package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Sit-ups (side view, lying down): primary angle is the hip — shoulder–hip–knee.
 * Lying back is an open hip (> [lyingThresholdDeg]); sitting up closes it
 * (< [upThresholdDeg]). Rep = lying → up → lying.
 */
class SitUpAnalyzer(
    private val lyingThresholdDeg: Float = 120f,
    private val upThresholdDeg: Float = 70f,
    smoothingAlpha: Float = 0.3f,
    private val minVisibility: Float = 0.5f,
) : ExerciseAnalyzer {

    val exerciseType: ExerciseType = ExerciseType.SIT_UP
    override val displayName: String = exerciseType.displayName

    private val counter = HysteresisRepCounter(
        highThresholdDeg = lyingThresholdDeg,
        lowThresholdDeg = upThresholdDeg,
        partialAttemptBelowDeg = 95f,
        minRepDurationMs = 500L,
    )
    private val smoother = EmaSmoother(smoothingAlpha)
    private var trackedSide: BodySide? = null

    override fun analyze(pose: BodyPose): AnalysisResult {
        val side = BodySide.pick(
            pose = pose,
            current = trackedSide,
            sticky = counter.phase != HysteresisRepCounter.Phase.HIGH,
            minVisibility = minVisibility,
            landmarks = { intArrayOf(it.shoulder, it.hip, it.knee) },
        )
        if (side == null || counter.phase == HysteresisRepCounter.Phase.HIGH) {
            trackedSide = side
        }
        side ?: return AnalysisResult(
            repCompleted = false,
            phase = RepPhase.IDLE,
            feedback = listOf(
                FormFeedback(
                    message = "Lie side-on so your torso and knees are in frame",
                    severity = FormFeedback.Severity.INFO,
                ),
            ),
        )

        val hipAngle = smoother.smooth(
            AngleMath.jointAngle(pose[side.shoulder], pose[side.hip], pose[side.knee]),
        )
        val update = counter.update(hipAngle, pose.timestampMs)

        val feedback = mutableListOf<FormFeedback>()
        if (update.tooFast) {
            feedback += FormFeedback(
                message = "Too fast — control the movement",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.partialAttempt) {
            feedback += FormFeedback(
                message = "Partial rep — come all the way up",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.incompleteReturn) {
            feedback += FormFeedback(
                message = "Lower fully back down between reps",
                severity = FormFeedback.Severity.WARNING,
            )
        }

        return AnalysisResult(
            repCompleted = update.repCompleted,
            phase = when (update.phase) {
                HysteresisRepCounter.Phase.HIGH -> RepPhase.IDLE
                // Hip angle shrinks while sitting up: descending = concentric.
                HysteresisRepCounter.Phase.DESCENDING -> RepPhase.CONCENTRIC
                HysteresisRepCounter.Phase.LOW,
                HysteresisRepCounter.Phase.ASCENDING,
                -> RepPhase.ECCENTRIC
            },
            feedback = feedback,
            primaryAngleDeg = hipAngle,
        )
    }

    override fun reset() {
        counter.reset()
        smoother.reset()
        trackedSide = null
    }
}
