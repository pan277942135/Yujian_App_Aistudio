# Archived non-runtime model assets (DB R1 FINAL)

These files were previously shipped inside `app/src/main/assets` even though no production
code loads them. DB R1 FINAL moved them out of the APK packaging path while keeping them
in the repository as training/export archive material:

| File | Why it is not a runtime asset |
| --- | --- |
| `models_DET_FISH_v0.3_best_ckpt.pth` | PyTorch training checkpoint of the detector |
| `models_MODEL_CROP_M1_v0.2_model_state_dict.pt` | PyTorch classifier state_dict (training) |
| `models_MODEL_CROP_M1_v0.2_model_torchscript.pt` | TorchScript export (not loaded on Android) |
| `models_DET_FISH_v0.3_fish_detector_yolox_nano_v0_1.onnx` | Byte-identical mirror of `assets/fish_detector_yolox_nano_v0_1.onnx` |
| `models_MODEL_CROP_M1_v0.2_export_MODEL_CROP_M1_v0.2.tflite` | Byte-identical mirror of `assets/fish_classifier.tflite` |
| `models_MODEL_CROP_M1_v0.2_confusion_matrix.csv` | Training evaluation artifact |

Runtime models that stay packaged: `assets/fish_detector_yolox_nano_v0_1.onnx`,
`assets/fish_classifier.tflite`, `assets/models/magic_touch_v2_int8.task`.
