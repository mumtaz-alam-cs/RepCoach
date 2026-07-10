package com.fablebuild.repcoach.domain.model

/**
 * A single piece of real-time coaching feedback.
 *
 * @param triggersHaptic whether the UI layer should fire a haptic pulse alongside
 *        the on-screen message (used for form breaks the user must feel immediately)
 */
data class FormFeedback(
    val message: String,
    val severity: Severity,
    val triggersHaptic: Boolean = severity == Severity.CRITICAL,
) {
    enum class Severity { INFO, WARNING, CRITICAL }
}
