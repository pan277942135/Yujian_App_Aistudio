import hashlib
import json
import struct
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from export_r1_2_ios_reference import export_ios_reference


SOURCE_SHA = "a" * 40
PHOTO_SHA = "9e8d67756076cd28d7c5ca76594aae75ee311cb6f2ff0965af554d2633afa3ee"
DETECTOR_SHA = "98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1"
CLASSIFIER_SHA = "29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18"


def float_bytes(count):
    return struct.pack(f"<{count}f", *([0.0] * count))


class ExportIOSReferenceTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.tensors = self.root / "tensors"
        self.images = self.root / "images"
        self.output = self.root / "output"
        self.tensors.mkdir()
        self.images.mkdir()
        self.evidence = self.root / "evidence.zip"

        detector_input = float_bytes(1 * 3 * 416 * 416)
        classifier_input = float_bytes(1 * 3 * 224 * 224)
        (self.tensors / "detector-input.f32le").write_bytes(detector_input)
        (self.tensors / "classifier-input.f32le").write_bytes(classifier_input)
        detector_rgb = bytes([1, 2, 3, 4, 5, 6])
        classifier_crop = bytes([7, 8, 9, 10, 11, 12])
        (self.images / "canonical-rgb.rgb8").write_bytes(detector_rgb)
        (self.images / "classifier-crop-rgb.rgb8").write_bytes(classifier_crop)
        image_manifest = {
            "photo_sha256": PHOTO_SHA,
            "source_sha": SOURCE_SHA,
            "images": [
                {"image_name": "canonical-rgb", "filename": "canonical-rgb.rgb8", "width": 2, "height": 1,
                 "pixel_format": "RGB8", "row_stride_bytes": 6, "byte_count": 6,
                 "sha256": hashlib.sha256(detector_rgb).hexdigest(), "user_photo_included": False,
                 "controlled_test_pixels_included": True, "attributes": {"orientation": "upright"}},
                {"image_name": "classifier-crop-rgb", "filename": "classifier-crop-rgb.rgb8", "width": 2, "height": 1,
                 "pixel_format": "RGB8", "row_stride_bytes": 6, "byte_count": 6,
                 "sha256": hashlib.sha256(classifier_crop).hexdigest(), "user_photo_included": False,
                 "controlled_test_pixels_included": True,
                 "attributes": {"pixel_bounds_left_top_right_bottom": [0, 0, 2, 1]}},
            ],
        }
        (self.images / "pixel-image-manifest.json").write_text(json.dumps(image_manifest))

        detector_output = float_bytes(3549 * 6)
        classifier_output = float_bytes(15)
        evidence_files = {
            "manifest.json": {"source_sha": SOURCE_SHA, "photo_sha256": PHOTO_SHA,
                              "privacy": {"original_photo_included": False, "photo_tensor_included": False}},
            "model_identity.json": {"detector": {"model_id": "DET_FISH_v0.3", "sha256": DETECTOR_SHA},
                                    "classifier": {"model_id": "MODEL_CROP_M1_v0.2", "sha256": CLASSIFIER_SHA},
                                    "runtime_version": "onnxruntime_objc 1.29.0; TensorFlowLiteSwift 2.17.0"},
            "detector_summary.json": {"model_id": "DET_FISH_v0.3", "model_sha256": DETECTOR_SHA,
                                      "input_tensor_shape": [1, 3, 416, 416], "output_tensor_shape": [1, 3549, 6],
                                      "input_tensor_sha256": hashlib.sha256(detector_input).hexdigest(),
                                      "output_tensor_sha256": hashlib.sha256(detector_output).hexdigest(),
                                      "raw_output_values": [0.0] * (3549 * 6), "selected_orientation": "ORIGINAL",
                                      "detections": []},
            "classifier_summary.json": {"model_id": "MODEL_CROP_M1_v0.2", "model_sha256": CLASSIFIER_SHA,
                                        "input_tensor_shape": [1, 3, 224, 224], "output_tensor_shape": [1, 15],
                                        "input_tensor_sha256": hashlib.sha256(classifier_input).hexdigest(),
                                        "output_tensor_sha256": hashlib.sha256(classifier_output).hexdigest(),
                                        "output_logits": [0.0] * 15, "predictions_top_k": [],
                                        "runtime": "TensorFlowLiteSwift 2.17.0"},
            "bbox_contract.json": {"classifier_crop_bbox_xyxy_normalized_top_left": [0.0, 0.0, 1.0, 1.0],
                                   "primary_bbox_xyxy_normalized_top_left": [0.0, 0.0, 1.0, 1.0],
                                   "classifier_eligible": True, "status": "ready"},
        }
        with zipfile.ZipFile(self.evidence, "w") as archive:
            for name, payload in evidence_files.items():
                archive.writestr(name, json.dumps(payload))

    def tearDown(self):
        self.temp.cleanup()

    def test_exports_only_validated_ios_tensors_and_pixels_for_exact_source(self):
        manifest = export_ios_reference(
            evidence_zip=self.evidence,
            tensor_directory=self.tensors,
            image_directory=self.images,
            output_directory=self.output,
            expected_source_sha=SOURCE_SHA,
        )

        self.assertEqual(manifest["evidence_type"], "IOS_MODEL_REFERENCE")
        self.assertEqual(manifest["photo_sha256"], PHOTO_SHA)
        self.assertEqual(manifest["source_sha"], SOURCE_SHA)
        self.assertEqual(manifest["classifier_crop_pixel_bounds_left_top_right_bottom"], [0, 0, 2, 1])
        self.assertFalse(manifest["original_photo_included"])
        self.assertTrue((self.output / "detector-output.f32le").is_file())
        self.assertEqual((self.output / "canonical-rgb.rgb8").read_bytes(), bytes([1, 2, 3, 4, 5, 6]))

    def test_rejects_a_reference_zip_from_another_ios_source_sha(self):
        with self.assertRaisesRegex(ValueError, "source SHA"):
            export_ios_reference(
                evidence_zip=self.evidence,
                tensor_directory=self.tensors,
                image_directory=self.images,
                output_directory=self.output,
                expected_source_sha="b" * 40,
            )


if __name__ == "__main__":
    unittest.main()
