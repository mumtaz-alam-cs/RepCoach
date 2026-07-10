package com.fablebuild.repcoach.ui.record

import android.app.Application
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fablebuild.repcoach.data.db.AppDatabase
import com.fablebuild.repcoach.data.db.CustomExerciseEntity
import com.fablebuild.repcoach.domain.custom.AngleFrame
import com.fablebuild.repcoach.domain.custom.BuiltTemplate
import com.fablebuild.repcoach.domain.custom.TemplateBuilder
import com.fablebuild.repcoach.pose.PoseDetectionManager
import com.fablebuild.repcoach.pose.PoseDetectionResult
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Flow of the "teach RepCoach a new exercise" screen. */
sealed interface RecordUiState {
    data object Idle : RecordUiState
    data class Countdown(val secondsLeft: Int) : RecordUiState
    data class Recording(val elapsedSeconds: Int) : RecordUiState
    data class Review(val built: BuiltTemplate) : RecordUiState
    data class Failed(val message: String) : RecordUiState
    data object Saved : RecordUiState
}

/**
 * Records the user demonstrating 3+ reps of a new movement, learns a template
 * from the pose stream ([TemplateBuilder]), and saves it as a custom exercise.
 */
class RecordViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<RecordUiState>(RecordUiState.Idle)
    val uiState: StateFlow<RecordUiState> = _uiState.asStateFlow()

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

    @Volatile
    private var isCapturing = false
    private var captureStartMs = 0L
    private val frames = mutableListOf<AngleFrame>()

    init {
        viewModelScope.launch(Dispatchers.Default) { poseManager.setup() }
        viewModelScope.launch(Dispatchers.Default) {
            detections.collect { detection ->
                _latestDetection.value = detection
                if (isCapturing) {
                    detection.pose?.let { pose ->
                        synchronized(frames) { frames += TemplateBuilder.sampleFrame(pose) }
                    }
                    val elapsed = SystemClock.uptimeMillis() - captureStartMs
                    _uiState.value = RecordUiState.Recording((elapsed / 1000).toInt())
                    if (elapsed >= MAX_CAPTURE_MS) stopRecording()
                }
            }
        }
    }

    fun onFrame(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        poseManager.detect(imageProxy, isFrontCamera)
    }

    fun startRecording() {
        if (_uiState.value is RecordUiState.Countdown || isCapturing) return
        viewModelScope.launch {
            for (second in COUNTDOWN_SECONDS downTo 1) {
                _uiState.value = RecordUiState.Countdown(second)
                delay(1_000)
            }
            synchronized(frames) { frames.clear() }
            captureStartMs = SystemClock.uptimeMillis()
            isCapturing = true
            _uiState.value = RecordUiState.Recording(0)
        }
    }

    fun stopRecording() {
        if (!isCapturing) return
        isCapturing = false
        val captured = synchronized(frames) { frames.toList() }
        val result = TemplateBuilder.build(name = "Custom exercise", frames = captured)
        _uiState.value = result.fold(
            onSuccess = { RecordUiState.Review(it) },
            onFailure = { RecordUiState.Failed(it.message ?: "Couldn't learn the movement") },
        )
    }

    fun retry() {
        isCapturing = false
        synchronized(frames) { frames.clear() }
        _uiState.value = RecordUiState.Idle
    }

    fun save(name: String, built: BuiltTemplate) {
        val finalName = name.trim().ifEmpty { "My exercise" }
        viewModelScope.launch(Dispatchers.IO) {
            AppDatabase.get(getApplication<Application>()).customExerciseDao().insert(
                CustomExerciseEntity(
                    name = finalName,
                    createdAtEpochMs = System.currentTimeMillis(),
                    templateJson = Gson().toJson(built.template.copy(name = finalName)),
                ),
            )
            _uiState.value = RecordUiState.Saved
        }
    }

    override fun onCleared() {
        poseManager.close()
    }

    private companion object {
        const val COUNTDOWN_SECONDS = 3
        const val MAX_CAPTURE_MS = 25_000L
    }
}
