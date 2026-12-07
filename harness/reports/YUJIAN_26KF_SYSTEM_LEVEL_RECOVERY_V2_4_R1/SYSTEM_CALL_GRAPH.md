# D02 Production Recognition Call Graph

1. Photo Selected: IdentifyScreen callback → RecognitionImageStore.normalize(uri/file) → SelectedImage(bitmap, imageId, source SHA, canonical identity).
2. Session/Attempt: YujianApp.handleIdentifyImageReady creates session/attempt identities, starts evidence/store state, creates RecognitionAttemptDeadline, routes to recognizing.
3. Orchestration: RecognizingScreen scene-keyed LaunchedEffect calls App recognize lambda.
4. Detector: FishRecognitionPipeline.recognize → RecognitionModelWatchdog → FishDetectorEngine.detect → ORT session run/deadline guard → detector result/assessment.
5. Classifier: crop from detector assessment → FishRecognitionEngine.recognize → validate FlatBuffer binding/model SHA/shape/type → synchronous Interpreter.run → Input/Output receipts → real top1.
6. SlimSAM: RecognizingScreen prewarm and subject effect → RecognitionSubjectAttemptRunner → SlimSamRuntimeManager.prepare/generate → SlimSamSegmenter Encoder embedding → Decoder → mask quality/contour/geometry.
7. Store: YujianApp callbacks validate attempt/photo identity → RecognitionRevealSessionStore record/update methods.
8. Path: controller/store preparation and commit callbacks → FishPath snapshot → accepted gate receipt.
9. Visual: RecognitionSceneAnimationController consumes gate authorization and real producer receipts; visual clock starts at first presented frame.
10. Handoff: RecognizingScreen dispatchFinished → YujianApp.deliverRecognitionAttempt → store.completeAttempt → requestResultNavigation → NavController result route.
11. Result: RecognitionResultScreen reads committed RecognitionResultSnapshot and records result/handoff events.
12. Evidence: RecognitionSessionEvidenceRecorder collects events/captures → RecognitionEvidenceZipExporter emits bounded archive with integrity files.

Ownership: App owns active session/attempt and navigation; runtime managers own native sessions; subject runner owns its task; RevealSessionStore owns committed snapshot; controller/tracker own stage/gate state; recorder/exporter own evidence.
