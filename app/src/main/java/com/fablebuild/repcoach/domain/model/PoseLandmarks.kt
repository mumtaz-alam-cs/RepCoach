package com.fablebuild.repcoach.domain.model

/**
 * A single pose landmark in normalized image coordinates.
 *
 * The domain layer deliberately has no MediaPipe types: the camera layer maps
 * MediaPipe's `NormalizedLandmark` into this class, so every analyzer is a pure
 * Kotlin unit-testable component.
 *
 * @param x normalized [0, 1], left → right in the *image* (already mirrored for
 *          the front camera by the mapping layer before analyzers see it)
 * @param y normalized [0, 1], top → bottom of the image
 * @param z depth relative to the hips (negative = closer to camera)
 * @param visibility likelihood [0, 1] that the landmark is visible in frame
 */
data class Landmark(
    val x: Float,
    val y: Float,
    val z: Float = 0f,
    val visibility: Float = 1f,
)

/**
 * One detected body pose: MediaPipe's 33-point topology plus the frame timestamp.
 */
data class BodyPose(
    val landmarks: List<Landmark>,
    val timestampMs: Long,
) {
    operator fun get(index: Int): Landmark = landmarks[index]

    fun visibilityOf(vararg indices: Int): Float =
        indices.map { landmarks[it].visibility }.average().toFloat()

    /** Index constants matching MediaPipe Pose Landmarker's 33-landmark model. */
    companion object {
        const val LANDMARK_COUNT = 33

        const val NOSE = 0
        const val LEFT_EYE_INNER = 1
        const val LEFT_EYE = 2
        const val LEFT_EYE_OUTER = 3
        const val RIGHT_EYE_INNER = 4
        const val RIGHT_EYE = 5
        const val RIGHT_EYE_OUTER = 6
        const val LEFT_EAR = 7
        const val RIGHT_EAR = 8
        const val MOUTH_LEFT = 9
        const val MOUTH_RIGHT = 10
        const val LEFT_SHOULDER = 11
        const val RIGHT_SHOULDER = 12
        const val LEFT_ELBOW = 13
        const val RIGHT_ELBOW = 14
        const val LEFT_WRIST = 15
        const val RIGHT_WRIST = 16
        const val LEFT_PINKY = 17
        const val RIGHT_PINKY = 18
        const val LEFT_INDEX = 19
        const val RIGHT_INDEX = 20
        const val LEFT_THUMB = 21
        const val RIGHT_THUMB = 22
        const val LEFT_HIP = 23
        const val RIGHT_HIP = 24
        const val LEFT_KNEE = 25
        const val RIGHT_KNEE = 26
        const val LEFT_ANKLE = 27
        const val RIGHT_ANKLE = 28
        const val LEFT_HEEL = 29
        const val RIGHT_HEEL = 30
        const val LEFT_FOOT_INDEX = 31
        const val RIGHT_FOOT_INDEX = 32
    }
}
