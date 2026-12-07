# P0 Cross-Layer Call Graph & End-to-End Business Flow Audit

- **Task ID:** `YUJIAN_26KF_TRUE_RECOGNITION_TO_RESULT_END_TO_END_CLOSURE_P0_V1_1`
- **Known Main Baseline SHA:** `385ffea33b77cbb40946d76cf3277da695b20ce4` (V2.4 R1 product commit: `44bfec941a08003fa005b45457c442172a08112f`)
- **Audit Scope:** Production source code across all 8 modules (`:recognition-domain`, `:recognition-runtime`, `:waterlight-renderer`, `:application-core`, `:recognition-ui`, `:recognition-result-components`, `:recognition-result-ui`, `:app`) covering both Work P0 V1.1 (`PHOTO → RESULT_SCENE_STABLE`) and the complete 27-node business lifecycle (`A 拍照/选图 → AA Evidence 记录`).

## 1. End-to-End Production Call Graph (`A → AA`)

```text
[A] IdentifyScreen (camera capture / gallery pick)
 └─▶ RecognitionImageStore.normalize(...)
      ├─ Canonical EXIF orientation + ARGB_8888 sRGB normalization
      ├─ sourceBytesSha256 (raw file) vs canonicalPixelSha256 (in-memory pixels)
      └─ PhotoIdentity (photoId, sourceBytesSha256, canonicalPixelSha256, width, height, sourceOrientation, normalizationVersion=1, photoContentVersion=1)
 └─▶ [B/C] YujianApp.handleIdentifyImageReady(selected)
      ├─ subjectAttemptRunner.cancel()
      ├─ recognitionSessionId = UUID, activeRecognitionAttemptId = UUID
      ├─ recognitionDiagnostics.begin(sessionId, attemptId, selected)
      ├─ recognitionEvidenceRecorder.beginAttempt(RecognitionEvidenceIdentity)
      ├─ revealSessionStore.beginAttempt(sessionId, attemptId, selected, createdTimestampUptimeMs)
      ├─ diagnosticPlaybackController.beginNewSession(RecognitionSceneIdentity, debugBuild, nowMs)
      └─ nav.navigate("recognizing")

[RecognizingScreen] (Single SceneClock owner: diagnosticPlaybackController / SceneMotionCoordinator)
 ├─ Frame Commit: RecognitionPhotoCanvas onPlatformFramePresented / onPhotoFrameCommitted
 │   ├─ onPhotoFrameRequested() -> YujianApp.armRecognitionGate(PHOTO_FIRST_FRAME)
 │   ├─ controller.markPhotoFirstFrameCommitted(sceneIdentity, nowMs)
 │   │   └─ emits GateProducerEvent(PHOTO_FIRST_FRAME) -> YujianApp.acceptControllerGateProducerEvent -> RecognitionGateDeadlineTracker
 │   └─ onPhotoFrameCommitted() -> YujianApp.armRecognitionGate(PROCESSING_GEOMETRY)
 ├─ Geometry & Orb Anchor Measurement:
 │   ├─ onProcessingPhotoSnapshot(photo) -> YujianApp updates activeGateGeometryVersion & activeGateViewportIdentity
 │   ├─ controller.onPhotoTransformAvailable(...) -> emits GateProducerEvent(PROCESSING_GEOMETRY)
 │   └─ controller.onOrbAnchorAvailable(...) -> caches CachedOrbAnchor -> on ENTERED(ORB_WAKE):
 │       ├─ YujianApp arms ORB_ANCHOR
 │       └─ controller.submitCachedOrbAnchorReceipt(...) -> emits GateProducerEvent(ORB_ANCHOR)
 ├─ [D/E/F/G] FishRecognitionPipeline.recognize(selected, identity)
 │   ├─ FishDetectorEngine.detect(...) [ONNX: det_fish_yolox_tiny_v1.onnx]
 │   ├─ If no valid fish -> ProductionRecognitionResult(ready=false) -> YujianApp.deliverRecognitionAttempt(!ready)
 │   │   └─ Cancels subjectAttemptRunner & controller, commits CLASSIFICATION_FAILED snapshot, logs FIRST_FAILURE -> recognition_issue
 │   └─ If valid fish -> locks primary bbox + PhotoIdentity -> [H] Parallel branches:
 │       ├─ [I] FishRecognitionEngine.classify(...) [TFLite: fish_classifier.tflite]
 │       │   └─ YujianApp.recordClassifierResult -> revealSessionStore.recordClassifierResult(...)
 │       └─ [J->K] RecognitionSubjectAttemptRunner -> FishSubjectPreviewEngine -> SlimSamRuntimeManager
 │           ├─ [J] SlimSAM Vision Encoder [ONNX: slimsam_vision_encoder_qint8.onnx] (per-photo embedding)
 │           ├─ [K] SlimSAM Mask Decoder [ONNX: slimsam_mask_decoder_qint8.onnx] (waits on valid embedding + attempt prompt + decoder ready)
 │           ├─ [L] Mask validation & post-processing -> FishSubjectResult(READY/FAILED) + RecognitionSubjectGeometrySnapshot (maskSha256, maskVersion, closed contour)
 │           └─ onSubjectGeometry -> YujianApp arms MASK_CONTOUR_PSTAR -> revealSessionStore.updateSubject(...) -> controller.updateModelJoin(...) / controller.onMaskTerminal(...)
 ├─ [M/O/P] Reveal Decision & Dual-Endpoint FishPath Binding:
 │   ├─ RecognitionRevealDecisionGate.resolve(...) -> FULL_REVEAL (FISH_FOCUS_READY) | ORB_ONLY_READY | STATIC_RESULT | WAITING_* | RECOGNITION_FAILED
 │   ├─ WaterLightPathLedger builds real P* contact point & 3-segment Return Path from trusted Mask + photo transform
 │   ├─ controller.onFishContactPathAvailable(...) -> emits MASK_CONTOUR_PSTAR receipt
 │   └─ onFishPathSnapshot -> YujianApp orchestrates RecognitionPathBindingCommitCoordinator.commit(...)
 │       ├─ prepareController() + revealSessionStore.prepareFishPathSnapshot(key, pathSnapshot)
 │       ├─ commitController(receipt) + revealSessionStore.commitPreparedFishPathSnapshot(key, receipt)
 │       ├─ On failure: compensateController + abortPreparedController + abortStore
 │       └─ On success: satisfyRecognitionGate(PATH_BOUND)
 ├─ [R/T] 26KF Visual Stages (01..09 on RecognizingScreen):
 │   ├─ Stage 01 PHOTO_STABLE (0ms) -> Stage 02 ORB_WAKE (350ms) -> Stage 03 ORB_RELEASE (600ms) -> Stage 04 PERIMETER_ARRIVAL (125ms) -> Stage 05 PATH_TO_FISH (125ms)
 │   ├─ Stage 06 CONTOUR_A (450ms) -> Stage 07 CONTOUR_B (450ms) -> Stage 08 CONTOUR_C (450ms) [real ContourRenderReceipt per pass]
 │   └─ Stage 09 FISH_GOLD_PEAK (1000ms) [real FishGoldRenderReceipt + uninterrupted 1000ms identity stability window]
 ├─ [V] Atomic ResultSnapshot Commit & Navigation Handoff:
 │   ├─ YujianApp.completeRecognitionAttempt -> revealSessionStore.completeAttempt -> RecognitionSnapshotCommitter.commitOnce(...)
 │   ├─ Supports FULL_REVEAL, ORB_ONLY, STATIC_RESULT, CLASSIFICATION_FAILED
 │   ├─ Guarded by controller.resultVisualReady(nowMs) for animated reveals (Stages 06-09 never skipped)
 │   └─ revealSessionStore.requestResultNavigation(key) -> nav.navigate("result")
 ├─ [U/W/X] RecognitionResultScreen & RecognitionResultRevealCoordinator (Stages 10..13):
 │   ├─ markResultAttached(key)
 │   ├─ Result Host measures hero geometry -> controller.setResultGeometryState(READY) -> RESULT_HOST_GEOMETRY receipt
 │   ├─ Stage 10 ORB_RETURN (350ms): real Return Path render receipt + RETURN EnergyEvent
 │   ├─ Stage 11 ORB_TO_NAME (850ms): OrbCoreDissolveReceipt + GLYPH_PATH receipt
 │   ├─ Stage 12 GLYPH_REVEAL (800ms): real font GlyphPath render + 13.1 NAME_STABLE
 │   └─ Stage 13 RESIDUE_SETTLE (450ms): 13.2 PHOTO_SETTLE -> 13.3 RESULT_SCENE_HANDOFF (HANDOFF_ACK + SCENE_OWNER_TRANSFER) -> 13.4 RESULT_INFO_ARRIVAL -> 13.5 RESULT_SCENE_STABLE
 ├─ [Y] Catch Record Creation / Persistence (KF25):
 │   ├─ clientRecordId bound deterministically to committedPayload.snapshotId
 │   └─ GuestCatchRepository.saveCatch / CatchRepository.uploadImage + saveCatch -> recognitionEvidenceRecorder.recordSaveOutcome(...)
 └─ [Z/AA] Attempt Completion, Cleanup & Read-Only Evidence Export:
     ├─ Active attempt verified before session clear; ATTEMPT_COMPLETED / ATTEMPT_CANCELLED recorded
     ├─ Stale recognition_inputs/input_*.jpg pruned (excluding active image)
     └─ RecognitionEvidenceZipExporter (Temp -> Manifest -> SHA256 -> ZIP -> CRC -> Unzip & Content Verify -> Atomic Finalize)
```

## 2. Mandatory 12-Point Cross-Layer Audit Checklist

| # | Audit Question | Findings Before P0 V1.1 Fix | Remediation Applied in P0 V1.1 |
|---|---|---|---|
| 1 | Circular dependencies? | No compile-time cycles; runtime Gate DAG verified acyclic by `RecognitionGateDeadlinePolicyV1.validateDependencyGraph`. | Preserved; added unit check on full DAG. |
| 2 | Waiting for nonexistent Producer? | `STATIC_RESULT` / `reduceMotion` mounted `"result"` and unconditionally armed `HANDOFF_ACK` (1000ms), even though static reveals emit no 13.1–13.5 events. | Only arm animated reveal gates (`RESULT_HOST_GEOMETRY` at mount, `HANDOFF_ACK` upon `PHOTO_SETTLE`/handoff) when `eligibility != STATIC_RESULT`. |
| 3 | Event emitted before Consumer subscribed / Gate armed? | (a) `ORB_ANCHOR` measured before `ORB_WAKE` armed Gate, then replayed with older `visualNowMs`. (b) `RESULT_HOST_GEOMETRY` ready before `LaunchedEffect` armed Gate dropped receipt. | (a) Separate `measuredAtMonotonicMs` from acceptance timestamp using live monotonic clock after Gate arming. (b) Cache & replay `RESULT_HOST_GEOMETRY` via `resubmitResultHostGeometryIfReady(nowMs)`. |
| 4 | Gate satisfied but Stage not advancing? | `RecognizingScreen.kt:2322` called `onPhotoTransformAvailable` with `viewportIdentity = null`, wiping `orbAnchorReady` even after Gate satisfaction. | Preserve existing `activePhotoViewportIdentity` when `viewportIdentity == null` on same `geometryVersion`; pass explicit `viewportIdentity` from `RecognizingScreen`. |
| 5 | Stage advanced before downstream data ready? | `YujianApp.retryReadyRecognitionHandoff` could navigate to `"result"` before Controller reached Stage 10 `ORB_RETURN` (skipping Stages 06–09). | Gate `retryReadyRecognitionHandoff` with `saved.revealDecision == STATIC_RESULT || controller.resultVisualReady(handoffNowMs)`. |
| 6 | Compose recomposition duplicate trigger? | `currentSceneStage()` was called every frame and contained side effect L1501 (`if (subjectTerminal && !slimSamTerminal) onMaskTerminal(false, ...)`), poisoning valid SlimSAM masks. | Removed side effect from `currentSceneStage()`; introduced single-commit `RecognitionMaskTerminalState` machine. |
| 7 | Async callback out-of-order? | `FishPath` snapshot could arrive before `processingPhoto` or `subjectGeometry` settled (`WAITING_FOR_INPUTS`), causing `abortStore` to wipe `pendingFishPathSnapshot` and `YujianApp` to immediately fail `PATH_BOUND`. | Distinguish transient `WAITING_FOR_INPUTS` from true identity/mask/geometry mismatch; clear `preparedFishPathSnapshot` cleanly on abort without failing `PATH_BOUND` during transient wait. |
| 8 | Stale Attempt event contamination? | Save completion in `YujianApp` cleared session without verifying `activeRecognitionAttemptId == saveAttemptId`; `NO_FISH`/`onFailure` didn't cancel `subjectAttemptRunner`/`controller`. | Guard save completion with `saveAttemptId`; cancel `subjectAttemptRunner` & `controller` on all terminal failure paths; verify 5-round Attempt isolation in integration test. |
| 9 | Multiple state owners overwriting each other? | (a) `RecognitionPathBindingCommitCoordinator` aborted Store without clearing Controller's `preparedFishPathSnapshot`. (b) `RecognitionResultHandoffConsumer` did not roll back Controller if SessionStore rejected after Controller accepted. (c) `STATIC_RESULT` mapped to `ORB_ONLY` conflicted with `RecognitionResultSnapshot.isValid()`. | (a) Added `abortPreparedController` hook + `clearPreparedFishPathSnapshot()`. (b) Added `controller.rollbackResultHandoffEvent(event)` compensation in `RecognitionResultHandoffConsumer`. (c) Added `RecognitionOutcome.STATIC_RESULT` with contract-compliant validation. |
| 10 | Unbounded waits? | `HANDOFF_ACK` armed at Stage 10 entry timed out after 1000ms while Stages 10–13.2 naturally require >= 2300ms. Medium/Low confidence `STATIC_RESULT` rejected `commitOnce` and hung on `RecognizingScreen`. | Arm `HANDOFF_ACK` at Stage 13.2→13.3 transition; support `RecognitionOutcome.STATIC_RESULT` so Medium/Low commits atomically without waiting on SlimSAM. |
| 11 | UI state change without business Receipt? | 9+ controller receipt emitters used stale `lastNowMs` (session start time) instead of live monotonic time, causing `GATE_RECEIPT_INVALID`. Stage 09 lacked uninterrupted 1000ms identity stability window enforcement. | Inject monotonic clock (`monotonicClockMs`) and update `lastNowMs` on all stage/frame ticks; enforce 1000ms uninterrupted stability window (`fishStabilityStartedAtMs`/`CompletedAtMs`/`ResetCount`/`Signature`) in Stage 09. |
| 12 | Failure prevents Evidence export? | `NO_FISH` and `onFailure` did not record `FIRST_FAILURE`/terminal events into `recognitionEvidenceRecorder`, and `RecognitionIssueScreen` only exported legacy `recognitionDiagnostics`. | Record failure diagnostics into `recognitionEvidenceRecorder` on both failure paths and export canonical `RecognitionEvidenceZipExporter` (with fallback) from `RecognitionIssueScreen`. |
