# R2.4 Phase 1 Failure Reproduction

Date: 2026-12-10 (UTC)

## Source and boundaries

- Historical Aistudio source: `86ba5a89327c615932ba575184a2ab11aba789fe` (C0).
- The historical APK and `YuJian_Recognition_Evidence_4bd0118341ca.zip` were unavailable.
- The red tests ran against an isolated C0 checkout under `/tmp/aistudio-r2_4-c0-86ba5a89`; only temporary test sources and build outputs were written there. The Main product tree stayed untouched until these outcomes were recorded.
- These are JVM/production-component reproductions (L2). They do not establish Android Runtime, native ORT, or Huawei device behavior.

## Reproduced failures

| ID | Trigger and production boundary | C0 result | Evidence |
|---|---|---|---|
| F01a | `DIRECT_RESULT_MODE_V1`, incomplete legacy reveal/present gates, valid result; the production scene controller must reach a real terminal | Failed `sceneComplete()` assertion: route readiness had not committed the independent Result terminal | `red/F01_direct_scene_terminal.xml` |
| F01b | Direct mode with no legacy reveal events / present fence; Result information must be exposed | Failed `mayExposeResultInfo(true, emptySet())`; the direct route still depended on the legacy handoff set | `red/F01_direct_form_policy.xml` and fixture source in `fixtures/R24FailureReproductionTest.kt` |
| F02 | Result export called with its real route shape: no timing argument and no live provider; require the current Attempt event in the ZIP | Failed `expected current Attempt event in Result ZIP`; the route produced an empty `logs/slimsam_timing.jsonl` | `red/F02_result_export_zip.xml` and fixture source in `fixtures/R24FailureReproductionTest.kt` |
| F03 | Concurrent production-gate acquisition while a Native lease is active | The C0 gate returns `null` immediately for the second lease. This reproduces the fail-fast gate behavior at L2; no actual ORT BUSY, crash, or device race was observed | C0 implementation at `application-core/src/main/java/com/yujian/ai/ai/subject/SlimSamNativeRunLifecycle.kt`; current regression coverage is `SlimSamNativeSessionGateQueueTest` |
| F04 | Measure Encoder, Decoder, cache, admission, post-processing, and Android process/native memory | Not reproduced as a runtime performance or high-memory observation: there is no Android Runtime in this Cloud environment. Historical 11.291 s and 3.36 GB values remain investigation references only | Current exact-source Android tests/build; runtime status `NOT_RUN_INFRA_UNAVAILABLE` |

F03 is a verified fail-fast component behavior, not evidence that a real device experienced a failed request. F04's historical values are not a current measurement and do not prove a leak.

## Fixes started after the red outcomes

- F01: DIRECT Result readiness now validates the committed snapshot and accepted Result route independently of the legacy Orb/Glyph/present-fence gates. The session store commits its terminal receipt only after an identity-checked, visible, interactive form draw.
- F02: runtime events are journaled as emitted and mirrored into an identity-filtered, Attempt-owned store. Result, Processing, and Issue exports now resolve timings from that snapshot. The repair is covered by production event-store and ZIP component tests using synthetic event fixtures; actual ORT production-event capture still needs Android Runtime verification.
- F03: production Encoder and Decoder paths now use a fair, cancellable Native admission queue. Closing or poisoning rejects queued requests after the active lease is released. Added tests exercise the actual gate, cancellation, and close behavior; they do not execute ORT `Session.run()`.
- F04: no tuning change is claimed from unavailable runtime data. Existing native/process telemetry and one-photo cache bounds remain in place; the final device measurement is still required.

## Red test command

The isolated C0 tree was tested with the `testDebugUnitTest` task and the specific methods above. `red/*.xml` contains the original Gradle failure records. The result-export test uses a synthetic event fixture at the export boundary and is not model-runtime evidence.

Reproduction commands used:

```bash
bash ./gradlew :recognition-runtime:test --tests '*Stage04ArrivalPathWithoutMaskTest.directResultModeFinalizesDegradedOrbReturnAndBecomesVisualReady'
bash ./gradlew :recognition-ui:testDebugUnitTest --tests '*R24FailureReproductionTest.directModeExposesResultInfoBeforeLegacyHandoffAndWithoutPresentFence'
bash ./gradlew :recognition-ui:testDebugUnitTest --tests '*R24FailureReproductionTest.resultExportZipContainsCurrentAttemptTimingProducedByRuntimeRecorder'
```

Each command exited 1 on its intended assertion. Recorded XML SHA-256 values:

| Record | SHA-256 |
|---|---|
| `red/F01_direct_scene_terminal.xml` | `ea3477bf583c94f110cac462c2e4b17a64f5605ec7436764d285775e64657ced` |
| `red/F01_direct_form_policy.xml` | `2517e834e17b6e23917d1628931affeedeccc9f1922236d6c77c701fe1d6ce90` |
| `red/F02_result_export_zip.xml` | `101ed32d50ee036cf2eeb07b9e4ad83349ffe1e0fa2781bf3115eab17a71377e` |
