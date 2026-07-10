package com.fablebuild.repcoach.ui.record

import androidx.camera.core.CameraSelector
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fablebuild.repcoach.ui.common.CameraPermissionGate
import com.fablebuild.repcoach.ui.workout.CameraPreview
import com.fablebuild.repcoach.ui.workout.SkeletonOverlay

/**
 * "Teach RepCoach a new exercise": the user demonstrates 3+ clean reps on
 * camera; the app learns which joint drives the movement and how to count it.
 */
@Composable
fun RecordExerciseScreen(onDone: () -> Unit) {
    val viewModel: RecordViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val detection by viewModel.latestDetection.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()

    LaunchedEffect(uiState) {
        if (uiState is RecordUiState.Saved) onDone()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        CameraPermissionGate {
            CameraPreview(
                lensFacing = CameraSelector.LENS_FACING_FRONT,
                onFrame = viewModel::onFrame,
                modifier = Modifier.fillMaxSize(),
            )
            SkeletonOverlay(
                detection = detection,
                formBroken = false,
                modifier = Modifier.fillMaxSize(),
            )
        }

        error?.let {
            Surface(
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 48.dp),
            ) {
                Text(it, modifier = Modifier.padding(12.dp), color = Color.White)
            }
        }

        when (val state = uiState) {
            is RecordUiState.Idle -> ControlsCard(alignment = Alignment.BottomCenter) {
                Text(
                    text = "Teach a new exercise",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = "Stand so your whole body is visible, then perform at least 3 slow, " +
                        "full-range reps with your best form. RepCoach learns the movement " +
                        "and how to count it — all on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = viewModel::startRecording, modifier = Modifier.fillMaxWidth()) {
                    Text("Start recording")
                }
                FilledTonalButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel")
                }
            }

            is RecordUiState.Countdown -> Text(
                text = "${state.secondsLeft}",
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )

            is RecordUiState.Recording -> ControlsCard(alignment = Alignment.BottomCenter) {
                Text(
                    text = "Recording… ${state.elapsedSeconds}s",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    text = "Do your reps now. Tap stop when you've finished at least 3.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = viewModel::stopRecording, modifier = Modifier.fillMaxWidth()) {
                    Text("Stop & analyze")
                }
            }

            is RecordUiState.Review -> {
                var name by remember { mutableStateOf("") }
                ControlsCard(alignment = Alignment.BottomCenter) {
                    Text(
                        text = "Movement learned!",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Detected ${state.built.detectedReps} reps · " +
                            "tracking your ${state.built.primaryJointLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Exercise name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.save(name, state.built) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Save exercise")
                    }
                    FilledTonalButton(onClick = viewModel::retry, modifier = Modifier.fillMaxWidth()) {
                        Text("Record again")
                    }
                }
            }

            is RecordUiState.Failed -> ControlsCard(alignment = Alignment.BottomCenter) {
                Text(
                    text = "Couldn't learn that",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(text = state.message, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Button(onClick = viewModel::retry, modifier = Modifier.fillMaxWidth()) {
                    Text("Try again")
                }
                FilledTonalButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel")
                }
            }

            is RecordUiState.Saved -> Unit // navigating away via LaunchedEffect
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.ControlsCard(
    alignment: Alignment,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .align(alignment)
            .padding(16.dp)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}
