package com.fablebuild.repcoach.domain.model

/**
 * Where the lifter is within a single rep cycle. Generic names so the same enum
 * maps onto every exercise (curl: concentric = raising; push-up: concentric = pressing up).
 */
enum class RepPhase {
    /** No rep in progress — waiting in the start position (or not detected). */
    IDLE,

    /** Working phase of the rep (muscle shortening). */
    CONCENTRIC,

    /** Lowering/return phase of the rep (muscle lengthening). */
    ECCENTRIC,
}

/**
 * The single source of truth for a workout session. The ViewModel exposes this
 * via StateFlow<WorkoutState>; every UI element (rep counter, set counter,
 * feedback banner, rest timer, skeleton overlay tint) renders from it.
 */
data class WorkoutState(
    val exerciseName: String? = null,
    val repCount: Int = 0,
    val setCount: Int = 0,
    /** Reps across all sets this session (repCount only covers the current set). */
    val totalReps: Int = 0,
    /** Per-set rep goal from the user's profile; drives the progress ring. */
    val targetReps: Int = 10,
    val repPhase: RepPhase = RepPhase.IDLE,
    val feedback: List<FormFeedback> = emptyList(),
    val isResting: Boolean = false,
    /** Seconds since the current rest began (0 when not resting). */
    val restSeconds: Int = 0,
    /** Primary tracked joint angle (e.g. elbow for curls) for on-screen display/debugging. */
    val primaryAngleDeg: Float? = null,
)
