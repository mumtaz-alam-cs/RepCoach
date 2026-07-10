package com.fablebuild.repcoach.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Spoken coaching over the device's text-to-speech engine — fully offline once
 * the system voice is on the phone (Android ships one by default; no network
 * call is ever made by this class).
 *
 * Priorities: form corrections interrupt (QUEUE_FLUSH), rep counts are quick
 * and also flush (a stale count is worse than none), milestones queue.
 * Every message type is rate-limited so the coach never chatters.
 */
class VoiceCoach(context: Context) {

    @Volatile
    private var ready = false

    @Volatile
    var enabled: Boolean = true

    private val lastSpokenAtMs = mutableMapOf<String, Long>()

    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                tts?.setSpeechRate(1.1f)
                ready = true
            }
        }
    }

    /** Speaks the running rep count ("one", "two", …). */
    fun sayRepCount(count: Int) {
        speak(text = "$count", key = "rep_count", minGapMs = 300L)
    }

    /** Speaks a form correction, interrupting anything else. */
    fun sayCorrection(message: String) {
        speak(text = message, key = "correction:$message", minGapMs = 8_000L)
    }

    fun saySetComplete(setNumber: Int, reps: Int) {
        speak(text = "Set $setNumber done, $reps reps. Rest up.", key = "set_done", minGapMs = 3_000L)
    }

    fun sayWorkoutComplete(sets: Int, totalReps: Int) {
        speak(
            text = "Workout complete. $sets sets, $totalReps total reps. Nice work.",
            key = "workout_done",
            minGapMs = 3_000L,
        )
    }

    fun sayReady(exerciseName: String) {
        speak(text = "$exerciseName. I'm watching your form. Go when ready.", key = "ready", minGapMs = 3_000L)
    }

    private fun speak(text: String, key: String, minGapMs: Long) {
        if (!enabled || !ready) return
        val now = System.currentTimeMillis()
        val last = lastSpokenAtMs[key] ?: 0L
        if (now - last < minGapMs) return
        lastSpokenAtMs[key] = now
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, key)
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }
}
