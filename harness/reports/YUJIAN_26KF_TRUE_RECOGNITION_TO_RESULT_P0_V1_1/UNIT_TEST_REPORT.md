# Work P0 V1.1 — JVM Unit & Integration Test Report

- **Work ID**: `YUJIAN_26KF_TRUE_RECOGNITION_TO_RESULT_END_TO_END_CLOSURE_P0_V1_1`
- **Status**: `CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`
- **Command Executed**:
  ```bash
  gradle :recognition-domain:test :recognition-runtime:test :application-core:testDebugUnitTest \
    :waterlight-renderer:testDebugUnitTest :recognition-ui:testDebugUnitTest \
    :recognition-result-components:testDebugUnitTest :recognition-result-ui:testDebugUnitTest \
    :app:testDebugUnitTest --console=plain
  ```
- **Outcome**: `BUILD SUCCESSFUL` — **709 tests run, 709 passed, 0 failed, 0 errors, 0 skipped**.
- **Historical Tests Policy**: Zero historical tests deleted, weakened, or skipped.

## 1. Per-Module JUnit XML Results

| Module | Test Classes | Tests | Failures | Errors | Skipped | Status |
| :--- | ---: | ---: | ---: | ---: | ---: | :--- |
| `:recognition-domain` | 5 | 10 | 0 | 0 | 0 | PASS |
| `:recognition-runtime` | 19 | 110 | 0 | 0 | 0 | PASS |
| `:application-core` | 29 | 123 | 0 | 0 | 0 | PASS |
| `:waterlight-renderer` | 11 | 64 | 0 | 0 | 0 | PASS |
| `:recognition-ui` | 41 | 256 | 0 | 0 | 0 | PASS |
| `:recognition-result-components` | 0 | 0 | 0 | 0 | 0 | PASS (no unit test sources) |
| `:recognition-result-ui` | 1 | 20 | 0 | 0 | 0 | PASS |
| `:app` | 23 | 126 | 0 | 0 | 0 | PASS |
| **TOTAL** | **129** | **709** | **0** | **0** | **0** | **PASS** |

## 2. New P0 V1.1 & Live-Bug Regression Suites Added

1. `com.yujian.ai.recognition.domain.RecognitionStaticResultSnapshotTest` (`:recognition-domain`, 2 tests, PASS)
   - Validates `RecognitionOutcome.STATIC_RESULT` immutable snapshot creation, content-hash stability, and fail-closed rejection when forged `pStarGeometry` / `fishPathSnapshotRef` are attached.
2. `com.yujian.ai.ai.RecognitionParallelModelBarrierTest` (`:application-core`, 3 tests, PASS)
   - `t07_classifierAndVisionEncoderExecuteInParallelAfterDetectorCompletes` (`CyclicBarrier` overlap proof via `SlimSamEmbeddingSingleFlight`)
   - `t08_maskDecoderWaitsForValidPhotoEmbeddingPromptAndSessionReadiness`
   - `t20_chineseSpeciesNameComesFromFrozenClassifierClassMap` (validates real `assets/class_map.json` `common_name_zh` entries)
3. `com.yujian.ai.ui.waterlight.core.RecognitionP0ClosureUnitTest` (`:recognition-runtime`, 9 tests, PASS)
   - Covers `T01–T06`, `T09–T19`, `T22`, `T24–T27`, plus:
   - `liveBug01_earlyRevealDecisionAndPixelCopyTimeoutDoNotStallOrbReleaseOrBlockFishContour`: reproduces exact live-device stall (`REVEAL_DECISION` arriving early in `ORB_RELEASE` + observational `PIXELCOPY_CAPTURE` timeout + duplicate `RELEASE` ticks) and verifies `RELEASE_RENDER` commits cleanly without `EVENT_SEQUENCE_MISMATCH` or `GATE_EVENT_ORDER_INVALID`, advancing `ORB_RELEASE -> PERIMETER_ARRIVAL`.
4. `com.yujian.ai.ui.recognition.RecognitionFullFlowOrchestrationIntegrationTest` (`:recognition-ui`, 18 tests, PASS)
   - Full happy path (`PHOTO_STABLE -> ORB_WAKE -> ... -> CONTOUR_A..C -> FISH_GOLD_PEAK (1000ms) -> ORB_RETURN -> ResultSnapshot -> SPECIES_NAME_REVEAL -> RESIDUE_SETTLE -> RESULT_SCENE_STABLE`), `STATIC_RESULT` path, 14 negative injection cases (`negative01..negative12`, plus `negative04b` & `negative04c` for `LIVE-BUG-03`), 5-round Attempt isolation lifecycle, and:
   - `negative04b_fishPathPrepareWaitingForInputsThenInputsArriveThenCoordinatorCommitSucceeds`: reproduces exact `LIVE-BUG-03` (`PATH_BIND_PREPARE_OR_COMMIT_REJECTED`) race where `prepareFishPathSnapshot` arrives before `updateProcessingPhoto` publishes P* fields, verifying two-phase staging stays `PREPARED` (never prematurely promoted to `BOUND` without a commit receipt) and subsequent coordinator commit succeeds cleanly on both controller and store.
   - `negative04c_preBoundFishPathWithoutReceiptStillCommitsFailClosed`: verifies defensive re-validation + receipt stamping when a path was pre-bound via one-phase `updateFishPathSnapshot`.
   - `t28_and_liveBug02_evidenceSinkInterleavedPrioritiesAndZipIntegrityVerifyCleanly`: reproduces interleaved `SAMPLE` + `CRITICAL` bursts in `RecognitionEvidenceEventSink` and verifies strictly increasing `sequence` in `logs/recognition_events.jsonl` plus full `RecognitionEvidenceZipExporter.packageSnapshotAndVerify` integrity.

## 3. Verification Boundary

- All 709 tests ran in local JVM without Android emulator, ADB, or real-device GPU/PixelCopy.
- Real-device ONNX/TFLite latency, EGL14/Shader frame presentation, and physical display verification remain pending real-device acceptance testing with `app-debug.apk`.
