package com.fablebuild.repcoach.domain.model

/** End-of-session totals shown when the user taps Finish. */
data class WorkoutSummary(
    val exerciseName: String,
    val sets: Int,
    val totalReps: Int,
    val durationMs: Long,
    /** Reps per completed set, in order. */
    val setReps: List<Int>,
    /** Form-issue message → number of times it occurred this session. */
    val formIssues: Map<String, Int>,
)
