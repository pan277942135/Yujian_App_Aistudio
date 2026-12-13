from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from PIL import Image

from scripts.android_runtime.compare_kf00_frozen_visual import pixel_metrics, validate_runtime_profile


class Kf00FrozenVisualComparatorTest(unittest.TestCase):
    def test_pixel_metrics_counts_changed_pixels_at_threshold_eight(self) -> None:
        reference = Image.new("RGB", (3, 2), (0, 0, 0))
        production = Image.new("RGB", (3, 2), (0, 0, 0))
        production.putpixel((1, 1), (8, 0, 0))
        production.putpixel((2, 1), (9, 0, 0))

        metrics = pixel_metrics(reference, production)

        self.assertAlmostEqual(metrics["changed_pixel_threshold_8_fraction"], 1 / 6, places=8)
        self.assertEqual(metrics["difference_bounds_px"], [1, 1, 3, 2])
        self.assertEqual(metrics["masking"], "NONE_FULL_FRAME")

    def test_pixel_metrics_reports_zero_for_identical_frames(self) -> None:
        image = Image.new("RGB", (4, 5), (127, 90, 32))

        metrics = pixel_metrics(image, image.copy())

        self.assertEqual(metrics["changed_pixel_threshold_8_fraction"], 0.0)
        self.assertIsNone(metrics["difference_bounds_px"])

    def test_runtime_profile_requires_exact_unmodified_canvas(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            screenshot = Path(temporary) / "production.png"
            Image.new("RGB", (1080, 2400), (0, 0, 0)).save(screenshot)
            hierarchy = {"status": "CAPTURED"}
            profile = {
                "profile_id": "api28_1080x2400",
                "execution_mode": "ANDROID_DEVICE_RUNTIME",
                "status": "CAPTURED",
                "source_commit": "a" * 40,
                "display_size_override": False,
                "density_dpi": 480,
                "font_scale": 1.0,
                "reported_wm_size": "Physical size: 1080x2400",
                "screenshot": {
                    "dimensions_px": [1080, 2400],
                    "sha256": __import__("hashlib").sha256(screenshot.read_bytes()).hexdigest(),
                },
            }

            validate_runtime_profile(profile, screenshot, hierarchy)
            profile["display_size_override"] = True
            with self.assertRaises(SystemExit):
                validate_runtime_profile(profile, screenshot, hierarchy)


if __name__ == "__main__":
    unittest.main()
