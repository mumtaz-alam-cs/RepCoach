package com.fablebuild.repcoach.data

import android.content.Context
import com.fablebuild.repcoach.data.db.AppDatabase
import com.fablebuild.repcoach.data.db.WorkoutSessionEntity
import com.fablebuild.repcoach.domain.model.WorkoutSummary
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** A saved session decoded from the database row. */
data class SessionRecord(
    val id: Long,
    val exerciseName: String,
    val startedAtEpochMs: Long,
    val durationMs: Long,
    val sets: Int,
    val totalReps: Int,
    val setReps: List<Int>,
    val formIssues: Map<String, Int>,
)

class SessionRepository(context: Context) {
    private val dao = AppDatabase.get(context).sessionDao()
    private val gson = Gson()

    // Saves outlive the ViewModel that requested them (user navigates away
    // right after tapping Done), so inserts run in a repository-owned scope.
    private val writeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun save(summary: WorkoutSummary, startedAtEpochMs: Long) {
        writeScope.launch {
            dao.insert(
                WorkoutSessionEntity(
                    exerciseName = summary.exerciseName,
                    startedAtEpochMs = startedAtEpochMs,
                    durationMs = summary.durationMs,
                    sets = summary.sets,
                    totalReps = summary.totalReps,
                    setRepsJson = gson.toJson(summary.setReps),
                    formIssuesJson = gson.toJson(summary.formIssues),
                ),
            )
        }
    }

    fun observeAll(): Flow<List<WorkoutSessionEntity>> = dao.observeAll()

    fun decode(entity: WorkoutSessionEntity): SessionRecord {
        val setReps: List<Int> = runCatching {
            gson.fromJson<List<Int>>(
                entity.setRepsJson,
                object : TypeToken<List<Int>>() {}.type,
            )
        }.getOrNull() ?: emptyList()
        val issues: Map<String, Int> = runCatching {
            gson.fromJson<Map<String, Int>>(
                entity.formIssuesJson,
                object : TypeToken<Map<String, Int>>() {}.type,
            )
        }.getOrNull() ?: emptyMap()
        return SessionRecord(
            id = entity.id,
            exerciseName = entity.exerciseName,
            startedAtEpochMs = entity.startedAtEpochMs,
            durationMs = entity.durationMs,
            sets = entity.sets,
            totalReps = entity.totalReps,
            setReps = setReps,
            formIssues = issues,
        )
    }
}
