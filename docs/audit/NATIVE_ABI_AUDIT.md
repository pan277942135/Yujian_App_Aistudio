# Native and ABI audit

Acceptance builds use `-PyujianAcceptanceAbi=arm64-v8a` at Gradle configuration time. Other ABI builds remain available without that property. ONNX Runtime, TensorFlow Lite and MediaPipe remain required by production inference. CameraX video remains required by fish-memory capture. Material icons are used by the UI and are retained pending an actual dependency/size comparison.

Release enables R8 and resource shrinking. QA release signing is opt-in through `yujianQaReleaseSigning`; normal release signing is unaffected. The APK gate checks the packaged ABI and model hashes. Native size and actual dependency resolution must be read from exact-head CI output before closure.
