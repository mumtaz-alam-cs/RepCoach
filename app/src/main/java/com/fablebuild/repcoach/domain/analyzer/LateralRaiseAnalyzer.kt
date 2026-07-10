package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Lateral raises (facing the camera): primary angle is shoulder abduction —
 * hip–shoulder–elbow. Arms hang (~15–25°), raise to roughly shoulder height
 * (~85–95°), and lower. The abduction cycle starts small and grows, so the
 * counter is fed the inverted signal (180° − abduction).
 *
 * Form check: a heavily bent elbow turns the raise into a cheat — warn when the
 * elbow angle drops below [straightArmThresholdDeg] mid-rep.
 */
class LateralRaiseAnalyzer(
    /** Abduction above which the arm counts as raised. */
    private val raisedThresholdDeg: Float = 85f,
    /** Abduction below which the arm is back at the side. */
    private val loweredThresholdDeg: Float = 30f,
    smoothingAlpha: Float = 0.3f,
    private val minVisibility: Float = 0.5f,
    private val straightArmThresholdDeg: Float = 140f,
) : ExerciseAnalyzer {

    val exerciseType: ExerciseType = ExerciseType.LATERAL_RAISE
    override val displayName: String = exerciseType.displayName

    // Inverted: hanging (~20°) → 160' HIGH; raised (~90°) → 90' LOW.
    private val counter = HysteresisRepCounter(
        highThresholdDeg = 180f - loweredThresholdDeg,
        lowThresholdDeg = 180f - raisedThresholdDeg,
        partialAttemptBelowDeg = 120f,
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
            landmarks = { intArrayOf(it.hip, it.shoulder, it.elbow, it.wrist) },
        )
        if (side == null || counter.phase == HysteresisRepCounter.Phase.HIGH) {
            trackedSide = side
        }
        side ?: return AnalysisResult(
            repCompleted = false,
            phase = RepPhase.IDLE,
            feedback = listOf(
                FormFeedback(
                    message = "Face the camera with your arms and hips in frame",
                    severity = FormFeedback.Severity.INFO,
                ),
            ),
        )

        val abductionDeg = smoother.smooth(
            AngleMath.jointAngle(pose[side.hip], pose[side.shoulder], pose[side.elbow]),
        )
        val update = counter.update(180f - abductionDeg, pose.timestampMs)

        val feedback = mutableListOf<FormFeedback>()
        if (update.tooFast) {
            feedback += FormFeedback(
                message = "Too fast — raise and lower with control",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.partialAttempt) {
            feedback += FormFeedback(
                message = "Partial rep — raise to shoulder height",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.incompleteReturn) {
            feedback += FormFeedback(
                message = "Lower your arms fully between reps",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.phase != HysteresisRepCounter.Phase.HIGH) {
            val elbowAngle = AngleMath.jointAngle(
                pose[side.shoulder],
                pose[side.elbow],
                pose[side.wrist],
            )
            if (elbowAngle < straightArmThresholdDeg) {
                feedback += FormFeedback(
                    message = "Keep your arms straighter",
                    severity = FormFeedback.Severity.CRITICAL,
                )
            }
        }

        return AnalysisResult(
            repCompleted = update.repCompleted,
            phase = when (update.phase) {
                HysteresisRepCounter.Phase.HIGH -> RepPhase.IDLE
                HysteresisRepCounter.Phase.DESCENDING -> RepPhase.CONCENTRIC
                HysteresisRepCounter.Phase.LOW,
                HysteresisRepCounter.Phase.ASCENDING,
                -> RepPhase.ECCENTRIC
            },
            feedback = feedback,
            primaryAngleDeg = abductionDeg,
        )
    }

    override fun reset() {
        counter.reset()
        smoother.reset()
        trackedSide = null
    }
}
