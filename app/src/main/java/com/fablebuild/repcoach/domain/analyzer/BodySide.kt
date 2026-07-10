package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.BodyPose

/**
 * Left/right landmark index bundles so analyzers can track whichever side of
 * the body the camera sees best (e.g. side-view push-ups show one arm only).
 */
internal enum class BodySide(
    val shoulder: Int,
    val elbow: Int,
    val wrist: Int,
    val hip: Int,
    val knee: Int,
    val ankle: Int,
) {
    LEFT(
        shoulder = BodyPose.LEFT_SHOULDER,
        elbow = BodyPose.LEFT_ELBOW,
        wrist = BodyPose.LEFT_WRIST,
        hip = BodyPose.LEFT_HIP,
        knee = BodyPose.LEFT_KNEE,
        ankle = BodyPose.LEFT_ANKLE,
    ),
    RIGHT(
        shoulder = BodyPose.RIGHT_SHOULDER,
        elbow = BodyPose.RIGHT_ELBOW,
        wrist = BodyPose.RIGHT_WRIST,
        hip = BodyPose.RIGHT_HIP,
        knee = BodyPose.RIGHT_KNEE,
        ankle = BodyPose.RIGHT_ANKLE,
    );

    companion object {
        /**
         * Chooses the side whose [landmarks] are most visible. Pass [sticky] with
         * the [current] side while a rep is in progress so a brief visibility
         * flicker on the other side can't swap mid-rep. Returns null when neither
         * side clears [minVisibility].
         */
        fun pick(
            pose: BodyPose,
            current: BodySide?,
            sticky: Boolean,
            minVisibility: Float,
            landmarks: (BodySide) -> IntArray,
        ): BodySide? {
            fun visibility(side: BodySide) = pose.visibilityOf(*landmarks(side))

            if (sticky && current != null) {
                return if (visibility(current) >= minVisibility) current else null
            }
            val best = entries.maxBy(::visibility)
            return if (visibility(best) >= minVisibility) best else null
        }
    }
}
