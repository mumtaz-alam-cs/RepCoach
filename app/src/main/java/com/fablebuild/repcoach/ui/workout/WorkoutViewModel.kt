package com.fablebuild.repcoach.ui.workout

import android.app.Application
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fablebuild.repcoach.data.ProfileRepository
import com.fablebuild.repcoach.data.SessionRepository
import com.fablebuild.repcoach.data.db.AppDatabase
import com.fablebuild.repcoach.domain.analyzer.ExerciseAnalyzer
import com.fablebuild.repcoach.domain.analyzer.ExerciseAnalyzers
import com.fablebuild.repcoach.domain.custom.CustomExerciseAnalyzer
import com.fablebuild.repcoach.domain.custom.ExerciseTemplate
import com.fablebuild.repcoach.domain.model.ExerciseKey
import com.fablebuild.repcoach.domain.model.FormFeedback
import com.fablebuild.repcoach.domain.model.RepPhase
import com.fablebuild.repcoach.domain.model.WorkoutState
import com.fablebuild.repcoach.domain.model.WorkoutSummary
import com.fablebuild.repcoach.pose.PoseDetectionManager
import com.fablebuild.repcoach.pose.PoseDetectionResult
import com.fablebuild.repcoach.voice.VoiceCoach
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns one workout session for one exercise (built-in or user-recorded).
 *
 * Data flow: CameraX frame → [onFrame] (camera executor) → MediaPipe inference
 * (MediaPipe thread) → [detections] SharedFlow → collector on Dispatchers.Default
 * runs the analyzer and folds the result into [workoutState]. The camera
 * pipeline never blocks: the flow buffer drops the oldest detection if analysis
 * ever falls behind.
 */
class WorkoutViewModel(
    application: Application,
    private val exerciseKey: ExerciseKey,
) : AndroidViewModel(application) {

    @Volatile
    private var analyzer: ExerciseAnalyzer? = null

    private val profileRepository = ProfileRepository(application)
    private val sessionRepository = SessionRepository(application)
    private val voice = VoiceCoach(application)

    private val _workoutState = MutableStateFlow(WorkoutState())
    val workoutState: StateFlow<WorkoutState> = _workoutState.asStateFlow()

    /** Latest raw detection, for the skeleton overlay. */
    private val _latestDetection = MutableStateFlow<PoseDetectionResult?>(null)
    val latestDetection: StateFlow<PoseDetectionResult?> = _latestDetection.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val detections = MutableSharedFlow<PoseDetectionResult>(
        extraBufferCapacity = 2,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val poseManager = PoseDetectionManager(
        context = application,
        onResult = { detections.tryEmit(it) },
        onError = { message -> _error.value = message },
    )

    private val sessionStartUptimeMs = SystemClock.uptimeMillis()
    private val sessionStartEpochMs = System.currentTimeMillis()
    private var lastActivityMs = SystemClock.uptimeMillis()
    private var restStartedMs = 0L
    private var restTriggerMs = 6_000L

    // Feedback is held on screen briefly instead of flickering per-frame.
    private var heldFeedback: List<FormFeedback> = emptyList()
    private var heldFeedbackAtMs = 0L

    // Session log: reps per completed set + how often each form issue occurred.
    private val completedSetReps = mutableListOf<Int>()
    private val formIssueTally = mutableMapOf<String, Int>()
    private val lastIssueCountedAtMs = mutableMapOf<String, Long>()

    init {
        viewModelScope.launch(Dispatchers.Default) {
            poseManager.setup()
        }
        viewModelScope.launch(Dispatchers.Default) {
            val resolved = resolveAnalyzer()
            if (resolved == null) {
                _error.value = "Exercise not found"
                return@launch
            }
            analyzer = resolved
            _workoutState.update { it.copy(exerciseName = resolved.displayName) }
            voice.sayReady(resolved.displayName)
        }
        viewModelScope.launch {
            profileRepository.profile.collect { profile ->
                restTriggerMs = profile.autoSetRestSeconds * 1_000L
                voice.enabled = profile.voiceCoachEnabled
                _workoutState.update { it.copy(targetReps = profile.targetRepsPerSet) }
            }
        }
        viewModelScope.launch(Dispatchers.Default) {
            detections.collect { detection ->
                _latestDetection.value = detection
                processDetection(detection)
            }
        }
    }

    private suspend fun resolveAnalyzer(): ExerciseAnalyzer? = when (exerciseKey) {
        is ExerciseKey.Builtin -> ExerciseAnalyzers.create(exerciseKey.type)
        is ExerciseKey.Custom -> {
            AppDatabase.get(getApplication<Application>()).customExerciseDao()
                .getById(exerciseKey.id)
                ?.let { entity ->
                    runCatching {
                        CustomExerciseAnalyzer(
                            Gson().fromJson(entity.templateJson, ExerciseTemplate::class.java),
                        )
                    }.getOrNull()
                }
        }
    }

    /** Called from the CameraX analysis executor for every frame. */
    fun onFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        poseManager.detect(imageProxy, isFrontCamera)
    }

    private fun processDetection(detection: PoseDetectionResult) {
        val currentAnalyzer = analyzer ?: return
        val nowMs = detection.timestampMs
        val analysis = detection.pose?.let { currentAnalyzer.analyze(it) }

        _workoutState.update { state ->
            var repCount = state.repCount
            var totalReps = state.totalReps
            var setCount = state.setCount
            var isResting = state.isResting

            if (analysis != null) {
                if (analysis.repCompleted) {
                    repCount++
                    totalReps++
                    voice.sayRepCount(repCount)
                }
                if (analysis.repCompleted || analysis.phase != RepPhase.IDLE) {
                    lastActivityMs = nowMs
                    isResting = false
                }
            }

            // Auto set detection: reps done, then stillness for the rest window.
            if (repCount > 0 && nowMs - lastActivityMs >= restTriggerMs) {
                setCount++
                completedSetReps += repCount
                voice.saySetComplete(setCount, repCount)
                repCount = 0
                isResting = true
                restStartedMs = nowMs
                currentAnalyzer.reset()
            }

            val frameFeedback = analysis?.feedback.orEmpty()
            if (frameFeedback.isNotEmpty()) {
                heldFeedback = frameFeedback
                heldFeedbackAtMs = nowMs
                tallyAndSpeak(frameFeedback, nowMs)
            } else if (nowMs - heldFeedbackAtMs > FEEDBACK_HOLD_MS) {
                heldFeedback = emptyList()
            }

            state.copy(
                repCount = repCount,
                totalReps = totalReps,
                setCount = setCount,
                isResting = isResting,
                restSeconds = if (isResting) ((nowMs - restStartedMs) / 1_000L).toInt() else 0,
                repPhase = analysis?.phase ?: RepPhase.IDLE,
                feedback = heldFeedback,
                primaryAngleDeg = analysis?.primaryAngleDeg,
            )
        }
    }

    private fun tallyAndSpeak(feedback: List<FormFeedback>, nowMs: Long) {
        feedback.forEach { fb ->
            val lastCounted = lastIssueCountedAtMs[fb.message] ?: 0L
            if (nowMs - lastCounted > ISSUE_TALLY_GAP_MS) {
                lastIssueCountedAtMs[fb.message] = nowMs
                if (fb.severity != FormFeedback.Severity.INFO) {
                    formIssueTally.merge(fb.message, 1, Int::plus)
                }
            }
            if (fb.severity == FormFeedback.Severity.CRITICAL) {
                voice.sayCorrection(fb.message)
            }
        }
    }

    /** Manual "Next set" button: logs the current reps as a completed set. */
    fun completeSet() {
        _workoutState.update { state ->
            if (state.repCount == 0) {
                state
            } else {
                completedSetReps += state.repCount
                voice.saySetComplete(state.setCount + 1, state.repCount)
                restStartedMs = SystemClock.uptimeMillis()
                state.copy(
                    setCount = state.setCount + 1,
                    repCount = 0,
                    isResting = true,
                )
            }
        }
        analyzer?.reset()
    }

    fun buildSummary(): WorkoutSummary {
        val state = _workoutState.value
        val setReps = completedSetReps.toMutableList()
        if (state.repCount > 0) setReps += state.repCount
        return WorkoutSummary(
            exerciseName = state.exerciseName ?: "Workout",
            sets = setReps.size,
            totalReps = state.totalReps,
            durationMs = SystemClock.uptimeMillis() - sessionStartUptimeMs,
            setReps = setReps,
            formIssues = formIssueTally.toMap(),
        )
    }

    /** Persists the session; safe to navigate away immediately after. */
    fun saveAndFinish(summary: WorkoutSummary) {
        if (summary.totalReps > 0) {
            sessionRepository.save(summary, sessionStartEpochMs)
        }
        voice.sayWorkoutComplete(summary.sets, summary.totalReps)
    }

    override fun onCleared() {
        poseManager.close()
        voice.shutdown()
    }

    companion object {
        private const val FEEDBACK_HOLD_MS = 2_500L
        private const val ISSUE_TALLY_GAP_MS = 4_000L

        fun factory(exerciseKey: ExerciseKey): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val application =
                    checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                WorkoutViewModel(application, exerciseKey)
            }
        }
    }
}
