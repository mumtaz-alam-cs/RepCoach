package com.fablebuild.repcoach.ui.history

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
import com.fablebuild.repcoach.data.InsightEngine
import com.fablebuild.repcoach.data.SessionRecord
import com.fablebuild.repcoach.data.SessionRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SessionRepository(application)

    val sessions = repository.observeAll()
        .map { entities -> entities.map(repository::decode) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val viewModel: HistoryViewModel = viewModel()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(40.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Workout log",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onBack) { Text("Back") }
        }
        Spacer(Modifier.height(8.dp))

        if (sessions.isEmpty()) {
            Text(
                text = "No workouts yet — finish a session and it lands here.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }

        val weekAgoMs = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        val thisWeek = sessions.filter { it.startedAtEpochMs >= weekAgoMs }
        val headline = InsightEngine.headlineInsight(sessions.map { it.formIssues })

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text("This week", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${thisWeek.size} workouts · " +
                                "${thisWeek.sumOf { it.totalReps }} reps · " +
                                "${thisWeek.sumOf { it.sets }} sets",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            headline?.let { (issue, suggestion) ->
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(20.dp)) {
                            Text(
                                text = "Work on this",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(issue, fontWeight = FontWeight.Bold)
                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            items(sessions, key = { it.id }) { session ->
                SessionCard(session)
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

private val dateFormat = SimpleDateFormat("EEE d MMM · HH:mm", Locale.getDefault())

@Composable
private fun SessionCard(session: SessionRecord) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = dateFormat.format(Date(session.startedAtEpochMs)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(session.exerciseName, style = MaterialTheme.typography.titleLarge)
            Text(
                text = buildString {
                    if (session.setReps.isNotEmpty()) {
                        append(session.setReps.joinToString(" · "))
                        append("  (${session.totalReps} reps)")
                    } else {
                        append("${session.totalReps} reps · ${session.sets} sets")
                    }
                    val minutes = session.durationMs / 60_000
                    val seconds = (session.durationMs / 1_000) % 60
                    append(String.format(Locale.US, " · %d:%02d", minutes, seconds))
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            val topIssue = session.formIssues.entries.maxByOrNull { it.value }
            if (topIssue != null) {
                Text(
                    text = "⚠ ${topIssue.key} (×${topIssue.value})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (session.totalReps > 0) {
                Text(
                    text = "✓ Clean form",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
