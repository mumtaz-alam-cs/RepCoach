package com.fablebuild.repcoach.data

/**
 * Turns raw form-issue tallies into human coaching suggestions. Deliberately
 * rule-based rather than an on-device LLM: the issue space is small, curated
 * advice is more reliable than generated text, and it costs zero megabytes.
 */
object InsightEngine {

    private val suggestions: Map<String, String> = mapOf(
        // Bicep curls
        "Keep your elbow pinned to your side" to
            "Your upper arm swings during curls — that recruits the shoulder instead of the bicep. " +
            "Try lighter weight and press your elbow against your ribs.",
        "Partial rep — curl all the way up" to
            "You're cutting curls short. Full range (straight arm to full squeeze) beats extra half-reps.",
        "Extend your arm fully between reps" to
            "Let the arm straighten completely at the bottom — partial lockouts shorten the muscle's working range.",
        // Push-ups
        "Straighten your back — keep your hips in line" to
            "Your hips sag or pike during push-ups. Squeeze your glutes and brace your core like a plank.",
        "Partial rep — lower your chest further" to
            "Aim your chest toward the floor until the elbows pass 90° — depth builds strength faster than volume.",
        "Lock your elbows at the top" to
            "Finish each push-up with straight arms — it resets your shoulder position for the next rep.",
        // Pull-ups / chin-ups
        "No rep — chin didn't clear the bar" to
            "Reps end when your chin passes the bar. If you stall, try slow negatives or band assistance.",
        "Extend to a dead hang between reps" to
            "Start every pull from a dead hang — half-hangs shift work away from the lats.",
        "Partial rep — pull higher" to
            "Drive your elbows down and back to finish the pull higher.",
        // Deadlifts
        "Rounding back! Bend your knees and lift your chest" to
            "Your back folds toward horizontal with straight knees — a classic injury pattern. " +
            "Reset with bent knees, chest up, and hinge from the hips.",
        "Stand all the way up — lock out your hips" to
            "Finish deadlifts standing tall with hips locked out; soft lockouts leave reps incomplete.",
        "Partial rep — hinge through the full range" to
            "Lower the bar through the full hinge before standing back up.",
        // Squats / lunges
        "Chest up — don't fold forward" to
            "You fold forward in the squat. Try elevating your heels slightly and bracing your core before descending.",
        "Partial rep — squat deeper" to
            "Aim for thighs at least parallel — shallow squats mostly skip the glutes.",
        "Keep your torso upright" to
            "In lunges, think 'elevator, not escalator' — drop straight down instead of leaning forward.",
        // Overhead press / raises
        "No rep — lock out above your head" to
            "Finish presses with the weight stacked over your ears, arms locked.",
        "Keep your arms straighter" to
            "Bent elbows turn lateral raises into a swing. Lighter weight, slight elbow bend only.",
        // Generic
        "Too fast — control the movement" to
            "Reps are moving faster than control allows. Slow the lowering phase to ~2 seconds.",
        "Too fast — raise and lower with control" to
            "Slow down lateral raises — momentum does the lifting when you swing.",
    )

    /** Coaching suggestion for one exact feedback message, if we have one. */
    fun suggestionFor(issueMessage: String): String? = suggestions[issueMessage]

    /** Top suggestions for a session's issue tally, worst offenders first. */
    fun suggestionsFor(issues: Map<String, Int>, limit: Int = 2): List<String> =
        issues.entries
            .sortedByDescending { it.value }
            .mapNotNull { suggestionFor(it.key) }
            .distinct()
            .take(limit)

    /** Aggregates issues across many sessions into one headline insight. */
    fun headlineInsight(allIssues: List<Map<String, Int>>): Pair<String, String>? {
        val totals = mutableMapOf<String, Int>()
        allIssues.forEach { session ->
            session.forEach { (message, count) -> totals.merge(message, count, Int::plus) }
        }
        val top = totals.entries.maxByOrNull { it.value } ?: return null
        val suggestion = suggestionFor(top.key) ?: return null
        return top.key to suggestion
    }
}
