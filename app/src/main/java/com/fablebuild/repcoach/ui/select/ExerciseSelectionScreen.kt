package com.fablebuild.repcoach.ui.select

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fablebuild.repcoach.data.ProfileRepository
import com.fablebuild.repcoach.data.db.AppDatabase
import com.fablebuild.repcoach.data.db.CustomExerciseEntity
import com.fablebuild.repcoach.domain.model.ExerciseKey
import com.fablebuild.repcoach.domain.model.ExerciseType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val ExerciseType.hint: String
    get() = when (this) {
        ExerciseType.PUSH_UP -> "Elbow angle + body line · film from the side"
        ExerciseType.PULL_UP -> "Chin over the bar · face the camera"
        ExerciseType.CHIN_UP -> "Chin over the bar · face the camera"
        ExerciseType.BICEP_CURL -> "Elbow angle, pinned elbows · face the camera"
        ExerciseType.DEADLIFT -> "Hip hinge + flat back · film from the side"
        ExerciseType.SQUAT -> "Knee depth + chest up · film from the side"
        ExerciseType.LUNGE -> "Front knee + upright torso · film from the side"
        ExerciseType.OVERHEAD_PRESS -> "Lockout above your head · face the camera"
        ExerciseType.LATERAL_RAISE -> "Raise to shoulder height · face the camera"
        ExerciseType.SIT_UP -> "Full range sit-up · film from the side"
        ExerciseType.JUMPING_JACK -> "Arms overhead each rep · face the camera"
    }

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val customDao = AppDatabase.get(application).customExerciseDao()

    val customExercises = customDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val userName = ProfileRepository(application).profile
        .map { it.name }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    fun delete(entity: CustomExerciseEntity) {
        viewModelScope.launch(Dispatchers.IO) { customDao.delete(entity) }
    }
}

@Composable
fun ExerciseSelectionScreen(
    onExerciseSelected: (ExerciseKey) -> Unit,
    onCreateExercise: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    val viewModel: HomeViewModel = viewModel()
    val customExercises by viewModel.customExercises.collectAsStateWithLifecycle()
    val userName by viewModel.userName.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(40.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (userName.isBlank()) "RepCoach" else "Hi, $userName",
                    style = MaterialTheme.typography.headlineLarge,
                )
                Text(
                    text = "Everything runs on-device — nothing leaves your phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onOpenHistory) { Text("History") }
            TextButton(onClick = onOpenProfile) { Text("Profile") }
        }
        Spacer(Modifier.height(16.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            item {
                Card(onClick = onCreateExercise, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "＋ Teach a new exercise",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Record yourself doing 3 good reps — RepCoach learns to count and coach it",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (customExercises.isNotEmpty()) {
                item {
                    Text(
                        text = "Your exercises",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(customExercises, key = { "custom${it.id}" }) { custom ->
                    Card(
                        onClick = { onExerciseSelected(ExerciseKey.Custom(custom.id)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(custom.name, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    text = "Learned from your recording",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { viewModel.delete(custom) }) { Text("Delete") }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Built-in exercises",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(ExerciseType.entries, key = { it.name }) { exercise ->
                Card(
                    onClick = { onExerciseSelected(ExerciseKey.Builtin(exercise)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(exercise.displayName, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = exercise.hint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}
