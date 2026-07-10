package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.Landmark
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Pure 2D angle math on normalized landmark coordinates.
 *
 * Angles here are magnitude-only, so results are identical for mirrored
 * (front-camera) input — mirroring only matters when drawing the overlay.
 *
 * Note: coordinates are normalized to the image, so a non-square frame slightly
 * distorts absolute angles. Joint angles compare the same skeleton against
 * itself frame-to-frame, which makes threshold-based rep detection robust anyway.
 */
object AngleMath {

    /**
     * Interior angle at [vertex] formed by the segments vertex→[first] and
     * vertex→[last], in degrees within [0, 180].
     *
     * E.g. elbow angle = jointAngle(shoulder, elbow, wrist):
     * straight arm ≈ 180°, fully curled ≈ 30–40°.
     */
    fun jointAngle(first: Landmark, vertex: Landmark, last: Landmark): Float {
        val radians = atan2(last.y - vertex.y, last.x - vertex.x) -
            atan2(first.y - vertex.y, first.x - vertex.x)
        var degrees = abs(Math.toDegrees(radians.toDouble()).toFloat())
        if (degrees > 180f) {
            degrees = 360f - degrees
        }
        return degrees
    }

    /**
     * How far the segment [top]→[bottom] leans away from hanging straight down,
     * in degrees. 0° = perfectly vertical (bottom directly below top),
     * 90° = horizontal, > 90° = bottom is *above* top.
     *
     * Image coordinates: y grows downward.
     */
    fun verticalDeviation(top: Landmark, bottom: Landmark): Float {
        val dx = abs(bottom.x - top.x)
        val dy = bottom.y - top.y
        return Math.toDegrees(atan2(dx, dy).toDouble()).toFloat()
    }
}
