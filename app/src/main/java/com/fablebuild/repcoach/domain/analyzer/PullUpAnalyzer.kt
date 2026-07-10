package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.ExerciseType
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Pull-ups and chin-ups share identical tracking (grip differs, geometry doesn't):
 * rep = dead hang (elbow > [hangThresholdDeg]) → pulled (elbow < [pulledThresholdDeg])
 * → back to a dead hang.
 *
 * The bar itself isn't a landmark, so the wrists stand in for bar height:
 * a rep only counts if the nose rose above the tracked wrist ("chin over the
 * bar") at some point during the pull.
 */
class PullUpAnalyzer(
    val exerciseType: ExerciseType,
    private val hangThresholdDeg: Float = 160f,
    private val pulledThresholdDeg: Float = 70f,
    smoothingAlpha: Float = 0.3f,
    private val minVisibility: Float = 0.5f,
) : ExerciseAnalyzer {

    init {
        require(exerciseType == ExerciseType.PULL_UP || exerciseType == ExerciseType.CHIN_UP) {
            "PullUpAnalyzer handles PULL_UP and CHIN_UP only, got $exerciseType"
        }
    }

    override val displayName: String = exerciseType.displayName

    private val counter = HysteresisRepCounter(
        highThresholdDeg = hangThresholdDeg,
        lowThresholdDeg = pulledThresholdDeg,
        partialAttemptBelowDeg = 110f,
        minRepDurationMs = 500L,
    )
    private val smoother = EmaSmoother(smoothingAlpha)
    private var trackedSide: BodySide? = null

    /** Set when the nose passes above the wrist during the current rep attempt. */
    private var chinClearedBar = false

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
                    message = "Move into frame so your arms and head are visible",
                    severity = FormFeedback.Severity.INFO,
                ),
            ),
        )

        val elbowAngle = smoother.smooth(
            AngleMath.jointAngle(pose[side.shoulder], pose[side.elbow], pose[side.wrist]),
        )
        val update = counter.update(elbowAngle, pose.timestampMs)

        // y grows downward: nose above wrist means nose.y < wrist.y.
        if (update.phase != HysteresisRepCounter.Phase.HIGH &&
            pose[BodyPose.NOSE].y < pose[side.wrist].y
        ) {
            chinClearedBar = true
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
                message = "Partial rep — pull higher",
                severity = FormFeedback.Severity.WARNING,
            )
            chinClearedBar = false
        }
        if (update.incompleteReturn) {
            feedback += FormFeedback(
                message = "Extend to a dead hang between reps",
                severity = FormFeedback.Severity.WARNING,
            )
        }
        if (update.phase == HysteresisRepCounter.Phase.LOW && !chinClearedBar) {
            feedback += FormFeedback(
                message = "Get your chin over the bar!",
                severity = FormFeedback.Severity.INFO,
            )
        }

        var repCompleted = update.repCompleted
        if (update.repCompleted) {
            if (!chinClearedBar) {
                repCompleted = false
                feedback += FormFeedback(
                    message = "No rep — chin didn't clear the bar",
                    severity = FormFeedback.Severity.WARNING,
                )
            }
            chinClearedBar = false
        }

        return AnalysisResult(
            repCompleted = repCompleted,
            phase = when (update.phase) {
                HysteresisRepCounter.Phase.HIGH -> RepPhase.IDLE
                // Elbow angle shrinks while pulling up: descending = concentric.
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
        chinClearedBar = false
    }
}
