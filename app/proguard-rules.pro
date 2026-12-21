# Native inference entry points and reflection used by the production runtimes.
-keep class ai.onnxruntime.** { *; }
-keep class org.tensorflow.lite.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class com.google.mediapipe.** {
    native <methods>;
}
-keep class com.google.mediapipe.tasks.vision.interactivesegmenter.** { *; }
# MediaPipe tasks-vision 1.3.0 contains optional ImageEmbedder LiteRT-LM and
# graph profiling/template APIs. YuJian uses InteractiveSegmenter, not these APIs.
# The missing optional types are reported by R8 on the QA Release build.
-dontwarn com.google.ai.edge.litertlm.Backend
-dontwarn com.google.ai.edge.litertlm.Backend$**
-dontwarn com.google.ai.edge.litertlm.EmbeddingEngine
-dontwarn com.google.ai.edge.litertlm.EmbeddingEngineConfig
-dontwarn com.google.ai.edge.litertlm.EmbeddingOptions
-dontwarn com.google.ai.edge.litertlm.EmbeddingResponse
-dontwarn com.google.ai.edge.litertlm.InputData$**
-dontwarn com.google.mediapipe.proto.CalculatorProfileProto$CalculatorProfile
-dontwarn com.google.mediapipe.proto.GraphTemplateProto$CalculatorGraphTemplate
# Retain names used by the packaged FishScan ownership audit.
-keep class com.yujian.ai.ui.recognition.v3.FishScanRevealSceneKt { *; }
-keep class com.yujian.ai.ui.recognition.v3.FishScanRevealController { *; }
-keep class com.yujian.ai.ui.recognition.v3.FishScanV32ElementsKt { *; }
