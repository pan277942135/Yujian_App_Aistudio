# MagicTouch V2 V1.2 — Production takeover

**Task:** `YUJIAN_AISTUDIO_MAGICTOUCH_V2_PRODUCTION_MIGRATION_V1_1`
**Branch:** `codex/magictouch-handoff`
**Status:** `SOURCE_AND_EXACT_HEAD_CI_PASS; APK_FILE_DIGEST_UNAVAILABLE; DEVICE_QA_PENDING`

## Production route

The production segmenter is one detector-to-mask route: YOLOX's accepted BBox is mapped by `MagicTouchPromptMapper` into positive InteractiveSegmenter prompt points, MagicTouch V2 emits the Float32 foreground map, the mask is validated and quality-gated, and only a trusted closed contour can be committed into FishPath. The production route has no alternate segmenter, parallel segmentation request, BBox-derived contour, fixed-coordinate prompt, or synthetic mask.

SlimSAM production code, runtime selection/fallback, ONNX assets, dependency, preloading and APK content were removed. Historical Round 01/02 reports, test fixtures and CI run records remain available. The Round 02 workflow file was removed; the new V1.2 workflow has one build-and-deliver job and contains no Emulator, AVD, system-image or KVM operation.

The app and runtime module remain `minSdk 24`. The manifest override is limited to the MediaPipe Tasks Vision/Core AARs that declare API 28. `MagicTouchRuntimeManager` checks the API level before resolving the API 28 engine class. Below API 28, MagicTouch reports an explicit unsupported state and no alternate segmenter runs; the existing recognition flow can deliver Result without FishPath when the mask is untrusted or unavailable.

## Migrated coverage

The local JVM suite ran **716 tests: 0 failures, 0 errors, 0 skipped**. This is the previous 708-test suite plus eight migration contract tests. Coverage now includes:

- process-scoped runtime singleton, single initialization and idempotent release;
- API 24 fail-closed loading boundary;
- detector-box prompt mapping in photo-normalized coordinates;
- Float32 probability mask validation, ownership and one-time resource release;
- mask quality thresholds and largest-component closed contour geometry;
- attempt/session isolation, cancellation, and release behavior in the shared request ledger;
- shared recognition deadline/watchdog behavior; and
- Result navigation after an untrusted mask with no FishPath snapshot.

The generic AndroidTest contract for terminal pipeline failure being delivered exactly once and promptly disposing the Processing scene was migrated into `RecognitionTerminalFailureDisposalRuntimeTest`. The AndroidTest APK compile validates it; the instrumentation itself was not executed.

AndroidTest APK compilation passed. Instrumentation was **not executed**. The existing real MediaPipe AndroidTest includes device-level inference, timeout, cancellation, stale-attempt and native-resource cases; compile success is not a runtime pass.

## Local build and package checks

- Gradle 9.3.1 / JDK 21; selected unit-test tasks, `:app:lintDebug`, `:app:assembleDebugAndroidTest` and `:app:assembleDebug`: **PASS**.
- Model asset verifier: **PASS**, 30,525,312 bytes, SHA-256 `38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03`.
- Classifier tensor binding and Lake Glass packaging verifiers: **PASS**.
- APK verifier: **PASS**, manifest minSdk 24, verified debug signature, seven ARM64 native libraries including MediaPipe, model present, no SlimSAM DEX strings or model assets.
- Local debug APK: 268,938,247 bytes; SHA-256 `87706379f6164fb224bea2b84801c418591edc61a35ede321d4a57e203a925b7`. This local build predates the exact source commit and is not the final deliverable.
- SDK licenses were accepted in the cloud setup session.

## Exact-head CI

The exact-source workflow at `.github/workflows/magictouch-production-v12.yml` completed successfully on Source SHA `166c7b236072c0276d3e6372b525baef57efebdf`. Run [49513831358](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49513831358) has one job, `Build, verify, and upload ARM64 APK`; its source lock, asset checks, SlimSAM source scan, unit-test/lint/AndroidTest compile step, APK build and verification, provenance staging, and artifact upload all report success. No Emulator job is present or was run.

- Artifact: `MagicTouch-Production-V1.2-APK-166c7b236072c0276d3e6372b525baef57efebdf` (ID `16865524608`). [Open the successful run and download the artifact](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49513831358). The API archive endpoint is [here](https://api.github.com/repos/pan277942135/Yujian_App_Aistudio/actions/artifacts/16865524608/zip).
- GitHub reports the uploaded ZIP as **264,683,773 bytes**, SHA-256 **`9bb687c2310dd61d06a0dd22ed699be5765479d29be579d7d14e2244363bb2c7`**. These values identify the artifact archive, not the APK inside it.
- The CI staging step succeeded and writes the APK SHA-256 and byte count into `source-provenance.json`, `SHA256SUMS`, and the Actions step summary. The GitHub API exposes the archive metadata but not those inner-file values. Fetching the artifact ZIP and job logs from GitHub's result-storage endpoint returned HTTP 403 in this environment, so the exact CI APK SHA-256 and APK byte count could not be independently retrieved here. The local APK hash below is from a different build and is not substituted for the CI APK hash.

## Evidence limits and status

The exact-head Control Plane Admission check was run and returned `CONTROL_PLANE_ADMISSION=FAIL` with `MAINLINE_ONLY=FAIL product implementation Work must run on main` on `codex/magictouch-handoff`. Work remains on the explicitly requested feature branch; no Main change or Admission PASS is claimed.

No API24/API28/API36 Emulator was started, installed, waited for or tested. No KVM, AVD or system image was changed. No Huawei device run or six-second recognition result is claimed. Full recognition closure and Huawei acceptance remain `DEVICE_QA_PENDING` for the user's final device acceptance.
