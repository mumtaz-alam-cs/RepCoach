package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Lunges (side view): tracks the knee angle of the most visible (front) leg.
 * Rep = standing (> [standingThresholdDeg]) → lowered (< [bottomThresholdDeg]) → standing.
 *
 * Form check: the torso should stay upright — leaning past [torsoLeanLimitDeg]
 * from vertical mid-rep shifts the load forward.
 */
class LungeAnalyzer(
    private val standingThresholdDeg: Float = 165f,
    private val bottomThresholdDeg: Float = 100f,
    smoothingAlpha: Float = 0.3f,
    private val minVisibility: Float = 0.5f,
    private val torsoLeanLimitDeg: Float = 25f,
) : ExerciseAnalyzer {

    val exerciseType: ExerciseType = ExerciseType.LUNGE
    override val displayName: String = exerciseType.displayName

    private val counter = HysteresisRepCounter(
        highThresholdDeg = standingThresholdDeg,
        lowThresholdDeg = bottomThresholdDeg,
        partialAttemptBelowDeg = 130f,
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
            landmarks = { intArrayOf(it.shoulder, it.hip, it.knee, it.ankle) },
        )
        if (side == null || counter.phase == HysteresisRepCounter.Phase.HIGH) {
            trackedSide = side
        }
        side ?: return AnalysisResult(
            repCompleted = false,
            phase = RepPhase.IDLE,
            feedback = listOf(
                FormFeedback(
                    message = "Stand side-on so your front leg is in frame",
                    severity = FormFeedback.Severity.INFO,
                ),
            ),
        )

        val kneeAngle = smoother.smooth(
            AngleMath.jointAngle(pose[side.hip], pose[side.knee], pose[side.ankle]),
        )
        val update = counter.update(kneeAngle, pose.timestampMs)

        val feedback = mutableListOf<FormFeedback>()
        if (update.tooFast) {
            feedback += FormFeedback(
                message = "Too fast — control the movement",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.partialAttempt) {
            feedback += FormFeedback(
                message = "Partial rep — drop the back knee lower",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.incompleteReturn) {
            feedback += FormFeedback(
                message = "Drive all the way back up",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.phase != HysteresisRepCounter.Phase.HIGH) {
            val torsoLean = AngleMath.verticalDeviation(
                top = pose[side.shoulder],
                bottom = pose[side.hip],
            )
            if (torsoLean > torsoLeanLimitDeg) {
                feedback += FormFeedback(
                    message = "Keep your torso upright",
                    severity = FormFeedback.Severity.CRITICAL,
                )
            }
        }

        return AnalysisResult(
            repCompleted = update.repCompleted,
            phase = when (update.phase) {
                HysteresisRepCounter.Phase.HIGH -> RepPhase.IDLE
                HysteresisRepCounter.Phase.DESCENDING -> RepPhase.ECCENTRIC
                HysteresisRepCounter.Phase.LOW,
                HysteresisRepCounter.Phase.ASCENDING,
                -> RepPhase.CONCENTRIC
            },
            feedback = feedback,
            primaryAngleDeg = kneeAngle,
        )
    }

    override fun reset() {
        counter.reset()
        smoother.reset()
        trackedSide = null
    }
}
