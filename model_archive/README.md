# model_archive

Repo-side archive for model artifacts that **must never be packaged into the APK**.

`training_and_duplicate_models/` holds the six files that used to sit directly in
`app/src/main/assets/` under a `models_` prefix (an Aistudio import artifact).
None of them is read by production code; the production load paths are:

| Purpose | Packaged asset | Producer |
| --- | --- | --- |
| Detector (ONNX) | `assets/fish_detector_yolox_nano_v0_1.onnx` | `FishDetectorEngine.MODEL_FILE` |
| Classifier (TFLite) | `assets/fish_classifier.tflite` | `FishRecognitionEngine.MODEL_FILE` |
| Class map | `assets/class_map.json` | `FishRecognitionEngine.MODEL_CLASS_MAP_FILE` |
| MagicTouch V2 segmenter | `assets/models/magic_touch_v2_int8.task` (+ manifest) | `MagicTouchModelSpec.MODEL_ASSET_PATH` |

Archived files:

| File | Why it is archived |
| --- | --- |
| `models_DET_FISH_v0.3_best_ckpt.pth` | PyTorch training checkpoint, never loaded on device |
| `models_MODEL_CROP_M1_v0.2_model_state_dict.pt` | PyTorch training state dict, never loaded on device |
| `models_MODEL_CROP_M1_v0.2_model_torchscript.pt` | Exported TorchScript graph, never loaded on device |
| `models_MODEL_CROP_M1_v0.2_confusion_matrix.csv` | Offline evaluation artifact |
| `models_DET_FISH_v0.3_fish_detector_yolox_nano_v0_1.onnx` | Byte-identical duplicate of `assets/fish_detector_yolox_nano_v0_1.onnx` (sha256 `98257b95…c2c9a1`) |
| `models_MODEL_CROP_M1_v0.2_export_MODEL_CROP_M1_v0.2.tflite` | Byte-identical duplicate of `assets/fish_classifier.tflite` (sha256 `29c2f2fd…ccce18`) |

`scripts/ci/package_v21_build_only_apk.py` enforces their absence from the
acceptance APK through `scripts/ci/acceptance_apk_contract.json`.
