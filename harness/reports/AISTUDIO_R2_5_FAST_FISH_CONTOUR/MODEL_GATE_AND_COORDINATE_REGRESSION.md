# Aistudio R2.5 model gate and coordinate regression

**Work:** `YUJIAN_AISTUDIO_P0_R2_4_AUTONOMOUS_PRODUCTION_CLOSURE_V2_0` (continued in place)

**Repository / branch:** `pan277942135/Yujian_App_Aistudio` / `main`

**Starting Main checkpoint:** `cbd98ef658165fee4ea3d8cc0cac96fbf46b7583`

**Product source SHA:** recorded in the root `WORK_EXECUTION_STATE.json` after the product commit
**Decision:** `MODEL_BLOCKED`; no R2.5 candidate APK or production fast-path integration

## Model gate

The repository contains detector and classifier weights, plus the existing SlimSAM components. It contains no dedicated fish-foreground weights. The existing BBox superellipse implementation was synthetic geometry; it could emit `READY`, `GOOD`, and a fixed `0.85` IoU without recognizing image pixels. That implementation has been removed. The fast-path model availability guard stays closed, and an absent model returns `FAILED / FAST_MODEL_UNAVAILABLE` without a bitmap, geometry, mask hash, or quality score.

One plausible external candidate was reviewed:

- Source repository: [Fishial Fish Identification](https://github.com/Wye-Foundation/Fishial-Fish-Identification), reviewed at source commit `f43074efba44a7c833457d0ecf2b96a403e8283d`.
- Repository license: MIT (`LICENSE` blob `25d99bd2dcfb49442af99c4e40d40b4d95076e71`).
- Its README advertises an FPN + ResNet18 fish segmentation checkpoint, input size 416, TorchScript-ready, at `https://storage.googleapis.com/fishial-ml-resources/segmentator_fpn_res18_416_1.zip`.
- The checkpoint is hosted outside the repository. The repository tree and release list contain no such weight file, and the README does not state a separate license or redistribution/use grant for the downloaded weights or their training data. The repository MIT license alone does not establish those external rights. No weight was downloaded or used.
- Android local inference, tensor/coordinate behavior, empty-image behavior, and held-out catch-photo quality have not been verified.

This candidate fails the explicit weight-license and Android/held-out validation gates. The other GitHub fish-segmentation search results inspected either lacked a declared repository license or exposed training/example code without an Android-ready fish weight. None was admitted.

## Training-data gate

No authorized, traceable fish-photo/mask corpus is registered in Aistudio for training. The four `app/src/main/assets/test_catches` images have no accompanying license/provenance record. `recognition_real_catch_fixture.jpg` has a manually annotated Android regression mask, but its source-photo rights are not documented for model training. The four `fishmask-demo` images identify an external source commit and are marked performance/regression inputs with `production_outputs=false`; their manifest has no use license. These images were not used for training or tuning.

There is no frozen set of at least 30 unique, licensed held-out catch photos with reviewed masks. Training, threshold selection, and model-quality testing were not started. No user-private photo was uploaded.

**Missing to unblock:** a weight file with explicit weight and data use terms plus permission to use it, or a traceable licensed fish-photo/mask dataset and training resources; then a held-out set of at least 30 non-repeated catch photos and a verified Android inference runtime.

## Independent coordinate contract

Added `FishSegmentationInputGeometry` as pure geometry, without inference or mask generation. It:

- Fits an ROI uniformly into a 256×256 input using integer resized dimensions and symmetric letterbox padding; an odd leftover pixel is assigned to the right/bottom pad.
- Uses continuous pixel-edge coordinates with pixel centers at `(x + 0.5, y + 0.5)`.
- Maps probability-grid edges back into the canonical photo through the actual ROI and resized dimensions.
- Rejects output coordinates in padding and excludes padding-only pixels by their centers.
- Rejects invalid or out-of-bounds ROIs and supports reverse photo-to-output mapping for round-trip checks.

Regression tests cover landscape and portrait ROIs, odd padding, ROI clipping at photo edges, padding rejection, invalid ROIs, and coordinate round trips. This is only the coordinate contract; it does not establish preprocessing parity or a working segmentation model.

The production experiment remains disabled. `RecognitionSubjectAttemptRunner` also requires `modelAvailable == true`, so changing the experimental flag alone cannot create or accept a synthetic contour. Detector, Classifier, species identification, SlimSAM weights/quality gates, ORT policy, Result flow, and frozen Orb/waterlight behavior were not changed.

## Verification and artifacts

Commands run from the repository root after sourcing `harness/reports/AISTUDIO_ENV_BUILD_READINESS_V1/aistudio-env.sh`:

```text
./gradlew :application-core:testDebugUnitTest :recognition-ui:testDebugUnitTest --console=plain
PASS

./gradlew test :app:lintDebug --console=plain
PASS — 791 tests, 0 failures, 0 errors, 0 skipped; lint 0 errors, 40 warnings
```

No APK assembly task was run for R2.5 because the model gate failed. The existing R2.4 artifacts were copied to `/tmp/aistudio-r2_4-preserved/` before verification and their hashes still match the original files:

| Artifact | Size | SHA-256 | Signer |
| --- | ---: | --- | --- |
| R2.4 `app-debug.apk` | 172,476,782 bytes | `bf254a7fba84b5e7858a5ecbb76f7f645a093ac1b32b9f98bd49c0666582cc3a` | Android Debug; cert SHA-256 `dba629e10c963cb6791c79eb4dfbb5fb5ef103fcea99d4542fcb175d91d48df0` |
| R2.4 `app-debug-androidTest.apk` | 5,219,560 bytes | `cb1bf9e0ef62d572b26358981a0532b625191e88639d5b0709acfca22b7fc14e` | Not separately inspected |

The R2.4 report tree contains no original runtime Evidence ZIP. This pass did not create device evidence or alter prior QA records. API36/Huawei runtime remains pending; no KVM/device runtime was available in this environment.

## Next action in the existing Work

Obtain explicit rights for the Fishial checkpoint and its training data, or provide an authorized fish photo/mask corpus and training resources. Then hash and verify the actual weight, prove Android local inference, freeze the threshold on validation data, and evaluate a disjoint set of at least 30 real catch photos before considering production wiring. Keep the experimental route disabled and retain the R2.4 Huawei acceptance and original Evidence follow-up as open work.
