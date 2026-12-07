# Work P0 V1.1 — Diagnostic Evidence Export & Live Bug #2 Closure Report

- **Work ID**: `YUJIAN_26KF_TRUE_RECOGNITION_TO_RESULT_END_TO_END_CLOSURE_P0_V1_1`
- **Status**: `CODE_CLOSURE_PASS_APK_READY_FOR_DEVICE_TEST`

## 1. Live Bug #2 Root Cause (`EVENT_SEQUENCE_NOT_INCREASING:39`)

- **Reported Failure on Device**: Tapping `"导出本次识鱼诊断包"` failed with:
  `诊断包状态: FAILED · 导出失败 · EVENT_SEQUENCE_NOT_INCREASING:39`
- **Exact Root Cause**:
  - In `RecognitionEvidenceEventSink.kt`, `enqueue()` previously allocated `val sequence = ++nextSequence` and serialized the JSONL line **before** placing events into two separate priority queues (`criticalQueue` and `sampleQueue`).
  - `drain()` always drained `criticalQueue` ahead of `sampleQueue` into the **same** file `logs/recognition_events.jsonl`.
  - Whenever a `CRITICAL` event (e.g., sequence `39`) arrived while a `SAMPLE` heartbeat (e.g., sequence `38`) was queued, `drain()` wrote line `39` before line `38` into `recognition_events.jsonl`.
  - On export, `RecognitionEvidenceArchiveVerifier.kt:82` validated that `sequence` is strictly increasing across every line of `logs/recognition_events.jsonl`, throwing `EVENT_SEQUENCE_NOT_INCREASING:39`.

## 2. Production Fix Applied

- **File**: `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/diagnostics/RecognitionEvidenceEventSink.kt`
- **Change**:
  - Preserved enqueue-time `timestampMs = clockMs()` on each `Queued` entry so event timestamps remain exact.
  - Stored an encoding closure `(sequence: Long, timestampMs: Long) -> String` instead of pre-baking `sequence` in `enqueue()`.
  - Assigned `val sequence = ++writtenSequence` strictly inside `drain()` under `synchronized(logFileLock)` immediately before encoding and appending each line to disk.
  - Kept `criticalQueue` priority scheduling intact while guaranteeing strictly monotonically increasing `sequence` numbers in every JSONL file.

## 3. Automated Test Verification

- **Regression Test**: `RecognitionFullFlowOrchestrationIntegrationTest.t28_and_liveBug02_evidenceSinkInterleavedPrioritiesAndZipIntegrityVerifyCleanly` (**PASS**)
  - Enqueues 60 `SAMPLE` heartbeats interleaved with 20 `CRITICAL` gate diagnostic events (80 total) into `logs/recognition_events.jsonl`.
  - Flushes sink, snapshots logs via `snapshotLogsTo(...)`, and verifies all 80 JSONL lines have strictly increasing `sequence` (`1..80`).
  - Writes `session/session_summary.json` (with `FIRST_FAILURE`), `frames/26kf_checkpoint_index.json` (KF00–KF25), and tests `RecognitionEvidenceZipExporter.writeEvidenceAvailability(...)` (`NOT_RUN` / `UNAVAILABLE` honest declarations with zero empty placeholder files).
  - Packages & verifies ZIP via `RecognitionEvidenceZipExporter.packageSnapshotAndVerify(...)`, confirming non-empty ZIP, 64-hex SHA-256, valid `manifest.json`, and valid CRCs on all entries.
- **Additional Historical Diagnostics Tests**: All existing diagnostics & archive verifier tests in `:recognition-ui` passed with 0 regressions (254/254 PASS).

## 4. Real-Device Acceptance Check Still Required

- On physical Android device with `app-debug.apk`, execute a live recognition attempt and tap `"导出本次识鱼诊断包"`; confirm export completes without `EVENT_SEQUENCE_NOT_INCREASING` and the exported ZIP opens with valid `manifest.json`, `logs/recognition_events.jsonl`, and `session/session_summary.json`.
