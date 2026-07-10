package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase

/**
 * Output of analyzing one frame's pose.
 *
 * @param repCompleted true on exactly the frame that closes a full rep cycle;
 *        the ViewModel increments its rep counter when it sees this
 * @param primaryAngleDeg the exercise's main tracked angle (elbow for curls),
 *        after smoothing — for HUD display and debugging
 */
data class AnalysisResult(
    val repCompleted: Boolean,
    val phase: RepPhase,
    val feedback: List<FormFeedback> = emptyList(),
    val primaryAngleDeg: Float? = null,
)

/**
 * One implementation per movement — built-in exercises and user-recorded custom
 * exercises alike. Analyzers own the rep state machine for a single set: they
 * are stateful across frames but have no side effects, so they run safely on a
 * background dispatcher and are unit-testable with synthetic poses.
 *
 * Contract:
 *  - [analyze] is called once per detected frame, in timestamp order, from a single thread.
 *  - Feedback lists describe *this frame*; de-duplication/throttling of repeated
 *    messages is the ViewModel's job.
 *  - [reset] returns the state machine to its start position (new set or exercise switch).
 */
interface ExerciseAnalyzer {
    val displayName: String

    fun analyze(pose: BodyPose): AnalysisResult

    fun reset()
}
