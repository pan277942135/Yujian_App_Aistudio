# L3 Model & Native Runtime Audit

Audit baseline: 365b282388b9794bbd2ef1369b0ba7151286c2bf. Remediated source: 44bfec941a08003fa005b45457c442172a08112f.

## TFLite Classifier

FishRecognitionEngine owns one immutable modelSessionId, one RecognitionTfliteNativeRunLifecycle, and one lazy Interpreter. A synchronous Interpreter.run is not hard-cancellable by the verified TFLite 2.16.1 API. Deadline marks quarantine; the run's buffers and Interpreter are closed only after run returns. After closure, the same engine's begin() rejects every later attempt. FishRecognitionPipeline retains that engine for the app composition lifetime.

Finding at audit baseline: confirmed cross-attempt recovery gap. Implemented on H1: pipeline serializes classifier calls and replaces a classifier engine generation only after native return, no active run, and confirmed session close. Metadata validation is bound to the exact generation that produced the classifier result. A hung or unconfirmed native call retains/quarantines the generation and blocks replacement. This is resource safety, not proof of native cancellation.

## SlimSAM ONNX

SlimSamRuntimeManager owns process sessions and serializes operations with operationMutex. SlimSamSegmenter uses a native session gate, run leases, poison state, session generation, and close confirmation. recoverPoisonedRuntime checks poison, generation invalidation, native return, zero active native leases, and resource close, then rebuilds sessions.

Finding at audit baseline: recovery existed but was unreachable from production readiness. Implemented on H1: awaitReady invokes only the existing safe recovery path, serialized by recoveryMutex. Existing poison/generation invalidation, native-return, active-lease, and resource-close requirements are retained; unsafe or hung native state fails closed. No deadline or model parameter was changed.

## Detector

FishDetectorEngine tracks active session users and native-run deadline/termination state. It defers closing a session while active users remain. Further runtime behavior is NOT_RUN.

## Memory

Frozen 1024x1024 RGB FLOAT32 input is ~12MiB. The two 1x256x64x64 FLOAT32 embeddings are ~8MiB total. Decoder candidate logits are ~0.75MiB for 3x256x256 FLOAT32. The code contains transient allocations, but no source evidence attributes the historical ~2.2GB RSS/swap or >2GB Native Heap to a specific allocation/operator. Those historical values do not prove a current memory root cause.

Status: PARTIAL. Safe recovery and classifier generation lifecycle changes are source-fixed and covered by JVM tests. Encoder performance/Native Heap attribution remains UNKNOWN without current exact-source profiler/device evidence. TFLite hard native termination is NOT_VERIFIED; cancellation is not equated with Native Return. API36 runtime was NOT_RUN.
