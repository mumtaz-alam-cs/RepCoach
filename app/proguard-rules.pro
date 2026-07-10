# MediaPipe uses JNI and reflection; keep its classes if minification is enabled later.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
