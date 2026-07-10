package com.fablebuild.repcoach.ui.profile

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fablebuild.repcoach.data.ProfileRepository
import com.fablebuild.repcoach.data.UserProfile
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProfileViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = ProfileRepository(application)

    val profile = repository.profile
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserProfile())

    fun save(profile: UserProfile) {
        viewModelScope.launch { repository.update(profile) }
    }
}

@Composable
fun ProfileScreen(onBack: () -> Unit) {
    val viewModel: ProfileViewModel = viewModel()
    val saved by viewModel.profile.collectAsStateWithLifecycle()

    var name by remember { mutableStateOf(saved.name) }
    var targetReps by remember { mutableStateOf(saved.targetRepsPerSet.toFloat()) }
    var restSeconds by remember { mutableStateOf(saved.autoSetRestSeconds.toFloat()) }
    var voiceEnabled by remember { mutableStateOf(saved.voiceCoachEnabled) }

    // Sync local editors once the persisted profile arrives.
    LaunchedEffect(saved) {
        name = saved.name
        targetReps = saved.targetRepsPerSet.toFloat()
        restSeconds = saved.autoSetRestSeconds.toFloat()
        voiceEnabled = saved.voiceCoachEnabled
    }

    fun persist() {
        viewModel.save(
            UserProfile(
                name = name,
                targetRepsPerSet = targetReps.toInt().coerceIn(1, 50),
                autoSetRestSeconds = restSeconds.toInt().coerceIn(3, 30),
                voiceCoachEnabled = voiceEnabled,
            ),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Spacer(Modifier.height(40.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Profile",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onBack) { Text("Back") }
        }

        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
                persist()
            },
            label = { Text("Your name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(8.dp))
        Text("Rep goal per set: ${targetReps.toInt()}", style = MaterialTheme.typography.titleMedium)
        Slider(
            value = targetReps,
            onValueChange = { targetReps = it },
            onValueChangeFinished = ::persist,
            valueRange = 1f..30f,
            steps = 28,
        )
        Text(
            text = "The progress ring on the workout screen fills toward this goal.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Auto-log set after ${restSeconds.toInt()}s of rest",
            style = MaterialTheme.typography.titleMedium,
        )
        Slider(
            value = restSeconds,
            onValueChange = { restSeconds = it },
            onValueChangeFinished = ::persist,
            valueRange = 3f..30f,
            steps = 26,
        )
        Text(
            text = "Stop moving for this long and the current set is logged automatically.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Voice coach", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Counts reps aloud and calls out form corrections — offline, using your phone's speech engine.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = voiceEnabled,
                onCheckedChange = {
                    voiceEnabled = it
                    persist()
                },
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
