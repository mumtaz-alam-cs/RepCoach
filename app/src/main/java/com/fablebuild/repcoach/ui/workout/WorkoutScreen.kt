package com.fablebuild.repcoach.ui.workout

import androidx.camera.core.CameraSelector
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fablebuild.repcoach.data.InsightEngine
import com.fablebuild.repcoach.domain.model.ExerciseKey
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase
import com.fablebuild.repcoach.domain.model.WorkoutSummary
import com.fablebuild.repcoach.ui.common.CameraPermissionGate
import java.util.Locale

@Composable
fun WorkoutScreen(
    exerciseKey: ExerciseKey,
    onExit: () -> Unit,
) {
    val viewModel: WorkoutViewModel =
        viewModel(factory = WorkoutViewModel.factory(exerciseKey), key = exerciseKey.encode())
    val state by viewModel.workoutState.collectAsStateWithLifecycle()
    val detection by viewModel.latestDetection.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()

    var lensFacing by remember { mutableStateOf(CameraSelector.LENS_FACING_FRONT) }
    var showSummary by remember { mutableStateOf(false) }

    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state.totalReps) {
        if (state.totalReps > 0) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }
    val activeFeedback = state.feedback.maxByOrNull { it.severity.ordinal }
    val formBroken = state.feedback.any { it.severity == FormFeedback.Severity.CRITICAL }
    LaunchedEffect(activeFeedback) {
        if (activeFeedback?.triggersHaptic == true) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        CameraPermissionGate {
            CameraPreview(
                lensFacing = lensFacing,
                onFrame = viewModel::onFrame,
                modifier = Modifier.fillMaxSize(),
            )
            SkeletonOverlay(
                detection = detection,
                formBroken = formBroken,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Chip(text = state.exerciseName ?: "Loading…")
            error?.let { FeedbackBanner(message = it, color = MaterialTheme.colorScheme.error) }
            activeFeedback?.let {
                FeedbackBanner(message = it.message, color = it.severity.bannerColor())
            }
        }

        if (state.isResting) {
            RestCard(
                restSeconds = state.restSeconds,
                setJustLogged = state.setCount,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        BottomBar(
            repCount = state.repCount,
            targetReps = state.targetReps,
            currentSet = state.setCount + 1,
            totalReps = state.totalReps,
            angleDeg = state.primaryAngleDeg,
            phase = state.repPhase,
            onFlipCamera = {
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                    CameraSelector.LENS_FACING_BACK
                } else {
                    CameraSelector.LENS_FACING_FRONT
                }
            },
            onNextSet = viewModel::completeSet,
            onFinish = { showSummary = true },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(24.dp),
        )
    }

    if (showSummary) {
        val summary = remember { viewModel.buildSummary() }
        SummaryDialog(
            summary = summary,
            onConfirm = {
                viewModel.saveAndFinish(summary)
                onExit()
            },
            onDismiss = { showSummary = false },
        )
    }
}

@Composable
private fun Chip(text: String) {
    Surface(
        color = Color(0xB3000000),
        contentColor = Color.White,
        shape = MaterialTheme.shapes.large,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

private fun FormFeedback.Severity.bannerColor(): Color = when (this) {
    FormFeedback.Severity.INFO -> Color(0xCC30363D)
    FormFeedback.Severity.WARNING -> Color(0xCCB08800)
    FormFeedback.Severity.CRITICAL -> Color(0xCCC93C37)
}

@Composable
private fun FeedbackBanner(message: String, color: Color) {
    Surface(
        color = color,
        contentColor = Color.White,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.padding(top = 8.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun RestCard(restSeconds: Int, setJustLogged: Int, modifier: Modifier = Modifier) {
    Surface(
        color = Color(0xE61F6FEB),
        contentColor = Color.White,
        shape = MaterialTheme.shapes.large,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Set $setJustLogged logged", style = MaterialTheme.typography.titleMedium)
            Text(
                text = String.format(Locale.US, "%d:%02d", restSeconds / 60, restSeconds % 60),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
            )
            Text("Resting — first rep starts the next set", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Rep number inside a progress ring that fills toward the per-set target. */
@Composable
private fun RepRing(repCount: Int, targetReps: Int, modifier: Modifier = Modifier) {
    val progress = (repCount.toFloat() / targetReps.coerceAtLeast(1)).coerceIn(0f, 1f)
    val ringColor = if (repCount >= targetReps) Color(0xFFFFD700) else Color(0xFF7EE787)
    Box(modifier = modifier.size(120.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 10f, cap = StrokeCap.Round)
            val inset = 8f
            val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
            drawArc(
                color = Color(0x66FFFFFF),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = stroke,
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = stroke,
            )
        }
        AnimatedContent(targetState = repCount, label = "repCount") { count ->
            Text(
                text = "$count",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun BottomBar(
    repCount: Int,
    targetReps: Int,
    currentSet: Int,
    totalReps: Int,
    angleDeg: Float?,
    phase: RepPhase,
    onFlipCamera: () -> Unit,
    onNextSet: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
    ) {
        Column {
            RepRing(repCount = repCount, targetReps = targetReps)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "set $currentSet · goal $targetReps · $totalReps total",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
            )
            Text(
                text = buildString {
                    append(
                        when (phase) {
                            RepPhase.IDLE -> "ready"
                            RepPhase.CONCENTRIC -> "working"
                            RepPhase.ECCENTRIC -> "lowering"
                        },
                    )
                    angleDeg?.let { append(String.format(Locale.US, " · %.0f°", it)) }
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB0BEC5),
            )
        }
        Spacer(Modifier.width(16.dp).weight(1f))
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(onClick = onFlipCamera) { Text("Flip camera") }
            FilledTonalButton(onClick = onNextSet, enabled = repCount > 0) { Text("Next set") }
            Button(onClick = onFinish) { Text("Finish") }
        }
    }
}

@Composable
private fun SummaryDialog(
    summary: WorkoutSummary,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val minutes = summary.durationMs / 60_000
    val seconds = (summary.durationMs / 1_000) % 60
    val suggestions = InsightEngine.suggestionsFor(summary.formIssues)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Workout complete") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(summary.exerciseName, fontWeight = FontWeight.Bold)
                Text(
                    if (summary.setReps.isEmpty()) {
                        "No reps recorded"
                    } else {
                        "Sets: " + summary.setReps.joinToString(" · ") { "$it" } +
                            "  (${summary.totalReps} total)"
                    },
                )
                Text(String.format(Locale.US, "Duration: %d:%02d", minutes, seconds))
                if (suggestions.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Coaching notes", fontWeight = FontWeight.Bold)
                    suggestions.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                } else if (summary.totalReps > 0) {
                    Text(
                        "Clean form throughout — nice work!",
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Save & done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep going") } },
    )
}
