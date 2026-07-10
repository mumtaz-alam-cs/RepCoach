package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Push-ups (best tracked from a side view): rep = elbows locked
 * (> [lockedThresholdDeg]) → bent (< [bentThresholdDeg]) → locked again.
 *
 * Posture check: the shoulder–hip–knee angle must stay near 180°. Sagging hips
 * *or* a piked butt both shrink that angle, and both get the same cue.
 */
class PushUpAnalyzer(
    private val lockedThresholdDeg: Float = 150f,
    private val bentThresholdDeg: Float = 90f,
    smoothingAlpha: Float = 0.3f,
    private val minVisibility: Float = 0.5f,
    private val hipLineThresholdDeg: Float = 150f,
) : ExerciseAnalyzer {

    val exerciseType: ExerciseType = ExerciseType.PUSH_UP
    override val displayName: String = exerciseType.displayName

    private val counter = HysteresisRepCounter(
        highThresholdDeg = lockedThresholdDeg,
        lowThresholdDeg = bentThresholdDeg,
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
            landmarks = { intArrayOf(it.shoulder, it.elbow, it.wrist, it.hip, it.knee) },
        )
        if (side == null || counter.phase == HysteresisRepCounter.Phase.HIGH) {
            trackedSide = side
        }
        side ?: return AnalysisResult(
            repCompleted = false,
            phase = RepPhase.IDLE,
            feedback = listOf(
                FormFeedback(
                    message = "Move into frame — a side view works best for push-ups",
                    severity = FormFeedback.Severity.INFO,
                ),
            ),
        )

        val elbowAngle = smoother.smooth(
            AngleMath.jointAngle(pose[side.shoulder], pose[side.elbow], pose[side.wrist]),
        )
        val update = counter.update(elbowAngle, pose.timestampMs)

        val feedback = mutableListOf<FormFeedback>()
        if (update.tooFast) {
            feedback += FormFeedback(
                message = "Too fast — control the movement",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.partialAttempt) {
            feedback += FormFeedback(
                message = "Partial rep — lower your chest further",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.incompleteReturn) {
            feedback += FormFeedback(
                message = "Lock your elbows at the top",
                severity = FormFeedback.Severity.WARNING,
            )
        }

        // Body-line check runs in every phase: a sagging plank is bad even between reps.
        val hipAngle = AngleMath.jointAngle(pose[side.shoulder], pose[side.hip], pose[side.knee])
        if (hipAngle < hipLineThresholdDeg) {
            feedback += FormFeedback(
                message = "Straighten your back — keep your hips in line",
                severity = FormFeedback.Severity.CRITICAL,
            )
        }

        return AnalysisResult(
            repCompleted = update.repCompleted,
            phase = when (update.phase) {
                HysteresisRepCounter.Phase.HIGH -> RepPhase.IDLE
                // Elbow angle shrinks while lowering the body: descending = eccentric.
                HysteresisRepCounter.Phase.DESCENDING -> RepPhase.ECCENTRIC
                HysteresisRepCounter.Phase.LOW,
                HysteresisRepCounter.Phase.ASCENDING,
                -> RepPhase.CONCENTRIC
            },
            feedback = feedback,
            primaryAngleDeg = elbowAngle,
        )
    }

    override fun reset() {
        counter.reset()
        smoother.reset()
        trackedSide = null
    }
}
