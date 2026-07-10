package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.Landmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class AngleMathTest {

    private fun lm(x: Float, y: Float) = Landmark(x = x, y = y)

    @Test
    fun `straight line gives 180 degrees`() {
        val angle = AngleMath.jointAngle(lm(0.2f, 0.5f), lm(0.5f, 0.5f), lm(0.8f, 0.5f))
        assertEquals(180f, angle, 0.01f)
    }

    @Test
    fun `perpendicular segments give 90 degrees`() {
        val angle = AngleMath.jointAngle(lm(0.5f, 0.2f), lm(0.5f, 0.5f), lm(0.8f, 0.5f))
        assertEquals(90f, angle, 0.01f)
    }

    @Test
    fun `fully folded segments give near zero`() {
        val angle = AngleMath.jointAngle(lm(0.8f, 0.5f), lm(0.5f, 0.5f), lm(0.8f, 0.52f))
        assertTrue("expected < 5°, got $angle", angle < 5f)
    }

    @Test
    fun `angle is normalized across the atan2 wrap-around`() {
        // Segments at +170° and −170° from the vertex: raw atan2 difference is 340°,
        // but the interior angle between them is 20°.
        val vertex = lm(0.5f, 0.5f)
        val first = lm(
            0.5f + 0.3f * cos(Math.toRadians(170.0)).toFloat(),
            0.5f + 0.3f * sin(Math.toRadians(170.0)).toFloat(),
        )
        val last = lm(
            0.5f + 0.3f * cos(Math.toRadians(-170.0)).toFloat(),
            0.5f + 0.3f * sin(Math.toRadians(-170.0)).toFloat(),
        )
        assertEquals(20f, AngleMath.jointAngle(first, vertex, last), 0.01f)
    }

    @Test
    fun `joint angle is invariant under horizontal mirroring`() {
        // Front-camera (selfie) frames are mirrored in x; angles must not change.
        val original = AngleMath.jointAngle(lm(0.3f, 0.2f), lm(0.45f, 0.5f), lm(0.7f, 0.65f))
        val mirrored = AngleMath.jointAngle(
            lm(1f - 0.3f, 0.2f),
            lm(1f - 0.45f, 0.5f),
            lm(1f - 0.7f, 0.65f),
        )
        assertEquals(original, mirrored, 0.01f)
    }

    @Test
    fun `vertical deviation is zero when hanging straight down`() {
        val deviation = AngleMath.verticalDeviation(top = lm(0.5f, 0.3f), bottom = lm(0.5f, 0.6f))
        assertEquals(0f, deviation, 0.01f)
    }

    @Test
    fun `vertical deviation is 45 degrees on a diagonal`() {
        val deviation = AngleMath.verticalDeviation(top = lm(0.5f, 0.3f), bottom = lm(0.6f, 0.4f))
        assertEquals(45f, deviation, 0.01f)
    }

    @Test
    fun `vertical deviation exceeds 90 when bottom is above top`() {
        val deviation = AngleMath.verticalDeviation(top = lm(0.5f, 0.5f), bottom = lm(0.55f, 0.3f))
        assertTrue("expected > 90°, got $deviation", deviation > 90f)
    }
}
