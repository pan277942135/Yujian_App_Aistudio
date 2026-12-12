import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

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


if __name__ == "__main__":
    unittest.main()
