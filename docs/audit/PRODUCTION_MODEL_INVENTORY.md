# Production model inventory

Detector ONNX input [1,3,416,416], output [1,3549,6], IoU 0.45. Classifier TFLite input 224, 15 classes. MagicTouch V2 INT8 uses the pinned 768×768×3 task bundle, materialized from build-support parts with SHA verification and no compression for mmap. No model was re-quantized.

| Asset | Bytes | SHA256 |
|---|---:|---|
| `fish_detector_yolox_nano_v0_1.onnx` | 3753998 | `98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1` |
| `detector_metadata.json` | 3255235 | `91482359627ba909ab9ba42a434d8d7f48090e1339eaef1da9f247aa9f0ccd28` |
| `fish_classifier.tflite` | 6244908 | `29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18` |
| `fish_classifier_v0_2.metadata.json` | 909 | `4f5ed860106dd213eef02081f92a8d53ef52cc4f8d63b34a2c67575b613bd01d` |
| `class_map.json` | 2705 | `dcf7ef7b85e7a88fda6669cf5681e41413755a73d4367c2c90a5d5861bc95d5e` |
| `tensor_contract.json` | 345 | `78f74bd1deddfb4815e2a80db7ae83774abc10be4e68b822902172ed91c9fd1b` |
| `models/magic_touch_v2_int8.manifest.json` | 822 | `27bfa9516f06c32439ffb874b4a1c31c2ac85bb6014b452a13911654a652452e` |
| `models/magic_touch_v2_int8.task` | 30525312 | `38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03` |

Removed duplicate metadata and packaged documentation: `app/src/main/assets/metrics.json.txt` (15186 B), `app/src/main/assets/publish_manifest.json.txt` (973 B), `app/src/main/assets/model.json.txt` (834 B), `app/src/main/assets/MODEL_ASSET_README.md` (1227 B), `app/src/main/assets/.gitkeep` (144 B).
