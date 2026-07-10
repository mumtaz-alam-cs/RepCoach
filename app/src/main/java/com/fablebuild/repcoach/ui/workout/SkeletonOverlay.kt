package com.fablebuild.repcoach.ui.workout

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.pose.PoseDetectionResult
import kotlin.math.max

private val SKELETON_GREEN = Color(0xFF7EE787)
private val SKELETON_RED = Color(0xFFFF5252)

/**
 * Torso + limbs of MediaPipe's 33-point topology (face mesh points omitted —
 * only the nose matters for pull-ups and it's drawn as a point).
 */
private val CONNECTIONS = listOf(
    // Torso
    BodyPose.LEFT_SHOULDER to BodyPose.RIGHT_SHOULDER,
    BodyPose.LEFT_HIP to BodyPose.RIGHT_HIP,
    BodyPose.LEFT_SHOULDER to BodyPose.LEFT_HIP,
    BodyPose.RIGHT_SHOULDER to BodyPose.RIGHT_HIP,
    // Arms
    BodyPose.LEFT_SHOULDER to BodyPose.LEFT_ELBOW,
    BodyPose.LEFT_ELBOW to BodyPose.LEFT_WRIST,
    BodyPose.RIGHT_SHOULDER to BodyPose.RIGHT_ELBOW,
    BodyPose.RIGHT_ELBOW to BodyPose.RIGHT_WRIST,
    // Legs
    BodyPose.LEFT_HIP to BodyPose.LEFT_KNEE,
    BodyPose.LEFT_KNEE to BodyPose.LEFT_ANKLE,
    BodyPose.RIGHT_HIP to BodyPose.RIGHT_KNEE,
    BodyPose.RIGHT_KNEE to BodyPose.RIGHT_ANKLE,
    // Feet
    BodyPose.LEFT_ANKLE to BodyPose.LEFT_HEEL,
    BodyPose.LEFT_HEEL to BodyPose.LEFT_FOOT_INDEX,
    BodyPose.LEFT_ANKLE to BodyPose.LEFT_FOOT_INDEX,
    BodyPose.RIGHT_ANKLE to BodyPose.RIGHT_HEEL,
    BodyPose.RIGHT_HEEL to BodyPose.RIGHT_FOOT_INDEX,
    BodyPose.RIGHT_ANKLE to BodyPose.RIGHT_FOOT_INDEX,
)

/** Joints worth a dot: nose + everything from the shoulders down. */
private val JOINT_INDICES = intArrayOf(BodyPose.NOSE) +
    (BodyPose.LEFT_SHOULDER..BodyPose.RIGHT_FOOT_INDEX).toList().toIntArray()

/**
 * Draws the detected skeleton over the camera preview.
 *
 * Landmarks are normalized to the processed image, which was already mirrored
 * for the front camera before inference — so no flipping happens here. The
 * mapping replicates PreviewView's FILL_CENTER: scale to cover, center the
 * overflow.
 */
@Composable
fun SkeletonOverlay(
    detection: PoseDetectionResult?,
    formBroken: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val pose = detection?.pose ?: return@Canvas
        if (detection.imageWidth <= 0 || detection.imageHeight <= 0) return@Canvas

        val scale = max(
            size.width / detection.imageWidth,
            size.height / detection.imageHeight,
        )
        val offsetX = (size.width - detection.imageWidth * scale) / 2f
        val offsetY = (size.height - detection.imageHeight * scale) / 2f

        fun mapped(index: Int): Offset? {
            val landmark = pose[index]
            if (landmark.visibility < 0.5f) return null
            return Offset(
                landmark.x * detection.imageWidth * scale + offsetX,
                landmark.y * detection.imageHeight * scale + offsetY,
            )
        }

        val boneColor = if (formBroken) SKELETON_RED else SKELETON_GREEN

        CONNECTIONS.forEach { (startIndex, endIndex) ->
            val start = mapped(startIndex) ?: return@forEach
            val end = mapped(endIndex) ?: return@forEach
            drawLine(
                color = boneColor,
                start = start,
                end = end,
                strokeWidth = 6f,
                cap = StrokeCap.Round,
            )
        }

        JOINT_INDICES.forEach { index ->
            mapped(index)?.let { center ->
                drawCircle(color = Color.White, radius = 7f, center = center)
                drawCircle(color = boneColor, radius = 4f, center = center)
            }
        }
    }
}
