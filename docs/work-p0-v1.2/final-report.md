# YuJian P0 V1.2 — execution report

**Status: `PARTIAL`**
**Task:** `YUJIAN_APP_P0_V1_2_FULL_RUNTIME_AB_SLIMSAM_PRODUCTION_CLOSURE`
**PR:** #346, still `DRAFT` (verified from GitHub PR page; state unchanged)
**Branch:** `fix/26kf-path-boundary-and-fish-gate-v1`
**Base:** `fix/det-fish-v03-main-runtime-closure` (`6ec43662ef76c6ffee8530148098649496ab7fb1`)
**Pushed source commit:** `2b80b683d290551d980de05e6081de9f38226ad3`
**Remote source HEAD:** `2b80b683d290551d980de05e6081de9f38226ad3`
**Main at source lock:** `21295d95c3213acbe0da1de8557dfdab6ad20ce7`

## Current Git state and inherited P0-03

- Started from remote source HEAD `657385883204784021528fd62c8b863441d7b9c4` in a clean isolated worktree. The existing dirty checkout at `/workspace/Yujian_App_PR346` (HEAD `63dd7c0…`, 93 status entries) and `/workspace/Yujian_App` were left untouched.
- Added two local code commits and pushed them by ordinary fast-forward. GitHub now reports PR head `2b80b683…`, with the original Draft state and base unchanged. Main was not pushed to or modified.
- Preserved and revalidated `/tmp/Yujian_P0_03_EVIDENCE.zip`: SHA256 `57b4865f41728f686e8ddc87be81d5de5fd4fbe978e29e3340927f6198a19bc7`; ZIP integrity passes. The inherited 187-test evidence remains separately identified as P0-03 history, not recounted as current V1.2 tests.
- The pushed code changes fix two Kotlin compile blockers and correct two recognition-ui test fixtures without relaxing assertions. Detailed source locations and rationale are in `ROOT_CAUSE_MATRIX.md`.

## Local build and test results

| Check | Result |
|---|---|
| `recognition-ui:testDebugUnitTest` | **237/237 PASS**, 39 JUnit XML files |
| `app:testDebugUnitTest` | **126/126 PASS**, 23 JUnit XML files |
| Focused SlimSAM `application-core` tests | **56/56 PASS**, 9 JUnit XML files |
| Two Gate fixture regression tests | **2/2 PASS**, included in the 237 |
| `:app:compileReleaseKotlin` | **PASS** |
| `:app:lintDebug` | **PASS**, existing warnings remain |
| `:app:assembleDebugAndroidTest` | **PASS** (compile/package only; instrumentation not run) |
| Debug APK | **PASS**; package and signature inspected; source revision embedded |
| Fish-Mask host Robolectric suite | **38/39 PASS**, one lifecycle/reset assertion failed; retained as a failure |

The Fish-Mask host production-path test passed four bundled photos through EXIF/image loading, detector, SlimSAM, trusted Mask, closed contour and embedding-cache refocus. Its `encMs=0` / `decMs=0` values are invalid measurements. The one suite failure expected `EMPTY` after reset but observed `PLAYING`; one observation is insufficient to confirm the suspected stale-state race.

## Hosted runtime and exact-HEAD CI

- Local API36 execution is **`INFRA_BLOCKED`**: `/dev/kvm` and the Android Emulator binary are absent; no ADB device or HUAWEI CMS-AL20 is connected.
- API36 Instrumentation, real Yujian detector/classifier/Encoder/Decoder, Mask, FishPath, Gate, FishDraw, reveal, Result and five-cycle acceptance are **NOT_RUN**.
- Push triggered GitHub Actions run `46352302014` for source SHA `2b80b683…`. At report preparation the `build` check was still in progress and three API36 preflight jobs were skipped. The REST API tunnel returns 403, so the run is monitored from the public Checks page; do not treat a pending or skipped check as CI PASS.
- Hardware GPU validation on CMS-AL20 is **`DEVICE_NOT_CONNECTED`**.

## Dual-project source and asset comparison

- Fish-Mask source: `d838a8a716c221ca01a76fcd7d44d101c7d4b893`.
- All five checked assets match byte-for-byte: SlimSAM Encoder, SlimSAM Decoder, preprocessor configuration, YOLOX detector and TFLite classifier. Full paths, byte counts and SHA256 values are in `evidence/model_sha256.json` and `benchmark/FULL_COMPARISON_MATRIX.csv`.
- The projects use different ONNX Runtime versions (Fish-Mask 1.31.1; YuJian 1.29.0) and Kotlin versions. No controlled performance attribution can be made from the host suite or unmatched historical runs.
- The 18-dimension comparison matrix records source, schema, runtime, sessions, threading, embedding, decoder, mask, contour, memory, concurrency, lifecycle and production flow; unmeasured entries are explicitly marked `NOT_RUN` or `INCONCLUSIVE`.

## Root causes and production status

- **Confirmed and fixed:** out-of-scope `waterLightFrame` reference in `RecognizingScreen.kt`; nullable cross-module `geometryVersion` smart-cast in `YujianApp.kt`.
- **Confirmed fixture mismatches and fixed:** diagnostic AUTO fixture lacked `PROCESSING_GEOMETRY`; fish-path fixture changed geometry and needed a fresh Orb Anchor. Both tests now assert the blocked state before supplying the producer event.
- **Unconfirmed:** historical 47.341-second Encoder and multi-gigabyte Native Heap growth. Current API36 measurements were unavailable; application tensor sizes do not explain ORT-internal allocation. No speculative performance parameter or model change was made.
- Fish-Mask capabilities are already partially ported into YuJian source. This round did not claim a new runtime integration pass and did not fabricate Mask, FishPath or recognition outputs.

## Five-cycle results

**0/5 API36 production cycles completed.** No local unit test or host-only run substitutes for the required API36 cycles. See `FIVE_ROUND_REGRESSION_REPORT.md`.

## APK and Evidence

- APK: `YuJian-debug-2b80b683d290551d980de05e6081de9f38226ad3.apk`.
- Package: `com.yujian.ai.uiv2`, versionCode `6`, versionName `2.3.3-orb-wake-v1.1-20261103`.
- Size: `200,496,067` bytes.
- APK SHA256: `5cfb34c2052db90e775d3ae094a34a2e5495a7d02347b07f8336f83f191b7863`.
- Signature: APK Signature Scheme v2 verified; one signer. The APK embeds `source_revision=2b80b683d290551d980de05e6081de9f38226ad3`.
- APK is a local build. It was not installed on a device and was not uploaded as a GitHub Release/Actions artifact.
- Evidence ZIP SHA256 and size are in the detached `.sha256` and metadata files delivered with the archive. The ZIP includes raw build logs, JUnit XML, model hashes, Git source lock and explicit NOT_RUN evidence; the standalone APK is delivered separately to avoid duplicating a 200 MB binary.

## Remaining work

1. Run the exact pushed source on an API36 KVM runner and obtain a completed Actions/Instrumentation result.
2. Measure controlled Fish-Mask/YuJian Encoder and Decoder A/B with the same tensor, ORT/runtime context and repeated samples.
3. Profile Native Heap, Java Heap, PSS, RSS, allocator and resource lifetime on API36; confirm or reject the historical memory-growth hypothesis.
4. Execute the Yujian production photo flow through real Mask, FishPath, Gate, FishDraw, reveal and Result for five cycles.
5. Install on HUAWEI CMS-AL20 for hardware GPU and device acceptance.

These are necessary for `PASS`. The current result remains `PARTIAL`.
