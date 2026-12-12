import sys
import unittest
from pathlib import Path
import hashlib
import math
import struct
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import compare_r1_2_cross_runtime as comparison
from compare_r1_2_cross_runtime import byte_metrics, bbox_iou, float_metrics, passes, validate_reference_lineage


class CrossRuntimeComparisonTests(unittest.TestCase):
    def test_identical_rgb_pixels_pass_exact_byte_contract(self):
        metrics = byte_metrics(bytes([1, 2, 3, 4, 5, 6]), bytes([1, 2, 3, 4, 5, 6]))

        self.assertTrue(metrics["sha256_equal"])
        self.assertEqual(metrics["different_pixels"], 0)
        self.assertEqual(metrics["max_absolute_difference"], 0)

    def test_tensor_gate_checks_max_difference_even_when_cosine_is_high(self):
        metrics = float_metrics([1000.0, 1.0, 1.0], [1000.01, 1.0, 1.0])
        thresholds = {"max_absolute_difference": 0.005, "mean_absolute_difference": 0.001,
                      "cosine_similarity_min": 0.9999}

        self.assertGreater(metrics["cosine_similarity"], thresholds["cosine_similarity_min"])
        self.assertFalse(passes(metrics, thresholds))

    def test_bbox_iou_uses_half_open_xyxy_area(self):
        self.assertAlmostEqual(bbox_iou([0, 0, 10, 10], [1, 1, 10, 10]), 0.81, places=6)

    def test_reference_lineage_requires_same_ios_sha_in_both_android_records(self):
        source_sha = "a" * 40
        android = {
            "ios_reference": {"source_sha": source_sha},
            "cross_runtime": {"ios_source_sha": source_sha},
        }
        ios = {"source_sha": source_sha}

        self.assertEqual(validate_reference_lineage(android, ios), source_sha)

        android["cross_runtime"]["ios_source_sha"] = "b" * 40
        with self.assertRaisesRegex(ValueError, "same-tensor Android evidence"):
            validate_reference_lineage(android, ios)

    def test_missing_ios_reference_is_reported_as_invalid_evidence(self):
        with self.assertRaisesRegex(ValueError, "did not capture the bundled iOS reference"):
            validate_reference_lineage(
                {"ios_reference": None, "cross_runtime": {}},
                {"source_sha": "a" * 40},
            )

    def test_detector_preprocessing_comparison_uses_android_tensor_from_ios_canonical_pixels(self):
        compare_preprocessing = getattr(comparison, "detector_preprocessing_metrics", None)
        self.assertTrue(
            callable(compare_preprocessing),
            "E02 must compare Android preprocessing of the same iOS Canonical RGB8 pixels",
        )

        count = math.prod(comparison.SHAPES["detector-input"])
        ios_tensor = struct.pack("<f", 0.0) * count
        same_canonical_android_tensor = struct.pack("<f", 0.5) * count
        independent_android_tensor = struct.pack("<f", 5.0) * count
        with tempfile.TemporaryDirectory() as root:
            android_directory = Path(root) / "android"
            ios_directory = Path(root) / "ios"
            android_directory.mkdir()
            ios_directory.mkdir()
            (ios_directory / "detector-input.f32le").write_bytes(ios_tensor)
            (android_directory / "android-detector-input-from-ios-canonical.f32le").write_bytes(
                same_canonical_android_tensor
            )
            (android_directory / "detector-input-0.f32le").write_bytes(independent_android_tensor)
            android_manifest = {
                "cross_runtime": {
                    "detector_input_source": "IOS_CANONICAL_RGB8",
                    "detector_preprocess_orientation": "ORIGINAL",
                    "detector_input_from_ios_canonical_file": "android-detector-input-from-ios-canonical.f32le",
                    "files": {
                        "android-detector-input-from-ios-canonical.f32le": {
                            "byte_count": len(same_canonical_android_tensor),
                            "sha256": hashlib.sha256(same_canonical_android_tensor).hexdigest(),
                        },
                    },
                },
            }
            ios_manifest = {
                "detector_input_filename": "detector-input.f32le",
                "detector_selected_orientation": "ORIGINAL",
            }

            metrics = compare_preprocessing(android_directory, android_manifest, ios_directory, ios_manifest)

        self.assertEqual(metrics["max_absolute_difference"], 0.5)
        self.assertEqual(metrics["mean_absolute_difference"], 0.5)

    def test_classifier_preprocessing_comparison_uses_android_tensor_from_ios_crop(self):
        compare_preprocessing = getattr(comparison, "classifier_preprocessing_metrics", None)
        self.assertTrue(
            callable(compare_preprocessing),
            "E06 must compare Android preprocessing of the exact iOS classifier-crop RGB8 pixels",
        )

        count = math.prod(comparison.SHAPES["classifier-input"])
        ios_tensor = struct.pack("<f", 0.0) * count
        same_crop_android_tensor = struct.pack("<f", 0.0) * count
        independent_android_tensor = struct.pack("<f", 0.021) * count
        filename = "android-classifier-input-from-ios-crop.f32le"
        with tempfile.TemporaryDirectory() as root:
            android_directory = Path(root) / "android"
            ios_directory = Path(root) / "ios"
            android_directory.mkdir()
            ios_directory.mkdir()
            (ios_directory / "classifier-input.f32le").write_bytes(ios_tensor)
            crop_rgb = bytes([1, 2, 3])
            (ios_directory / "classifier-crop-rgb.rgb8").write_bytes(crop_rgb)
            observed_path = android_directory / filename
            observed_path.write_bytes(same_crop_android_tensor)
            android_manifest = {
                "cross_runtime": {
                    "classifier_input_source": "IOS_CLASSIFIER_CROP_RGB8",
                    "classifier_input_from_ios_crop_file": filename,
                    "classifier_input_crop_sha256": hashlib.sha256(crop_rgb).hexdigest(),
                    "files": {
                        filename: {
                            "byte_count": len(same_crop_android_tensor),
                            "sha256": hashlib.sha256(same_crop_android_tensor).hexdigest(),
                        },
                    },
                },
            }
            ios_manifest = {
                "classifier_input_filename": "classifier-input.f32le",
                "classifier_crop_rgb_filename": "classifier-crop-rgb.rgb8",
            }

            matching = compare_preprocessing(android_directory, android_manifest, ios_directory, ios_manifest)
            self.assertEqual(matching["max_absolute_difference"], 0.0)

            observed_path.write_bytes(independent_android_tensor)
            android_manifest["cross_runtime"]["files"][filename] = {
                "byte_count": len(independent_android_tensor),
                "sha256": hashlib.sha256(independent_android_tensor).hexdigest(),
            }
            mismatching = compare_preprocessing(android_directory, android_manifest, ios_directory, ios_manifest)

        self.assertAlmostEqual(mismatching["max_absolute_difference"], 0.021, places=6)
        self.assertFalse(comparison.passes(mismatching, comparison.THRESHOLDS["classifier_input"]))


if __name__ == "__main__":
    unittest.main()
