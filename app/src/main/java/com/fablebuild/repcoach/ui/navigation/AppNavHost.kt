package com.fablebuild.repcoach.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.fablebuild.repcoach.domain.model.ExerciseKey
import com.fablebuild.repcoach.ui.history.HistoryScreen
import com.fablebuild.repcoach.ui.profile.ProfileScreen
import com.fablebuild.repcoach.ui.record.RecordExerciseScreen
import com.fablebuild.repcoach.ui.select.ExerciseSelectionScreen
import com.fablebuild.repcoach.ui.workout.WorkoutScreen

private const val ROUTE_HOME = "home"
private const val ROUTE_WORKOUT = "workout/{exerciseKey}"
private const val ROUTE_RECORD = "record"
private const val ROUTE_HISTORY = "history"
private const val ROUTE_PROFILE = "profile"

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = ROUTE_HOME) {
        composable(ROUTE_HOME) {
            ExerciseSelectionScreen(
                onExerciseSelected = { key ->
                    navController.navigate("workout/${key.encode()}")
                },
                onCreateExercise = { navController.navigate(ROUTE_RECORD) },
                onOpenHistory = { navController.navigate(ROUTE_HISTORY) },
                onOpenProfile = { navController.navigate(ROUTE_PROFILE) },
            )
        }
        composable(ROUTE_WORKOUT) { backStackEntry ->
            val key = backStackEntry.arguments
                ?.getString("exerciseKey")
                ?.let(ExerciseKey::decode)
            if (key == null) {
                navController.popBackStack()
            } else {
                WorkoutScreen(
                    exerciseKey = key,
                    onExit = { navController.popBackStack() },
                )
            }
        }
        composable(ROUTE_RECORD) {
            RecordExerciseScreen(onDone = { navController.popBackStack() })
        }
        composable(ROUTE_HISTORY) {
            HistoryScreen(onBack = { navController.popBackStack() })
        }
        composable(ROUTE_PROFILE) {
            ProfileScreen(onBack = { navController.popBackStack() })
        }
    }
}
