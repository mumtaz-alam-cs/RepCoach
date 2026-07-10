package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Overhead (shoulder) press: rep = racked at the shoulders (elbow bent) →
 * pressed overhead (elbow locked) → back to the rack.
 *
 * The elbow angle cycle starts *small* and grows, the opposite of the counter's
 * HIGH-start convention — so the counter is fed the inverted signal
 * (180° − elbow angle). A rep only counts if the wrist actually rose above the
 * head at lockout ([wristAboveNose gate]) — half-presses in front of the face don't count.
 */
class OverheadPressAnalyzer(
    /** Elbow angle above which the arm counts as locked out overhead. */
    private val lockedOutThresholdDeg: Float = 150f,
    /** Elbow angle below which the bar is back at the rack position. */
    private val rackedThresholdDeg: Float = 90f,
    smoothingAlpha: Float = 0.3f,
    private val minVisibility: Float = 0.5f,
) : ExerciseAnalyzer {

    val exerciseType: ExerciseType = ExerciseType.OVERHEAD_PRESS
    override val displayName: String = exerciseType.displayName

    // Inverted signal: racked (elbow ~80°) → 100' HIGH; locked (elbow ~170°) → 10' LOW.
    private val counter = HysteresisRepCounter(
        highThresholdDeg = 180f - rackedThresholdDeg,
        lowThresholdDeg = 180f - lockedOutThresholdDeg,
        partialAttemptBelowDeg = 60f,
        minRepDurationMs = 400L,
    )
    private val smoother = EmaSmoother(smoothingAlpha)
    private var trackedSide: BodySide? = null

    /** Set when the wrist passes above the nose during the current rep. */
    private var reachedOverhead = false

    override fun analyze(pose: BodyPose): AnalysisResult {
        val side = BodySide.pick(
            pose = pose,
            current = trackedSide,
            sticky = counter.phase != HysteresisRepCounter.Phase.HIGH,
            minVisibility = minVisibility,
            landmarks = { intArrayOf(it.shoulder, it.elbow, it.wrist, BodyPose.NOSE) },
        )
        if (side == null || counter.phase == HysteresisRepCounter.Phase.HIGH) {
            trackedSide = side
        }
        side ?: return AnalysisResult(
            repCompleted = false,
            phase = RepPhase.IDLE,
            feedback = listOf(
                FormFeedback(
                    message = "Face the camera with your arms and head in frame",
                    severity = FormFeedback.Severity.INFO,
                ),
            ),
        )

        val elbowAngle = smoother.smooth(
            AngleMath.jointAngle(pose[side.shoulder], pose[side.elbow], pose[side.wrist]),
        )
        val update = counter.update(180f - elbowAngle, pose.timestampMs)

        if (update.phase != HysteresisRepCounter.Phase.HIGH &&
            pose[side.wrist].y < pose[BodyPose.NOSE].y
        ) {
            reachedOverhead = true
        }

        val feedback = mutableListOf<FormFeedback>()
        if (update.tooFast) {
            feedback += FormFeedback(
                message = "Too fast — control the movement",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.partialAttempt) {
            feedback += FormFeedback(
                message = "Partial rep — press all the way up",
                severity = FormFeedback.Severity.WARNING,
            )
            reachedOverhead = false
        }
        if (update.incompleteReturn) {
            feedback += FormFeedback(
                message = "Bring the weight back to your shoulders between reps",
                severity = FormFeedback.Severity.WARNING,
            )
        }

        var repCompleted = update.repCompleted
        if (update.repCompleted) {
            if (!reachedOverhead) {
                repCompleted = false
                feedback += FormFeedback(
                    message = "No rep — lock out above your head",
                    severity = FormFeedback.Severity.WARNING,
                )
            }
            reachedOverhead = false
        }

        return AnalysisResult(
            repCompleted = repCompleted,
            phase = when (update.phase) {
                HysteresisRepCounter.Phase.HIGH -> RepPhase.IDLE
                // Inverted signal falling = pressing up = concentric.
                HysteresisRepCounter.Phase.DESCENDING -> RepPhase.CONCENTRIC
                HysteresisRepCounter.Phase.LOW,
                HysteresisRepCounter.Phase.ASCENDING,
                -> RepPhase.ECCENTRIC
            },
            feedback = feedback,
            primaryAngleDeg = elbowAngle,
        )
    }

    override fun reset() {
        counter.reset()
        smoother.reset()
        trackedSide = null
        reachedOverhead = false
    }
}
