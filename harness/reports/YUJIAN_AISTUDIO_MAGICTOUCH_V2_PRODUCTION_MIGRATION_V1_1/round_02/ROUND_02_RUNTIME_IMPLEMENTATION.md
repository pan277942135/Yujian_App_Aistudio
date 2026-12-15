# Round 02 — Isolated runtime implementation and device verification

**Task:** `YUJIAN_AISTUDIO_MAGICTOUCH_V2_PRODUCTION_MIGRATION_V1_1`  
**Branch:** `codex/magictouch-handoff`  
**Round 02 source:** `e4839e4102479d737b8df6d38c765c40839118b1`  
**Latest workflow source:** `aebe6ea94837b2379f971ef3ab6a76cf9bec02c3`  
**Result:** `ROUND_02_PARTIAL` — isolated runtime and build gates are implemented and pass; API 24 and API 28 emulator runtime evidence is not established.

## Scope delivered

- Added the isolated `:magictouch-runtime` library with MediaPipe Tasks Vision pinned to `1.3.0`. The production route remains SlimSAM; MagicTouch is not selected by production UI or routing.
- Added the shared segmentation contract, validated float-mask buffer, generation/session/request ledger, atomic publication gate, and SlimSAM adapter.
- Added API 28+ guarded reflective loading and creation of the MediaPipe runtime, exact model verification, Interactive Segmenter inference, `VEC32F1` mask validation/copying, and bitmap/MPImage/session cleanup, cancellation, stale-result and release handling.
- Added API 24 isolation and API 28 real-runtime instrumentation coverage, including missing-model failure, distinct photo/prompt inputs, repeat inference memory, cancellation/stale/release behavior, EXIF fixture, and evidence export.
- Added exact-source CI build/package checks and API24/API28 emulator jobs. Runner changes use AOSP/default images, require KVM, give emulator boot up to 900 seconds, and bound post-failure diagnostics.
- No production navigation, screens, or SlimSAM callers were changed. No Round 03 work was started.

## Verification

### Local checks

- `./gradlew test`: **824 tests, 0 failures, 0 errors, 0 skipped**.
- `./gradlew :app:lintDebug`, `:app:assembleDebug`, and `:app:assembleDebugAndroidTest`: **PASS**. AndroidTest was compiled locally; this is not device execution.
- MagicTouch model identity and packaging verification, classifier tensor binding, APK verifiers, and Lake Glass packaging verifier: **PASS**.
- APK remains `minSdk 24` / `targetSdk 35`; the task model is 30,525,312 bytes with SHA-256 `38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03`.
- SDK license acceptance command reported: **All SDK package licenses accepted**. Repository source and CI changes were checked with `git diff --check` and workflow YAML/shell validation.

### Exact-source GitHub Actions

Latest run: [49488330148](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49488330148), exact source `aebe6ea94837b2379f971ef3ab6a76cf9bec02c3`.

| Job | Result | Evidence |
|---|---|---|
| Build exact-source APK pair | **PASS** | Unit/build/lint step, packaged model/classifier checks, APK staging, and upload all succeeded. |
| API24 startup and runtime isolation | **FAIL / runtime not verified** | Emulator-runner step failed after the API package and hash checks passed; diagnostics artifact uploaded. No API24 pass is claimed. |
| API28 real model runtime | **FAIL / runtime not verified** | Emulator-runner step failed after the API package and hash checks passed; diagnostics artifact uploaded. No inference, lifecycle, or mask-quality pass is claimed. |
| Overall workflow | **FAIL** | Required API24/API28 jobs failed. |

Artifact metadata:

- APK pair: `MagicTouch-Round02-APK-aebe6ea94837b2379f971ef3ab6a76cf9bec02c3`, artifact ID `16855351817`, 275,791,169 bytes.
- API24 evidence: `MagicTouch-Round02-API24-aebe6ea94837b2379f971ef3ab6a76cf9bec02c3`, artifact ID `16856442165`, 1,998 bytes.
- API28 evidence: `MagicTouch-Round02-API28-aebe6ea94837b2379f971ef3ab6a76cf9bec02c3`, artifact ID `16855858996`, 2,012 bytes.

The API job logs and artifact blobs could not be fetched: `gh run view --log` and `gh run download` returned HTTP 403 from GitHub Actions result storage. Artifact metadata and job outcomes were available. Because the detailed logs and diagnostics are inaccessible here, this report does not attribute the emulator-step failures to an exact cause. Both runtime gates remain unverified; AndroidTest compilation and a green build do not substitute for device execution.

Earlier Round 02 attempts are retained as history: run `49478849044` on `e4839e4` passed its build but failed to boot both emulator jobs; run `49482636579` on `5faf96c` passed build/package gates, then its emulator jobs failed and post-failure diagnostics stalled until cancellation. Neither run produced runtime PASS evidence. The latest run completed bounded diagnostics and uploaded both small evidence artifacts.

## Preserved prior result and remaining gates

- Round 01 run [49455430546](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49455430546) remains an overall failure: `normal-home-v1`, `recognition-frozen`, `camera-runtime-v1`, `empty-home-v2`, `login-v2`, and `fish-guide-v1` were classified as failed runtime gates; `data-sanitization` passed. The build job passed. The underlying runtime details could not be read because the Actions log/artifact endpoint returned HTTP 403. No underlying app-behavior cause is inferred and none of these failures is reclassified as PASS.
- API24 isolation and API28 real inference/lifecycle gates remain **NOT PASSED**. G04/G05 are not marked PASS.
- Six-second end-to-end performance, API36, and Huawei CMS-AL20 acceptance remain unverified/deferred.
- `main` and Main-owned state were not changed; remote `main` remains `8917fab3d6c98b37fae8af2ee3aa611154b71fa7`. This work is isolated on the authorized feature branch. The repository Mainline-only admission policy did not admit product work on this branch; no admission pass is claimed.
- The environment onboarding draft still requires review, save, and publish in environment settings.

## Next action

Make the API24/API28 emulator diagnostics readable or run the uploaded exact-source APK pair on a supported hosted emulator, then rerun both runtime gates. Keep Round 03 gated until API24 isolation and API28 real inference/lifecycle evidence are actually observed. Do not alter the recorded Round 01 results.
