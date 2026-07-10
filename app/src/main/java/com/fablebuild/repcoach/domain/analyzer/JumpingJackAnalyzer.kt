package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Jumping jacks (facing the camera): tracks the average shoulder abduction of
 * both visible arms — arms at the sides (~20°) to overhead (~150°+) and back.
 * The signal is inverted (180° − abduction) for the counter's HIGH-start
 * convention. Cardio pace, so the min-rep floor is short.
 */
class JumpingJackAnalyzer(
    /** Abduction above which the arms count as overhead. */
    private val overheadThresholdDeg: Float = 140f,
    /** Abduction below which the arms are back at the sides. */
    private val loweredThresholdDeg: Float = 30f,
    smoothingAlpha: Float = 0.5f,
    private val minVisibility: Float = 0.5f,
) : ExerciseAnalyzer {

    val exerciseType: ExerciseType = ExerciseType.JUMPING_JACK
    override val displayName: String = exerciseType.displayName

    private val counter = HysteresisRepCounter(
        highThresholdDeg = 180f - loweredThresholdDeg,
        lowThresholdDeg = 180f - overheadThresholdDeg,
        partialAttemptBelowDeg = 100f,
        minRepDurationMs = 250L,
    )
    private val smoother = EmaSmoother(smoothingAlpha)

    override fun analyze(pose: BodyPose): AnalysisResult {
        // Average whichever arms are confidently visible; jacks are symmetric.
        val abductions = BodySide.entries.mapNotNull { side ->
            val visibility = pose.visibilityOf(side.hip, side.shoulder, side.elbow)
            if (visibility < minVisibility) return@mapNotNull null
            AngleMath.jointAngle(pose[side.hip], pose[side.shoulder], pose[side.elbow])
        }
        if (abductions.isEmpty()) {
            return AnalysisResult(
                repCompleted = false,
                phase = RepPhase.IDLE,
                feedback = listOf(
                    FormFeedback(
                        message = "Step back so your whole body faces the camera",
                        severity = FormFeedback.Severity.INFO,
                    ),
                ),
            )
        }

        val abductionDeg = smoother.smooth(abductions.average().toFloat())
        val update = counter.update(180f - abductionDeg, pose.timestampMs)

        val feedback = mutableListOf<FormFeedback>()
        if (update.partialAttempt) {
            feedback += FormFeedback(
                message = "Swing your arms all the way overhead",
                severity = FormFeedback.Severity.WARNING,
            )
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
    }
}
