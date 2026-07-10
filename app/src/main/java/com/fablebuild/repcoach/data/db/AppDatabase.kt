package com.fablebuild.repcoach.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "workout_sessions")
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val exerciseName: String,
    val startedAtEpochMs: Long,
    val durationMs: Long,
    val sets: Int,
    val totalReps: Int,
    /** JSON array of reps per set, e.g. [12, 10, 8]. */
    val setRepsJson: String,
    /** JSON object of form-issue message → occurrence count. */
    val formIssuesJson: String,
)

@Entity(tableName = "custom_exercises")
data class CustomExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtEpochMs: Long,
    /** Gson-serialized [com.fablebuild.repcoach.domain.custom.ExerciseTemplate]. */
    val templateJson: String,
)

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: WorkoutSessionEntity)

    @Query("SELECT * FROM workout_sessions ORDER BY startedAtEpochMs DESC")
    fun observeAll(): Flow<List<WorkoutSessionEntity>>
}

@Dao
interface CustomExerciseDao {
    @Insert
    suspend fun insert(exercise: CustomExerciseEntity): Long

    @Query("SELECT * FROM custom_exercises ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<CustomExerciseEntity>>

    @Query("SELECT * FROM custom_exercises WHERE id = :id")
    suspend fun getById(id: Long): CustomExerciseEntity?

    @Delete
    suspend fun delete(exercise: CustomExerciseEntity)
}

@Database(
    entities = [WorkoutSessionEntity::class, CustomExerciseEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun customExerciseDao(): CustomExerciseDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "repcoach.db",
                ).build().also { instance = it }
            }
    }
}
