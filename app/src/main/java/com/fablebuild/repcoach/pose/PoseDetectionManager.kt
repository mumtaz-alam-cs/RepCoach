package com.fablebuild.repcoach.pose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import com.fablebuild.repcoach.domain.model.BodyPose
import com.fablebuild.repcoach.domain.model.Landmark
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult

/**
 * One detection delivered to the UI/analysis layer.
 *
 * @param pose null when no person was found in the frame
 * @param imageWidth/imageHeight dimensions of the (rotated, mirrored) image the
 *        normalized landmarks refer to — the overlay needs them to map into view space
 */
data class PoseDetectionResult(
    val pose: BodyPose?,
    val imageWidth: Int,
    val imageHeight: Int,
    val timestampMs: Long,
)

/**
 * Wraps MediaPipe's PoseLandmarker in LIVE_STREAM mode. Fully on-device:
 * the model is loaded from APK assets and no frame ever leaves the process.
 *
 * Threading: [detect] runs on the CameraX analysis executor (converts the frame
 * and hands it off), inference runs on MediaPipe's own thread, and [onResult]
 * fires on MediaPipe's callback thread — consumers must hop to their own
 * dispatcher (the ViewModel routes results into a Flow collected on
 * Dispatchers.Default).
 */
class PoseDetectionManager(
    private val context: Context,
    private val onResult: (PoseDetectionResult) -> Unit,
    private val onError: (String) -> Unit,
) {
    @Volatile
    private var poseLandmarker: PoseLandmarker? = null

    @Volatile
    private var isClosed = false

    /** Heavyweight (loads the model); call from a background dispatcher. */
    fun setup() {
        try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(MODEL_ASSET)
                // CPU works on every device; swap to Delegate.GPU for extra headroom.
                .setDelegate(Delegate.CPU)
                .build()

            val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumPoses(1)
                .setMinPoseDetectionConfidence(0.5f)
                .setMinPosePresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .setResultListener(::handleResult)
                .setErrorListener { e -> onError(e.message ?: "Pose detection error") }
                .build()

            poseLandmarker = PoseLandmarker.createFromOptions(context, options)
        } catch (e: Exception) {
            onError("Couldn't load pose model '$MODEL_ASSET': ${e.message}")
        }
    }

    /**
     * Converts a CameraX frame and queues it for async inference. Requires the
     * ImageAnalysis use case to output RGBA_8888. Always closes [imageProxy].
     *
     * The frame is rotated upright and, for the front camera, mirrored *before*
     * detection — so landmarks arrive in the same orientation the (mirrored)
     * preview shows, and the overlay needs no further flipping.
     */
    fun detect(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        val landmarker = poseLandmarker
        if (landmarker == null || isClosed) {
            imageProxy.close()
            return
        }

        val frameTimeMs = SystemClock.uptimeMillis()
        val upright = imageProxy.use { proxy ->
            val buffer = Bitmap.createBitmap(proxy.width, proxy.height, Bitmap.Config.ARGB_8888)
            buffer.copyPixelsFromBuffer(proxy.planes[0].buffer)

            val matrix = Matrix().apply {
                postRotate(proxy.imageInfo.rotationDegrees.toFloat())
                if (isFrontCamera) {
                    postScale(-1f, 1f, proxy.width / 2f, proxy.height / 2f)
                }
            }
            Bitmap.createBitmap(buffer, 0, 0, proxy.width, proxy.height, matrix, true)
        }

        landmarker.detectAsync(BitmapImageBuilder(upright).build(), frameTimeMs)
    }

    private fun handleResult(result: PoseLandmarkerResult, input: MPImage) {
        val landmarks = result.landmarks().firstOrNull()?.map { lm ->
            Landmark(
                x = lm.x(),
                y = lm.y(),
                z = lm.z(),
                visibility = lm.visibility().orElse(1f),
            )
        }
        onResult(
            PoseDetectionResult(
                pose = landmarks?.let { BodyPose(it, result.timestampMs()) },
                imageWidth = input.width,
                imageHeight = input.height,
                timestampMs = result.timestampMs(),
            ),
        )
    }

    fun close() {
        isClosed = true
        poseLandmarker?.close()
        poseLandmarker = null
    }

    private companion object {
        const val MODEL_ASSET = "pose_landmarker_lite.task"
    }
}
