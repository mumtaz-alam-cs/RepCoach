package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Deadlifts (side view): the primary angle is the hip hinge — shoulder–hip–knee.
 * Rep = standing tall (> [standingThresholdDeg]) → hinged to the bar
 * (< [bottomThresholdDeg]) → locked out again.
 *
 * "Rounding back" heuristic: true spinal curvature isn't measurable from 33
 * landmarks, but the classic fault it accompanies is: torso folded toward
 * horizontal (> [horizontalTorsoDeg] from vertical) while the knees are still
 * straight (> [straightKneeThresholdDeg]) — all hinge, no leg drive, back
 * taking the load. That combination triggers the critical warning.
 */
class DeadliftAnalyzer(
    private val standingThresholdDeg: Float = 160f,
    private val bottomThresholdDeg: Float = 100f,
    smoothingAlpha: Float = 0.3f,
    private val minVisibility: Float = 0.5f,
    private val straightKneeThresholdDeg: Float = 165f,
    private val horizontalTorsoDeg: Float = 60f,
) : ExerciseAnalyzer {

    val exerciseType: ExerciseType = ExerciseType.DEADLIFT
    override val displayName: String = exerciseType.displayName

    private val counter = HysteresisRepCounter(
        highThresholdDeg = standingThresholdDeg,
        lowThresholdDeg = bottomThresholdDeg,
        partialAttemptBelowDeg = 130f,
        minRepDurationMs = 600L,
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
                    message = "Stand side-on so your whole body is in frame",
                    severity = FormFeedback.Severity.INFO,
                ),
            ),
        )

        val shoulder = pose[side.shoulder]
        val hip = pose[side.hip]
        val knee = pose[side.knee]
        val ankle = pose[side.ankle]

        val hipAngle = smoother.smooth(AngleMath.jointAngle(shoulder, hip, knee))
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
                message = "Partial rep — hinge through the full range",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.incompleteReturn) {
            feedback += FormFeedback(
                message = "Stand all the way up — lock out your hips",
                severity = FormFeedback.Severity.WARNING,
            )
        }

        if (update.phase != HysteresisRepCounter.Phase.HIGH) {
            val kneeAngle = AngleMath.jointAngle(hip, knee, ankle)
            val torsoLean = AngleMath.verticalDeviation(top = shoulder, bottom = hip)
            if (kneeAngle > straightKneeThresholdDeg && torsoLean > horizontalTorsoDeg) {
                feedback += FormFeedback(
                    message = "Rounding back! Bend your knees and lift your chest",
                    severity = FormFeedback.Severity.CRITICAL,
                )
            }
        }

        return AnalysisResult(
            repCompleted = update.repCompleted,
            phase = when (update.phase) {
                HysteresisRepCounter.Phase.HIGH -> RepPhase.IDLE
                // Hip angle shrinks while lowering the bar: descending = eccentric.
                HysteresisRepCounter.Phase.DESCENDING -> RepPhase.ECCENTRIC
                HysteresisRepCounter.Phase.LOW,
                HysteresisRepCounter.Phase.ASCENDING,
                -> RepPhase.CONCENTRIC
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
