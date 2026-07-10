package com.fablebuild.repcoach.domain.analyzer

import com.fablebuild.repcoach.domain.model.ExerciseType

object ExerciseAnalyzers {
    fun create(type: ExerciseType): ExerciseAnalyzer = when (type) {
        ExerciseType.BICEP_CURL -> BicepCurlAnalyzer()
        ExerciseType.PUSH_UP -> PushUpAnalyzer()
        ExerciseType.PULL_UP -> PullUpAnalyzer(ExerciseType.PULL_UP)
        ExerciseType.CHIN_UP -> PullUpAnalyzer(ExerciseType.CHIN_UP)
        ExerciseType.DEADLIFT -> DeadliftAnalyzer()
        ExerciseType.SQUAT -> SquatAnalyzer()
        ExerciseType.LUNGE -> LungeAnalyzer()
        ExerciseType.OVERHEAD_PRESS -> OverheadPressAnalyzer()
        ExerciseType.LATERAL_RAISE -> LateralRaiseAnalyzer()
        ExerciseType.SIT_UP -> SitUpAnalyzer()
        ExerciseType.JUMPING_JACK -> JumpingJackAnalyzer()
    }
}
