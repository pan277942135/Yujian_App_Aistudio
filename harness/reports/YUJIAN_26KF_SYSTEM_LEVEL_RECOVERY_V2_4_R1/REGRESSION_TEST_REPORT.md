# D10 Regression Test Report

## Exact source

All results below are from product source commit 44bfec941a08003fa005b45457c442172a08112f. The generated build-scoped model snapshot used for APK packaging identified this source SHA; the tracked snapshot file was restored after packaging.

## JVM unit tests

| Module | XML suites | Tests | Passed | Failed | Errors | Skipped |
|---|---:|---:|---:|---:|---:|---:|
| recognition-domain | 4 | 8 | 8 | 0 | 0 | 0 |
| recognition-runtime | 18 | 101 | 101 | 0 | 0 | 0 |
| application-core | 28 | 120 | 120 | 0 | 0 | 0 |
| waterlight-renderer | 11 | 64 | 64 | 0 | 0 | 0 |
| recognition-ui | 40 | 238 | 238 | 0 | 0 | 0 |
| recognition-result-components | 0 | 0 | 0 | 0 | 0 | 0 |
| recognition-result-ui | 1 | 20 | 20 | 0 | 0 | 0 |
| app | 23 | 126 | 126 | 0 | 0 | 0 |
| **Total** | **125** | **677** | **677** | **0** | **0** | **0** |

recognition-result-components has no JVM test sources in this checkout. Module reports were counted from the Gradle JUnit XML outputs; duplicate XML files in a module were aggregated by their test counts, not treated as separate test cases. The raw exact-H1 Gradle output is retained as EXACT_H1_GRADLE_BUILD.log.

## Build and static verification

- All eight source modules' applicable JVM test tasks: PASS.
- Debug APK assemble: PASS.
- AndroidTest APK compilation: PASS for application-core, waterlight-renderer, recognition-ui, and app.
- app debug lint: PASS.
- app Release Kotlin compilation: PASS.
- Android module boundary graph: PASS (acyclic; 8 boundaries; 670 production types).
- Packaged production recognition assets and model contract: PASS.
- CLASSIFIER_REAL_TFLITE_TENSOR_BINDING_GATE: PASS against the APK's packaged fish_classifier.tflite.
- Classifier model identity/schema: 15 classes, FLOAT32 input [1,3,224,224], output [1,15], model SHA256 29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18.
- Packaged capture/presentation assets, launcher icon, and Orb runtime asset verifiers: PASS.
- Existing Python contract/harness suites recorded in the execution log passed; these are static/harness checks, not production device runtime.

## Runtime evidence boundary

No connected device was present; adb devices returned no devices, the Android Emulator executable and API36 system image were absent, and no HUAWEI CMS-AL20 was connected. AndroidTest was compiled but not executed. AUTO recognition, actual SlimSAM Encoder/Decoder inference, Mask, FishPath, Gate sequence, Result 13.5, GPU pixels, five-cycle stability, memory profile, and runtime Evidence ZIP are NOT_RUN. Emulator harness checks do not establish device behavior.
