package com.fablebuild.repcoach.domain.model

/**
 * Identifies which exercise a workout screen should run: a built-in analyzer
 * or a user-recorded custom exercise stored in the database.
 * Serializes to/from a navigation route segment.
 */
sealed interface ExerciseKey {
    data class Builtin(val type: ExerciseType) : ExerciseKey
    data class Custom(val id: Long) : ExerciseKey

    fun encode(): String = when (this) {
        is Builtin -> "builtin_${type.name}"
        is Custom -> "custom_$id"
    }

    companion object {
        fun decode(raw: String): ExerciseKey? = when {
            raw.startsWith("builtin_") ->
                runCatching { Builtin(ExerciseType.valueOf(raw.removePrefix("builtin_"))) }.getOrNull()

            raw.startsWith("custom_") ->
                raw.removePrefix("custom_").toLongOrNull()?.let(::Custom)

            else -> null
        }
    }
}
