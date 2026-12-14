# Round 02 — Return Receipt and Bounded Fallback

## Status at checkpoint preparation

| Gate | State |
|---|---|
| Product implementation | `IMPLEMENTED` |
| Exact-source Android CI | `PENDING` |
| Control-plane state validation | `PASS` on source checkpoint `ba51d5a2e01cf17d5d013bbf4872df8ae37e82aa`; exact state checkpoint Admission pending |
| ChatGPT code review | `PENDING` |
| API 36 runtime / Huawei validation | `NOT_RUN` / deferred until Round 04 |

## Source and reused evidence

- Repository: `pan277942135/Yujian_App_Aistudio`, Main.
- Product parent: `88ee37aa44b57b8346393bc77a21617392e7514a`.
- Round 02 source: `ba51d5a2e01cf17d5d013bbf4872df8ae37e82aa`.
- Previous Round 02 product source: `b932c662cb3dd99e0ef37b958395058c42be7fe3`.
- At `b932c66`, Android CI Run [49234025162](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49234025162) completed successfully.
- At `88ee37a`, whose product sources, tests, assets, and build configuration match `b932c66` while the two commits only synchronize control-plane state, Android CI Run [49234514877](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49234514877) and Admission Run [49234514991](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49234514991) both passed. These runs are reused only as baseline evidence; they do not validate the new fix.
- The exact-source final checkpoint run is pending. No APK is being handed to the user in this round.

## Root cause and change

The real Round 02 contour path already binds its mask-derived FishPath snapshot and render receipt to the current `RecognitionSceneIdentity`. `onOrbReturnRenderComplete` validates the identity and path/result geometry, and the RETURN energy event is accepted only when its matching render receipt exists. The normal path therefore has a real receipt/event pair, and an old Attempt receipt is rejected.

The gap was the bounded failure path. `RETURN_RENDER` already has an 800 ms deadline and is marked `DEGRADED_SATISFY` by the deadline tracker. The controller intentionally refused to turn timeout evidence into render success, but it returned `false` and stayed indefinitely at `ORB_RETURN`; direct-result mode had a test that codified this wait. A completed classifier result could then remain on the recognition route forever when the Result canvas never presented the return path.

The fix terminates the visual controller at `ORB_RETURN` when the exact `RETURN_RENDER_TIMEOUT` is propagated. It records the failure and lets the existing production static-Result fallback carry the real classifier result. It does **not** create a render receipt, RETURN energy event, or successful reveal. Late receipts and RETURN events for that terminal Attempt are rejected.

`resultHostMountReady` now names the Result host's earlier mounting role. It may be true before the RETURN draw receipt, and it does not mark the return or Result handoff complete. The old `resultVisualReady` API remains as a deprecated source-compatible alias.

## Data and state flow

```text
current Session/Attempt + photo identity
  → accepted Mask or explicit Mask-terminal Orb-only decision
  → same-Attempt FishPath snapshot and coordinate/geometry binding
  → Result host mount allowed so it can draw the RETURN path
  → exact Result-canvas draw receipt
  → matching RETURN EnergyEvent
  → RETURN complete, then next contracted visual stage
```

If the receipt is absent or stale when the 800 ms deadline expires:

```text
RETURN_RENDER_TIMEOUT
  → controller terminal at ORB_RETURN
  → existing STATIC_RESULT fallback with the real recognition result
  → Result route can attach; transaction remains attached/incomplete until its own receipts
```

The host-mount predicate is deliberately separate from `orbReturnComplete()` and the Result transaction status.

## Changed paths

- `recognition-runtime/.../RecognitionSceneAnimationController.kt` — bounded terminal fallback, terminal-attempt rejection, and explicit host-mount readiness name.
- `recognition-runtime/.../Stage04ArrivalPathWithoutMaskTest.kt` — normal same-Attempt receipt, cross-Attempt rejection, missing-receipt timeout, late receipt/event rejection, and no synthetic success.
- `recognition-runtime/.../RecognitionControllerFailureStateTest.kt`, `RecognitionSceneFrameTest.kt` — failure scope and host-mount naming.
- `recognition-ui/.../RecognitionFullFlowOrchestrationIntegrationTest.kt` — static recognition result survives missing Mask/FishPath and Result attachment is not marked transaction-complete.
- `recognition-ui/.../RecognitionResultRuntime.kt`, `RecognizingScreen.kt`, `ProductionAutoFixesP0Test.kt`, `RecognitionVisualStateControllerTest.kt`, and `app/.../YujianApp.kt` — clarify and bind the host-mount predicate without changing recognition or Result business state.

No model, detector, classifier, SlimSAM asset/threshold, frozen visual asset, or Result form code is changed.

## Required path evidence

| Path | Source/test evidence | Current verdict |
|---|---|---|
| Normal return | `fullRevealRequiresRealMaskClosedContourAndBoundPStarThroughOrbReturn` binds Mask SHA/version and normalized PStar to the FishPath snapshot, traverses contour A/B/C and 11 presented gold frames, then accepts the Result-canvas return receipt followed by the matching RETURN energy event. `fullRevealReturnConsumesTheProcessingLedgerSnapshotAndRejectsDefaultOrStaleIdentity` rejects an unbound/default or stale Attempt path before accepting the exact snapshot-bound pair. | Implemented; CI pending |
| Late / cross-Attempt | After timeout, a late receipt and late RETURN event are rejected; the normal-path test also rejects a cross-Attempt receipt. | Implemented; CI pending |
| No receipt | 800 ms gate timeout terminates at `ORB_RETURN`, leaves `orbReturnComplete=false`, emits no receipt, and uses static fallback with the original ready result. The Result transaction remains `RESULT_ATTACHED`, with no completed substages and no stable-scene claim. | Implemented; CI pending |

## Checks and limits

- `git diff --check`: PASS.
- Control Plane Admission on pre-fix Main `88ee37aa...`: PASS locally; prior exact-Main Admission Run `49234514991`: PASS.
- Local Project Master, Feature Matrix, Phase/Task, Unified Contract, and Work State validators: PASS before the source checkpoint was pushed.
- Local JVM tests: `NOT_RUN`. JDK 21 is present, but no system Gradle is installed and the Gradle 9.3.1 wrapper cache contains only a zero-byte `.part` file from the earlier network-blocked download. The download was not retried.
- Exact-source Android CI and Admission after the fix: pending the final Main state checkpoint.
- API 36 runtime, Huawei run, screenshots, runtime Evidence ZIP: `NOT_RUN`, intentionally deferred until Round 04.

## Review disposition

The changes are submitted for ChatGPT Round 02 code review after the exact-source Actions run. CI success will establish build/test evidence only; it will not claim device, visual, or full 26KF runtime acceptance. `ROUND_02_DEVICE_VALIDATION_PENDING` remains in force until the single Round 04 Huawei validation.
