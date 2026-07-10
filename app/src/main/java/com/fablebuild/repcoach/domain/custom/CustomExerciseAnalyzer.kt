package com.fablebuild.repcoach.domain.custom

import com.fablebuild.repcoach.domain.analyzer.AnalysisResult
import com.fablebuild.repcoach.domain.analyzer.AngleMath
import com.fablebuild.repcoach.domain.analyzer.EmaSmoother
import com.fablebuild.repcoach.domain.analyzer.ExerciseAnalyzer
import com.fablebuild.repcoach.domain.analyzer.HysteresisRepCounter
import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase
import kotlin.math.abs

/**
 * Runs a user-recorded [ExerciseTemplate]: counts reps on the learned primary
 * joint and compares the other joints against the recorded form envelope at
 * the bottom of each rep.
 */
class CustomExerciseAnalyzer(
    private val template: ExerciseTemplate,
    smoothingAlpha: Float = 0.3f,
    private val minVisibility: Float = 0.5f,
) : ExerciseAnalyzer {

    override val displayName: String = template.name

    private val counter = HysteresisRepCounter(
        highThresholdDeg = template.highThresholdDeg,
        lowThresholdDeg = template.lowThresholdDeg,
        partialAttemptBelowDeg = template.partialBelowDeg,
        minRepDurationMs = 400L,
    )
    private val smoother = EmaSmoother(smoothingAlpha)

    override fun analyze(pose: BodyPose): AnalysisResult {
        val joint = template.primaryJoint
        if (!joint.isVisible(pose, minVisibility)) {
            return AnalysisResult(
                repCompleted = false,
                phase = RepPhase.IDLE,
                feedback = listOf(
                    FormFeedback(
                        message = "Match your recording position — your ${joint.label} isn't visible",
                        severity = FormFeedback.Severity.INFO,
                    ),
                ),
            )
        }

        val (first, vertex, last) = joint.landmarksOf(pose)
        val rawAngle = smoother.smooth(AngleMath.jointAngle(first, vertex, last))
        val signal = if (template.inverted) 180f - rawAngle else rawAngle
        val update = counter.update(signal, pose.timestampMs)

        val feedback = mutableListOf<FormFeedback>()
        if (update.tooFast) {
            feedback += FormFeedback(
                message = "Too fast — control the movement",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.partialAttempt) {
            feedback += FormFeedback(
                message = "Partial rep — match your recording's full range",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.incompleteReturn) {
            feedback += FormFeedback(
                message = "Return fully to the start position between reps",
                severity = FormFeedback.Severity.WARNING,
            )
        }

        // At the bottom of the movement, compare secondary joints to the recording.
        if (update.phase == HysteresisRepCounter.Phase.LOW) {
            template.envelope.forEach { check ->
                val checkJoint = StandardJoints.ALL[check.jointIndex]
                if (!checkJoint.isVisible(pose, minVisibility)) return@forEach
                val (f, v, l) = checkJoint.landmarksOf(pose)
                val angle = AngleMath.jointAngle(f, v, l)
                if (abs(angle - check.meanAtBottomDeg) > check.toleranceDeg) {
                    feedback += FormFeedback(
                        message = "Check your ${checkJoint.label} — it differs from your recording",
                        severity = FormFeedback.Severity.WARNING,
                    )
                }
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
            primaryAngleDeg = rawAngle,
        )
    }

    override fun reset() {
        counter.reset()
        smoother.reset()
    }
}
