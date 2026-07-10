# RepCoach

Offline, privacy-first Android workout tracker. Points the phone camera at you,
runs **MediaPipe Pose Landmarker fully on-device**, counts reps/sets, coaches
your form in real time (on screen, by haptics, and by voice), logs every
workout, and can even **learn new exercises from a video you record of
yourself**. No network calls — nothing ever leaves the phone.

**Stack:** Kotlin · Jetpack Compose · CameraX · MediaPipe Tasks Vision · Room ·
DataStore · MVVM · Coroutines/StateFlow

## Features

- **11 built-in exercises** — push-ups, pull-ups, chin-ups, bicep curls,
  deadlifts, squats, lunges, overhead press, lateral raises, sit-ups,
  jumping jacks — each with exercise-specific form checks (chin-over-bar gate,
  rounding-back detection, elbow drift, hip sag, torso fold, …)
- **Teach a new exercise**: record 3+ good reps; the app finds the joint that
  drives the movement, derives counting thresholds from your own range of
  motion, and learns a form envelope from your recording
- **Accuracy engine** (`HysteresisRepCounter`): dual-threshold hysteresis +
  EMA smoothing + minimum-rep-duration glitch rejection + per-user
  range-of-motion adaptation + stuck-threshold recovery
- **Voice coach** (offline, device TTS): counts reps aloud, calls out form
  breaks, announces sets
- **Profile**: name, per-set rep goal (progress ring), auto-set rest window,
  voice toggle
- **Workout log + insights**: every session saved locally (sets, reps,
  duration, form issues); history screen shows weekly totals and a
  "work on this" insight with curated coaching suggestions
- **Interactive workout HUD**: skeleton overlay (red on form break), progress
  ring, animated rep counter, live rest timer, phase + angle readout

## Building

1. Open in **Android Studio** (or use the command line below). Gradle 8.9 via
   the checked-in wrapper; JDK 17 required.
2. `gradlew.bat :app:testDebugUnitTest` — 46 JVM unit tests
3. `gradlew.bat :app:assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`
4. `adb install -r app/build/outputs/apk/debug/app-debug.apk`

The pose model (`app/src/main/assets/pose_landmarker_lite.task`, ~5.8 MB) ships
inside the APK (`noCompress` so MediaPipe can memory-map it). Refresh with:

```
curl -L -o app/src/main/assets/pose_landmarker_lite.task ^
  https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/latest/pose_landmarker_lite.task
```

## Architecture

```
domain/                              pure Kotlin, no Android/MediaPipe imports → unit-testable
├── model/                           Landmark, BodyPose (33-pt), WorkoutState, WorkoutSummary,
│                                    ExerciseKey (builtin | custom), FormFeedback
├── analyzer/
│   ├── ExerciseAnalyzer.kt          interface: BodyPose in → AnalysisResult out
│   ├── HysteresisRepCounter.kt      shared rep machine + all accuracy mechanisms
│   ├── AngleMath / EmaSmoother / BodySide
│   └── 10 concrete analyzers        (inverted-cycle movements feed 180°−angle)
└── custom/
    ├── ExerciseTemplate.kt          learned movement: primary joint, thresholds, form envelope
    ├── TemplateBuilder.kt           recording → template (variance → primary joint;
    │                                percentiles → thresholds; bottom-of-rep → envelope)
    └── CustomExerciseAnalyzer.kt    runs a template like any built-in exercise
data/
├── db/AppDatabase.kt                Room: workout_sessions + custom_exercises
├── ProfileRepository.kt             DataStore preferences
├── SessionRepository.kt             save/decode sessions (JSON via Gson)
└── InsightEngine.kt                 rule-based coaching suggestions per form issue
pose/PoseDetectionManager.kt         MediaPipe LIVE_STREAM; mirrors front camera pre-inference
voice/VoiceCoach.kt                  offline TTS: rep counts, corrections, set/workout calls
ui/
├── navigation/AppNavHost.kt         home · workout/{key} · record · history · profile
├── select/  (home + custom list)    workout/ (HUD, ring, rest card, summary+suggestions)
├── record/  (teach-an-exercise)     history/ (weekly stats, insight, session cards)
└── profile/ + common/CameraPermissionGate
```

**Data flow:** CameraX `ImageAnalysis` → rotate/mirror → `PoseLandmarker.detectAsync`
→ `SharedFlow` → analyzer on `Dispatchers.Default` → `StateFlow<WorkoutState>` →
Compose HUD / overlay / voice. Preview never blocks on inference (KEEP_ONLY_LATEST).

### Why no LLM?

Rep counting is a 30 fps real-time signal-processing problem — an on-device LLM
is orders of magnitude too slow and adds hundreds of MB for no accuracy gain.
Accuracy comes from calibration (adaptive thresholds) and robustness mechanisms
instead. Coaching text is curated (InsightEngine) because the issue space is
small and reliability beats generated prose. The voice coach uses Android's
built-in offline TTS. If free-form Q&A coaching is ever wanted, MediaPipe's LLM
Inference API (e.g. Gemma) can slot into the same offline architecture.
