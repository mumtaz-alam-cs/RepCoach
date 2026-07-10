package com.fablebuild.repcoach.domain.analyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HysteresisRepCounterTest {

    private fun counter() = HysteresisRepCounter(
        highThresholdDeg = 160f,
        lowThresholdDeg = 40f,
        partialAttemptBelowDeg = 100f,
    )

    private fun countReps(counter: HysteresisRepCounter, angles: List<Float>): Int =
        angles.count { counter.update(it).repCompleted }

    @Test
    fun `full cycle counts one rep`() {
        assertEquals(1, countReps(counter(), listOf(175f, 120f, 35f, 120f, 175f)))
    }

    @Test
    fun `angle jump after dropped frames cascades to LOW in a single update`() {
        val counter = counter()
        counter.update(175f)
        val update = counter.update(35f)
        assertEquals(HysteresisRepCounter.Phase.LOW, update.phase)
        // And the cycle still closes with one rep.
        assertTrue(counter.update(175f).repCompleted)
    }

    @Test
    fun `jitter around one threshold never completes a rep`() {
        assertEquals(0, countReps(counter(), listOf(175f, 158f, 165f, 155f, 170f, 159f, 168f)))
    }

    @Test
    fun `reversal below the partial threshold flags a partial attempt`() {
        val counter = counter()
        listOf(175f, 120f, 90f).forEach { counter.update(it) }
        val update = counter.update(170f)
        assertTrue(update.partialAttempt)
        assertFalse(update.repCompleted)
    }

    @Test
    fun `shallow reversal is not flagged as a partial attempt`() {
        val counter = counter()
        listOf(175f, 155f).forEach { counter.update(it) }
        assertFalse(counter.update(170f).partialAttempt)
    }

    @Test
    fun `bouncing back to LOW flags an incomplete return`() {
        val counter = counter()
        listOf(175f, 35f, 120f).forEach { counter.update(it) }
        val update = counter.update(35f)
        assertTrue(update.incompleteReturn)
        assertEquals(HysteresisRepCounter.Phase.LOW, update.phase)
    }

    @Test
    fun `thresholds adapt toward the observed range of motion after a rep`() {
        val counter = counter()
        listOf(175f, 120f, 35f, 120f, 175f).forEach { counter.update(it) }
        assertTrue("high should drift down from 160, got ${counter.highDeg}", counter.highDeg < 160f)
        assertTrue("low should drift up from 40, got ${counter.lowDeg}", counter.lowDeg > 40f)
    }

    @Test
    fun `a glitch cycle faster than the minimum duration is not counted`() {
        val counter = HysteresisRepCounter(
            highThresholdDeg = 160f,
            lowThresholdDeg = 40f,
            partialAttemptBelowDeg = 100f,
            minRepDurationMs = 400L,
        )
        counter.update(175f, timestampMs = 1_000L)
        counter.update(35f, timestampMs = 1_050L)
        val update = counter.update(175f, timestampMs = 1_100L) // 50 ms "rep"
        assertFalse(update.repCompleted)
        assertTrue(update.tooFast)
    }

    @Test
    fun `stuck thresholds recover from the observed motion and reps start counting`() {
        val counter = counter()
        // The user cycles 150°↔60° — never crossing the default 160° top, so the
        // default thresholds would count nothing forever.
        var timestamp = 0L
        var reps = 0
        repeat(12) {
            timestamp += 500L
            if (counter.update(150f, timestamp).repCompleted) reps++
            timestamp += 500L
            if (counter.update(60f, timestamp).repCompleted) reps++
        }
        assertTrue("expected recovery to unlock counting, got $reps reps", reps >= 1)
    }

    @Test
    fun `reset restarts the cycle`() {
        val counter = counter()
        listOf(175f, 35f).forEach { counter.update(it) }
        counter.reset()
        assertEquals(HysteresisRepCounter.Phase.HIGH, counter.phase)
        assertEquals(1, countReps(counter, listOf(175f, 35f, 175f)))
    }
}
