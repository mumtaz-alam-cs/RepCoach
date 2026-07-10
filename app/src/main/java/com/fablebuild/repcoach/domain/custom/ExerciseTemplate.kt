package com.fablebuild.repcoach.domain.custom

import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.Landmark

/** One joint angle definition: the interior angle at [vertex]. */
data class JointAngleSpec(
    val first: Int,
    val vertex: Int,
    val last: Int,
    val label: String,
) {
    fun isVisible(pose: BodyPose, minVisibility: Float): Boolean =
        pose.visibilityOf(first, vertex, last) >= minVisibility

    fun landmarksOf(pose: BodyPose): Triple<Landmark, Landmark, Landmark> =
        Triple(pose[first], pose[vertex], pose[last])
}

/**
 * The eight joints sampled when learning a custom exercise — enough to cover
 * any gross upper/lower-body movement.
 */
object StandardJoints {
    val ALL: List<JointAngleSpec> = listOf(
        JointAngleSpec(BodyPose.LEFT_SHOULDER, BodyPose.LEFT_ELBOW, BodyPose.LEFT_WRIST, "left elbow"),
        JointAngleSpec(BodyPose.RIGHT_SHOULDER, BodyPose.RIGHT_ELBOW, BodyPose.RIGHT_WRIST, "right elbow"),
        JointAngleSpec(BodyPose.LEFT_HIP, BodyPose.LEFT_SHOULDER, BodyPose.LEFT_ELBOW, "left shoulder"),
        JointAngleSpec(BodyPose.RIGHT_HIP, BodyPose.RIGHT_SHOULDER, BodyPose.RIGHT_ELBOW, "right shoulder"),
        JointAngleSpec(BodyPose.LEFT_SHOULDER, BodyPose.LEFT_HIP, BodyPose.LEFT_KNEE, "left hip"),
        JointAngleSpec(BodyPose.RIGHT_SHOULDER, BodyPose.RIGHT_HIP, BodyPose.RIGHT_KNEE, "right hip"),
        JointAngleSpec(BodyPose.LEFT_HIP, BodyPose.LEFT_KNEE, BodyPose.LEFT_ANKLE, "left knee"),
        JointAngleSpec(BodyPose.RIGHT_HIP, BodyPose.RIGHT_KNEE, BodyPose.RIGHT_ANKLE, "right knee"),
    )
}

/**
 * Expected position of a secondary joint at the bottom of the movement, learned
 * from the user's reference recording. Deviating beyond [toleranceDeg] during a
 * workout produces a form cue.
 */
data class EnvelopeCheck(
    val jointIndex: Int,
    val meanAtBottomDeg: Float,
    val toleranceDeg: Float,
)

/**
 * Everything needed to count reps and check form for a user-recorded exercise.
 * Serialized (Gson) into the custom_exercises table.
 *
 * @param inverted true when the recorded primary angle starts small and grows
 *        (e.g. a raise); the analyzer then feeds 180° − angle to the counter
 * @param primaryJointIndex index into [StandardJoints.ALL]
 */
data class ExerciseTemplate(
    val name: String,
    val primaryJointIndex: Int,
    val inverted: Boolean,
    /** Thresholds in *counter signal* space (already inverted when [inverted]). */
    val highThresholdDeg: Float,
    val lowThresholdDeg: Float,
    val partialBelowDeg: Float,
    val envelope: List<EnvelopeCheck>,
) {
    val primaryJoint: JointAngleSpec get() = StandardJoints.ALL[primaryJointIndex]
}
