# Native bindings and reflection used by the pinned production inference runtimes.
-keep class ai.onnxruntime.** { *; }
-keep class org.tensorflow.lite.** { *; }
-keep class com.google.mediapipe.** { *; }
# Retain names used by the packaged FishScan ownership audit.
-keep class com.yujian.ai.ui.recognition.v3.FishScanRevealSceneKt { *; }
-keep class com.yujian.ai.ui.recognition.v3.FishScanRevealController { *; }
-keep class com.yujian.ai.ui.recognition.v3.FishScanV32ElementsKt { *; }
