# D01 System Architecture Audit

Baseline: Main commit 365b282388b9794bbd2ef1369b0ba7151286c2bf. Branch main. Admission PASS.
Scope: production recognition path, supporting store, gate, result, and evidence modules. App-wide unrelated product background jobs were not exhaustively enumerated.

| Layer | Status | Main finding |
|---|---|---|
| L1 App lifecycle/navigation | PARTIAL | Attempt/session identity and navigation transaction exist; device recreation not run |
| L2 Recognition orchestration | FAIL | Result frame wait and 250ms retry loops are unbounded; callbacks can be retried per frame |
| L3 Model/native runtime | FAIL | SlimSAM recovery API is unreachable in production; closed TFLite generation is never replaced |
| L4 Data ownership | PARTIAL | Identity checks/immutable result path exist; runtime contamination not device-verified |
| L5 Stage/Gate | PARTIAL | Separate clocks and tracker/controller authorization exist; full runtime gate chain not executed |
| L6 Result/handoff | FAIL | UI liveness depends on frame and loops; P* timer may not be scheduled until dispatch |
| L7 Evidence/runtime | PARTIAL | bounded evidence export and native lifecycle exist; no current device evidence |

Main call path:
IdentifyScreen → RecognitionImageStore.normalize → YujianApp.handleIdentifyImageReady → RecognizingScreen → FishRecognitionPipeline (FishDetectorEngine → FishRecognitionEngine) and SlimSamRuntimeManager/FishSubjectAttemptRunner → mask/geometry/path callbacks → RecognitionGateDeadlineTracker/RecognitionSceneAnimationController → RecognitionRevealSessionStore → YujianApp navigation → RecognitionResultScreen → RecognitionSessionEvidenceRecorder/ZIP exporter.

No model, tensor schema, threshold, gate policy, stage clock, or visual duration change is indicated.
