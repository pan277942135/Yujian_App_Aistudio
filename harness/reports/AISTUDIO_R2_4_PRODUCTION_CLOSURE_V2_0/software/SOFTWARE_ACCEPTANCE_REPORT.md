# R2.4 Exact-Source Software Acceptance

Recorded: 2026-12-10 (UTC)

**Status: PARTIAL — host software gates pass; production runtime and Huawei device acceptance remain unverified.**

## Source and toolchain

- Canonical repository: `pan277942135/Yujian_App_Aistudio`, branch `main`.
- Product source and APK `SOURCE_REVISION`: `2925d0dd1d1d14e61083c1e365bcdea4d25ec148`.
- Gradle Wrapper 9.3.1, OpenJDK 21.0.13, Android SDK Platform 35, Build-Tools 35.0.0, ADB 37.0.3-16887417.
- Python dependency: PyYAML 6.0.3. Current Gradle configuration does not require NDK or CMake.
- Android model identity is unchanged: Classifier SHA-256 `29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18`; Detector SHA-256 `98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1`; SlimSAM encoder/decoder SHA-256 `cce23c7b2e5d4f330932738fb67ba518e04b0d99ccdd1cccd22a7da4e01f2971` / `cb90b279f549d2cab7fd6e20c38522438c65d84bdcca3d2a764cff7d857fdce2`.
- The build-scoped model snapshot was generated from Aistudio Main with `BUILD_SHA=SOURCE_SHA=2925d0dd1d1d14e61083c1e365bcdea4d25ec148`; the tracked source snapshot was restored after packaging.

## Executed host gates

These commands ran against the product source commit above:

```bash
./gradlew --version
./gradlew projects --no-daemon --console=plain
./gradlew test :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest \
  --no-daemon --console=plain --max-workers=1
```

| Gate | Result |
|---|---|
| Gradle/JDK | PASS — Gradle 9.3.1, JDK 21.0.13 |
| `projects` | PASS — 8 modules |
| `test` | PASS — 790 tests, 0 failures, 0 errors, 0 skipped |
| `:app:lintDebug` | PASS — 40 warnings, 0 errors |
| `:app:assembleDebug` | PASS |
| `:app:assembleDebugAndroidTest` | PASS — compiled only; instrumentation not executed |
| Main-line Android CI | PASS — exact product source `2925d0d`, run `48635207890` |
| Model/APK package verification | PASS — model and detector identities verified in the actual APK |
| APK signature | PASS — APK Signature Scheme v2; signer certificate SHA-256 `dba629e10c963cb6791c79eb4dfbb5fb5ef103fcea99d4542fcb175d91d48df0` |

The exact-identity APK rebuild and package trace are retained at [`exact_2925_build_and_apk_trace.log`](../ci/exact_2925_build_and_apk_trace.log). The APK DEX contains the claimed source SHA, and the embedded model snapshot and generated model trace both bind to that same source SHA.

## APK artifacts

| Artifact | Path | Bytes | SHA-256 |
|---|---|---:|---|
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | 172,476,782 | `bf254a7fba84b5e7858a5ecbb76f7f645a093ac1b32b9f98bd49c0666582cc3a` |
| AndroidTest APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | 5,219,560 | `cb1bf9e0ef62d572b26358981a0532b625191e88639d5b0709acfca22b7fc14e` |

- Debug APK package: `com.yujian.ai.uiv2`.
- Embedded `SOURCE_REVISION`: `2925d0dd1d1d14e61083c1e365bcdea4d25ec148`.
- Build timestamp: `2026-12-10T00:00:00Z` (UTC day stamp configured by the Gradle build).
- The APK is available at the Debug APK path above in the workspace.

## Result and Timing work

- Phase 1 remains failure-first and L2-only. F01 direct Result terminal/form-policy and F02 Result ZIP Timing loss fail on historical Aistudio source C0; the original historical APK and Evidence ZIP are unavailable. F03 reproduced fail-fast Native-gate behavior in the production component, not an observed ORT/device race. F04 was not measured; historical 11.291 s and 3.36 GB values are not presented as current measurements. Details and original red XMLs are in [`RED_TEST_REPORT.md`](../phase1/RED_TEST_REPORT.md).
- The current production event journal replays retained lifecycle events to the Attempt evidence owner. Session-generation identity is retained for session lifecycle rows. Result ZIP completeness requires the current Attempt's Encoder or cache HIT, Decoder, SlimSAM result, trusted Mask, and UI acceptance evidence. Complete older Attempt and Session history is excluded without mislabeling a complete current Attempt as degraded; incomplete Attempt identity remains degraded.
- The production export callers are Processing, Result, and Recognition Issue; they share the canonical Recorder and ZIP exporter.
- New Huawei DIRECT AndroidTest code drives Home → system photo picker → Result, checks identity-bound navigation and interactive form receipts, taps the production ZIP export action, inspects the actual ZIP structure and Timing/performance rows, edits species/story, saves, and reads the guest catch record back. The instrumented test compiled into the AndroidTest APK but did not run in this environment. Its runtime assertions therefore remain unverified.
- Unit tests exercise event-store identity, lifecycle generation filtering, complete Result Timing requirements, and synthetic ZIP parsing. They prove component wiring, not live ORT event capture or a real production-generated Evidence ZIP.
- Existing Native fair admission, cancellation, close, and lease-release tests passed in the 790-test host suite. No actual ONNX `Session.run()` or device memory sample was observed. No performance improvement or memory reduction is claimed without comparable runtime measurements.

## Runtime boundary and remaining acceptance

- `API36_RUNTIME=NOT_RUN_INFRA_UNAVAILABLE`: `/dev/kvm` is absent. No TCG emulator was started. AndroidTest was compiled, not executed.
- `ADB_DEVICE_PROBE=BLOCKED`: ADB server startup attempted to create `/home/agent/.android`, which is read-only in this cloud runtime. No Android device was connected.
- `REAL_DEVICE=NOT_RUN_USER_SIDE_REQUIRED`: Huawei CMS-AL20 / Android 16 Result display, user edits, save/readback, live Timing ZIP, visual checks, and five-cycle performance/memory QA remain pending. Use [`DEVICE_QA_RUNBOOK.md`](DEVICE_QA_RUNBOOK.md) with the APK SHA above, then return the original device-generated Evidence ZIP for independent inspection.
- No live production Result Evidence ZIP exists in this environment. Synthetic test ZIPs do not satisfy the user-device evidence gate.
- The exact product SHA's GitHub Android CI passed. The earlier `control-plane-admission` run `48635207960` correctly failed because the Work checkpoint still referenced prior source `fd91c071...`; the Work/Project state was advanced to product source `2925d0dd1d1d14e61083c1e365bcdea4d25ec148`. The unique local Admission returned full PASS on state checkpoint `ad13798aec938c3c0369d5b109166e70ec69c00a`. GitHub exact-head Admission run `48640500025` also succeeded on `ad13798aec938c3c0369d5b109166e70ec69c00a`; the control-plane workflow and both regression steps passed. The subsequent state-only update is still subject to its own Main exact-head workflow.
- Cloud environment publication remains `ENVIRONMENT_PUBLISH_PENDING_USER_ACTION`; the saved draft is not the active published environment version.
- Independent read-only review is complete; its disposition is recorded in [`INDEPENDENT_SOFTWARE_REVIEW.md`](INDEPENDENT_SOFTWARE_REVIEW.md). The reviewer found no concrete product defect in the seven-file diff and accepted the host software evidence, while withholding production acceptance because the DIRECT AndroidTest was compiled only, ZIP fixtures are synthetic, and live ORT/device/performance/memory evidence is absent. Production software closure remains false.

**Current disposition:** host tests, lint, APK provenance, packaging, signature, and AndroidTest compilation pass for product source `2925d0d`. R2.4 production/runtime closure and Huawei device QA remain pending; no device or runtime PASS is claimed.
