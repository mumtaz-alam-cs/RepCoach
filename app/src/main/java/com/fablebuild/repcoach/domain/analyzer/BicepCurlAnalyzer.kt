package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Bicep curls: tracks the shoulder–elbow–wrist angle of the most visible arm.
 * One rep = extended (> [extendedThresholdDeg]) → fully flexed
 * (< [flexedThresholdDeg]) → back past extended. See [HysteresisRepCounter]
 * for the jitter-proof state machine.
 *
 * Form checks: partial reps (reversal without full flexion) and elbow drift
 * (upper arm swinging away from vertical — cheating the curl with the shoulder).
 */
class BicepCurlAnalyzer(
    private val extendedThresholdDeg: Float = 160f,
    private val flexedThresholdDeg: Float = 40f,
    /** EMA coefficient in (0, 1]; 1 disables smoothing (useful in unit tests). */
    smoothingAlpha: Float = 0.3f,
    private val minVisibility: Float = 0.5f,
    /** Max upper-arm lean from vertical before the "elbow drift" warning fires. */
    private val elbowDriftLimitDeg: Float = 25f,
) : ExerciseAnalyzer {

    val exerciseType: ExerciseType = ExerciseType.BICEP_CURL
    override val displayName: String = exerciseType.displayName

    private val counter = HysteresisRepCounter(
        highThresholdDeg = extendedThresholdDeg,
        lowThresholdDeg = flexedThresholdDeg,
        partialAttemptBelowDeg = 100f,
        minRepDurationMs = 400L,
    )
    private val smoother = EmaSmoother(smoothingAlpha)
    private var trackedSide: BodySide? = null

    override fun analyze(pose: BodyPose): AnalysisResult {
        val side = BodySide.pick(
            pose = pose,
            current = trackedSide,
            sticky = counter.phase != HysteresisRepCounter.Phase.HIGH,
            minVisibility = minVisibility,
            landmarks = { intArrayOf(it.shoulder, it.elbow, it.wrist) },
        )
        if (side == null || counter.phase == HysteresisRepCounter.Phase.HIGH) {
            trackedSide = side
        }
        side ?: return AnalysisResult(
            repCompleted = false,
            phase = RepPhase.IDLE,
            feedback = listOf(
                FormFeedback(
                    message = "Move into frame so your arm is fully visible",
                    severity = FormFeedback.Severity.INFO,
                ),
            ),
        )

        val shoulder = pose[side.shoulder]
        val elbow = pose[side.elbow]
        val wrist = pose[side.wrist]

        val angle = smoother.smooth(AngleMath.jointAngle(shoulder, elbow, wrist))
        val update = counter.update(angle, pose.timestampMs)

        val feedback = mutableListOf<FormFeedback>()
        if (update.tooFast) {
            feedback += FormFeedback(
                message = "Too fast — control the movement",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.partialAttempt) {
            feedback += FormFeedback(
                message = "Partial rep — curl all the way up",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.incompleteReturn) {
            feedback += FormFeedback(
                message = "Extend your arm fully between reps",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.phase != HysteresisRepCounter.Phase.HIGH) {
            val drift = AngleMath.verticalDeviation(top = shoulder, bottom = elbow)
            if (drift > elbowDriftLimitDeg) {
                feedback += FormFeedback(
                    message = "Keep your elbow pinned to your side",
                    severity = FormFeedback.Severity.CRITICAL,
                )
            }
        }

        return AnalysisResult(
            repCompleted = update.repCompleted,
            phase = when (update.phase) {
                HysteresisRepCounter.Phase.HIGH -> RepPhase.IDLE
                // Curling up shrinks the elbow angle: descending angle = concentric.
                HysteresisRepCounter.Phase.DESCENDING -> RepPhase.CONCENTRIC
                HysteresisRepCounter.Phase.LOW,
                HysteresisRepCounter.Phase.ASCENDING,
                -> RepPhase.ECCENTRIC
            },
            feedback = feedback,
            primaryAngleDeg = angle,
        )
    }

    override fun reset() {
        counter.reset()
        smoother.reset()
        trackedSide = null
    }
}
