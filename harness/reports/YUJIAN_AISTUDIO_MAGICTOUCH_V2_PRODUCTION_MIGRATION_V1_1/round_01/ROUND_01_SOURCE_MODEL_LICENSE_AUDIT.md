# Round 01 — MagicTouch source, model, interface, and license audit

**Task:** `YUJIAN_AISTUDIO_MAGICTOUCH_V2_PRODUCTION_MIGRATION_V1_1`  
**Goal admission:** G01 PASS — Control Plane Admission Run `49323067914`, exact checkpoint `7f5b272d1b2cc24a8bfe9875f6bf7a3e2fee9585`  
**Product source audited:** `f1083f379516f5895aef92327263f4acaa01da7d`  
**Benchmark source audited:** `31353b716d344d316e1a25371cac418b7a719c4d`  
**Round 01 result:** G02 source/model contract PASS; G03 license and dependency record PASS. APK packaging verification is delegated to exact-source Android CI.

**First exact-checkpoint CI attempt:** Run `49330152097` materialized and verified the exact task asset, then stopped at the pre-build Lake Glass packaging verifier because the two newly added root-level `.txt` license copies violated that existing verifier’s requirement to retain exactly five root-level license texts. The license contents and notices are preserved; this follow-up places both MagicTouch-related copies under `third_party/licenses/magictouch/` and reruns the unchanged verifier plus exact-source Android CI.

**Second exact-checkpoint CI attempt:** Admission Run `49332232263` passed on checkpoint `aeabbc446aef67e01dace3d9431d2e640938ff15`; Android CI Run `49332232179` then failed during Gradle Kotlin DSL script compilation because `java.nio.file` was resolved as an accessor rather than imported classes. No module test bodies, APK, lint, or runtime gate completed. The follow-up adds explicit `java.nio.file.Files` and `StandardCopyOption` imports; exact-source CI remains the deciding gate.

## 1. Model identity and extraction

The exact `.task` bytes were extracted from the specified Benchmark commit. The repository stores those raw bytes as four chunks under `build-support/magictouch-assets/`; `scripts/materialize_magictouch_model_asset.py` joins them without transformation into `app/src/main/assets/models/magic_touch_v2_int8.task` before Android validation and APK assembly. The reconstructed file is git-ignored; the raw checked-in chunks are the source of truth.

| Check | Verified value |
|---|---|
| File size | 30,525,312 bytes |
| SHA-256 | `38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03` |
| Bundle format | ZIP task bundle |
| Encoder | `interactive_segmentation_encoder.int8.tflite`, 28,256,696 bytes |
| Decoder | `interactive_segmentation_decoder.int8.tflite`, 2,268,000 bytes |
| `manifest.pb` | 50 bytes; identifies Google LLC, `interactive_segmenter_v2`, Apache 2.0 |
| `metadata.pb` | 12 bytes |

The Benchmark `ModelRegistry.kt` declares an internal 512×512 resolution and leaves redistribution terms open. Those are stale/incomplete declarations: the official current Interactive Segmenter docs list MagicTouch as 768×768×3 INT8, and MediaPipe's maintainer confirmed commercial redistribution for the exact SHA above. This audit uses the actual bundle and official current sources, not those registry fields.

The materializer checks exact size and SHA; `scripts/verify_magictouch_model_asset.py` checks manifest metadata, task member list, embedded license identity, and the optional APK copy. Android packaging keeps `.task` files uncompressed so the asset can be opened through the MediaPipe asset path. The packaged-APK hash and storage-mode check must pass in Android CI before this round is considered build-verified.

## 2. Public input, prompt, and output contract

The official Interactive Segmenter documentation lists MagicTouch input as 768×768×3 INT8. The public Android API receives an `MPImage`; the task performs image orientation handling, resizing, normalization, and color conversion. The production caller must pass the same oriented source image used to derive the detector prompt, or explicitly transform coordinates if it passes a crop.

The pinned v1.3.0 Java API exposes this ordered stateful flow:

1. Create one `InteractiveSegmenter` from the `.task` model.
2. Call `setImage(MPImage)` for the current still image.
3. Call `segment(List<Stroke>)` with one or more prompt strokes; repeated calls refine segmentation for that same image.
4. Close each returned mask and close the segmenter when its owning runtime is released.

`Stroke` supports `POSITIVE`, `NEGATIVE`, and `LASSO` brush modes and accepts normalized keypoints. The official Android example uses `NormalizedKeypoint` points in the 0–1 image coordinate space. The API has no detector-box/ROI argument. A cropped input is possible, but then prompt coordinates and output mask geometry must be mapped back to the original photo explicitly.

`segment()` returns an `MPImage` with `IMAGE_FORMAT_VEC32F1`. The documented mask width and height match the image passed to `setImage`; its data is a row-major, single-channel float32 buffer of `width × height` confidence values in `[0,1]`. The production adapter must reject any unexpected dimensions, image format, element count, or non-finite/out-of-range values. It must not copy the Benchmark's channel guessing or zero-fill behavior.

### Phase timing and encoder/decoder split

The Android API and native bridge expose distinct `setImage` and `segment` calls, and the Interactive Segmenter documentation describes image setup once followed by repeated prompt segmentation. The bundle itself contains separate encoder and decoder TFLite members. This makes image-feature reuse across multiple prompts feasible through the stateful public API.

The public Android API does not expose raw encoder features or a supported standalone decoder API. Therefore, do not load the two inner TFLite files as independent production models or claim that `setImage` time is a pure encoder measurement. The Benchmark's current `segmentInferenceMs` wraps `setImage`, `segment`, and mask-buffer extraction together. Round 02 should report `set_image_ms`, `segment_ms`, and output-copy/post-processing time separately. Report encoder/decoder time only if Android runtime instrumentation proves those internal phase boundaries.

The Benchmark API source also confirms `close()` reaches native resource release. Its wrapper creates a copied input bitmap because closing an `MPImage` built around the original bitmap may recycle the wrapped object. Production must retain that isolation rule. Treat calls on one segmenter as serialized until runtime thread-safety is proven; `setImage` mutates the image context used by subsequent prompts.

Sources reviewed: [official Interactive Segmenter Android docs](https://developers.google.cn/edge/mediapipe/solutions/vision/interactive_segmenter?tab=Android+%28Kotlin)); `InteractiveSegmenter.java` at MediaPipe v1.3.0 (blob `bc804673deb59f49c492fdf64a4d32f81b869a84`); `Stroke.java` at v1.3.0 (blob `9c50ab073c95e33f453d3fa622a6e2e763620149`); and `interactive_segmenter_jni.cc` at v1.3.0 (blob `cde0e47f3c3ad212acd7165862273ba35903f6da`).

## 3. License and redistribution

- The embedded task manifest identifies Apache 2.0.
- MediaPipe maintainer HarishPermal confirmed the exact model SHA above, including pretrained weights, is Apache-2.0 and that unchanged commercial Android redistribution is allowed. The response requests keeping the license and attribution/NOTICE. Source: [google-ai-edge/mediapipe issue #6400](https://github.com/google-ai-edge/mediapipe/issues/6400).
- The pinned `com.google.mediapipe:tasks-vision:1.3.0` Android library is under Apache-2.0. The exact upstream v1.3.0 `LICENSE` text is retained in `third_party/licenses/magictouch/MEDIAPIPE_TASKS_VISION_APACHE_2.0.txt`; the standard model license is retained in `third_party/licenses/magictouch/MAGICTOUCH_V2_MODEL_APACHE_2.0.txt`.
- No root `NOTICE` file exists at the v1.3.0 tag. Model, SDK, source version, and attribution are recorded in `third_party/NOTICE.md`.
- No separate commercial redistribution restriction was found for the unchanged exact-SHA model. This is a source-license audit; product counsel review is outside this technical gate.

## 4. Dependency and current production architecture

The app now pins `com.google.mediapipe:tasks-vision:1.3.0` and `.task` no-compress packaging. The dependency and 30,525,312-byte model asset are inert candidates: this round does not instantiate MediaPipe or change the recognition route.

### Android API compatibility boundary

The upstream v1.3.0 release notes raise MediaPipe Tasks Android `minSdkVersion` from 24 to 28 to match the API 28 native JNI libraries; the current Android setup guide also lists API 28 as its minimum. The app's existing `minSdk` remains 24. The app manifest therefore overrides only the library manifest check so the inert candidate can be packaged without raising the app's installation floor. This is not evidence that MagicTouch can run below API 28. Before any production routing is enabled, Round 02/03 must gate all MagicTouch class loading and runtime creation on `SDK_INT >= 28`, preserve SlimSAM on API 24–27, and add a focused selector/guard test. API 24–27 MagicTouch inference remains unsupported and unverified.

```mermaid
flowchart TB
    A[PhotoSession image] --> B[FishRecognitionPipeline]
    B --> C[YOLOX detector and quality gate]
    C --> D[Classifier and selected fish box]
    C --> E[RecognitionSubjectAttemptRunner]
    E --> F[Optional FastFish path disabled]
    F --> G[FishSubjectPreviewEngine and SlimSAM runtime]
    G --> H[Mask quality, contour, geometry, FishPath]
    D --> I[Recognition reveal and Result]
    H --> I
```

`YujianApplication` currently starts `SlimSamRuntimeManager` preload. `YujianApp` uses SlimSAM as the subject runtime and starts Detector/Classifier prewarm only after SlimSAM reaches a terminal state; the source comment records that simultaneous startup caused an ANR on a four-vCPU device. The optional fast path is constructed but `fastPathEnabled=false` and `FastFishSubjectSegmenter.modelAvailable=false`, so it cannot create a mask. The detector-selected box is passed to the subject runner. Existing quality, contour, geometry, session/attempt identity, and visual handoff remain in the current SlimSAM path.

The result remains subject to existing production acceptance and geometry checks. Round 03 will need to remove SlimSAM-specific assumptions from the quality/contour adapter without weakening those checks. Round 04 must measure the actual Classifier/MagicTouch overlap; this audit establishes the current code structure, not a runtime parallelism claim.

## 5. Risks carried forward

1. **Inference state:** `setImage` and `segment` are stateful. A serialized runtime session and strict PhotoSession/Attempt binding are required to prevent cross-photo feature reuse.
2. **Detector prompt quality:** the API accepts strokes, not a detector ROI. Box-to-positive/negative prompt policy and coordinate normalization remain Round 03 work.
3. **Mask dimensions:** output resolution follows the exact `MPImage` passed to `setImage`, not necessarily the original camera bitmap if a crop is used.
4. **Mask threshold and geometry:** MagicTouch produces confidence values; current acceptance gates and SlimSAM-named contour utilities need evidence-based adapter work before the model can become authoritative.
5. **Timing:** the Benchmark combines `setImage` and `segment`; it does not prove end-to-end six-second closure or pure encoder/decoder latency.
6. **Startup and memory:** the candidate adds a 30.5 MB model bundle plus MediaPipe native code. APK growth, native heap, first-inference latency, and ARM64 CPU/GPU behavior still require exact CI and later device evidence.
7. **Device status:** API36 runtime and Huawei CMS-AL20 have not been run for this candidate. No six-second or Huawei pass is claimed.

## 6. Source changes and gate disposition

- Added the exact `.task` asset, identity manifest, pinned MediaPipe dependency, uncompressed asset rule, license copies, attribution, source/APK verifier, and package-only API compatibility override. The app `minSdk` remains 24; the override does not enable MagicTouch inference below API 28.
- No production inference route, Screen, Mask, Detector, Classifier, Result, Orb, WaterLight, or 13-stage clock logic changed.
- **G01:** PASS, exact-head Admission Run `49323067914`.
- **G02:** PASS for exact model bytes and documented public input/prompt/output interface. Internal per-operator encoder timing remains intentionally unclaimed.
- **G03:** PASS for exact model and SDK licenses, attribution, and pinned dependency. Android APK packaging remains subject to the exact-source CI check.
- **G04–G14:** NOT RUN; later rounds.
- **Round 02 entry:** after exact-source Android CI and ChatGPT review of this Round 01 patch.
