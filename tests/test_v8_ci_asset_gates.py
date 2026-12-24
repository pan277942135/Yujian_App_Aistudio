#!/usr/bin/env python3
"""Positive and negative regression tests for the migrated V8 CI asset gates."""
from __future__ import annotations

import shutil
import struct
import sys
import tempfile
import unittest
import zipfile
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))

import verify_capture_presentation_assets as cap  # noqa: E402
import verify_empty_home_runtime_v2 as eh  # noqa: E402


def _make_png(width: int, height: int, color_type: int, rgba_pixel: tuple[int, ...] = (0, 0, 0, 0)) -> bytes:
    """Build a valid minimal 8-bit PNG for negative fixture testing."""
    def chunk(ctype: bytes, payload: bytes) -> bytes:
        crc = zlib.crc32(ctype + payload) & 0xFFFFFFFF
        return struct.pack(">I", len(payload)) + ctype + payload + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, color_type, 0, 0, 0)
    bpp = 4 if color_type == 6 else 3
    pixel = bytes(rgba_pixel[:bpp])
    row = b"\x00" + pixel * width
    raw = row * height
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


def _copy_empty_home_slice(dest: Path) -> None:
    rel_files = [
        "app/src/main/java/com/yujian/ai/ui/screens/HomeScreen.kt",
        "app/src/main/java/com/yujian/ai/ui/home/dawn/R212DawnEmptyHome.kt",
        "app/src/main/java/com/yujian/ai/ui/home/dawn/R212DawnAssets.kt",
        "app/src/main/java/com/yujian/ai/YujianApp.kt",
    ]
    for rel in rel_files:
        target = dest / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(ROOT / rel, target)
    shutil.copytree(ROOT / "app/src/main/assets/r212_dawn", dest / "app/src/main/assets/r212_dawn")


def _copy_capture_slice(dest: Path) -> None:
    rel_files = [
        "recognition-ui/src/main/res/drawable-nodpi/r212_crystal.png",
        "recognition-ui/src/main/res/drawable-nodpi/ai_orb_camera_activated_v1.webp",
        "recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/YuJianCaptureButton.kt",
        "app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt",
        "app/src/main/java/com/yujian/ai/ui/home/CaptureEntryButtonHandoff.kt",
    ]
    for rel in rel_files:
        target = dest / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(ROOT / rel, target)


class VerifyEmptyHomeV8GateTests(unittest.TestCase):
    def test_positive_live_repo_passes(self) -> None:
        errors: list[str] = []
        report = eh.verify_r212_v8_empty_home(ROOT, errors)
        self.assertEqual(errors, [])
        self.assertEqual(report["status"], "PASS")
        self.assertEqual(report["verified_assets"], 9)
        self.assertEqual(report["expected_assets"], 9)

    def test_negative_missing_asset_fails(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_empty_home_slice(root)
            (root / "app/src/main/assets/r212_dawn/r212_title.png").unlink()
            errors: list[str] = []
            eh.verify_r212_v8_empty_home(root, errors)
            self.assertTrue(any("missing R21.2 dawn asset: r212_title.png" in e for e in errors), errors)

    def test_negative_corrupted_png_and_sha_fails(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_empty_home_slice(root)
            (root / "app/src/main/assets/r212_dawn/r212_stem.png").write_bytes(b"corrupted-not-a-png")
            errors: list[str] = []
            eh.verify_r212_v8_empty_home(root, errors)
            self.assertTrue(any("SHA256 mismatch: r212_stem.png" in e for e in errors), errors)
            self.assertTrue(any("PNG integrity failed (r212_stem.png)" in e for e in errors), errors)

    def test_negative_truncated_png_crc_fails(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_empty_home_slice(root)
            target = root / "app/src/main/assets/r212_dawn/r212_mist_0.png"
            raw = bytearray(target.read_bytes())
            raw[-1] ^= 0xFF  # Corrupt IEND CRC while keeping byte size identical
            target.write_bytes(bytes(raw))
            errors: list[str] = []
            eh.verify_r212_v8_empty_home(root, errors)
            self.assertTrue(any("PNG integrity failed (r212_mist_0.png)" in e for e in errors), errors)

    def test_negative_forbidden_html_payload_fails(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_empty_home_slice(root)
            (root / "app/src/main/assets/r212_dawn/demo.html").write_text("<html></html>", encoding="utf-8")
            errors: list[str] = []
            eh.verify_r212_v8_empty_home(root, errors)
            self.assertTrue(any("forbidden R21.2 dawn payloads" in e for e in errors), errors)

    def test_negative_legacy_hero_regression_fails(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_empty_home_slice(root)
            hs = root / "app/src/main/java/com/yujian/ai/ui/screens/HomeScreen.kt"
            hs.write_text(
                hs.read_text(encoding="utf-8").replace(
                    "com.yujian.ai.ui.home.dawn.R212DawnEmptyHome(",
                    "Image(painterResource(R.drawable.empty_home_title_v2), null) // ",
                ),
                encoding="utf-8",
            )
            errors: list[str] = []
            eh.verify_r212_v8_empty_home(root, errors)
            self.assertTrue(any("empty_home_title_v2" in e for e in errors), errors)
            self.assertTrue(any("route showEmptyState to R212DawnEmptyHome" in e for e in errors), errors)

    def test_negative_missing_content_scale_fit_fails(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_empty_home_slice(root)
            ui = root / "app/src/main/java/com/yujian/ai/ui/home/dawn/R212DawnEmptyHome.kt"
            ui.write_text(
                ui.read_text(encoding="utf-8").replace("ContentScale.Fit", "ContentScale.FillBounds"),
                encoding="utf-8",
            )
            errors: list[str] = []
            eh.verify_r212_v8_empty_home(root, errors)
            self.assertTrue(any("ContentScale.FillBounds" in e for e in errors), errors)
            self.assertTrue(any("ContentScale.Fit" in e for e in errors), errors)

    def test_negative_missing_inscaled_false_or_lake_register_fails(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_empty_home_slice(root)
            assets = root / "app/src/main/java/com/yujian/ai/ui/home/dawn/R212DawnAssets.kt"
            text = assets.read_text(encoding="utf-8")
            text = text.replace("inScaled = false", "inScaled = true")
            text = text.replace("AquaWater.registerLake(lakePatched)", "// removed")
            assets.write_text(text, encoding="utf-8")
            errors: list[str] = []
            eh.verify_r212_v8_empty_home(root, errors)
            self.assertTrue(any("unscaled ARGB_8888" in e for e in errors), errors)
            self.assertTrue(any("register patched dawn lake plate with AquaWater" in e for e in errors), errors)

    def test_negative_missing_resolving_guard_webview_and_from_empty_home(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_empty_home_slice(root)
            hs = root / "app/src/main/java/com/yujian/ai/ui/screens/HomeScreen.kt"
            hs.write_text(
                hs.read_text(encoding="utf-8").replace(
                    "else if (isResolving && recentCatches.isEmpty())",
                    "else if (false)",
                ),
                encoding="utf-8",
            )
            ui = root / "app/src/main/java/com/yujian/ai/ui/home/dawn/R212DawnEmptyHome.kt"
            ui_text = ui.read_text(encoding="utf-8").replace(
                "fromEmptyHome = true",
                "fromEmptyHome = false",
            ) + "\n// WebView forbidden\n"
            ui.write_text(ui_text, encoding="utf-8")
            errors: list[str] = []
            eh.verify_r212_v8_empty_home(root, errors)
            self.assertTrue(any("unresolved loading/error guard" in e for e in errors), errors)
            self.assertTrue(any("WebView" in e for e in errors), errors)
            self.assertTrue(any("fromEmptyHome = true" in e for e in errors), errors)


class VerifyCapturePresentationV8GateTests(unittest.TestCase):
    def test_positive_live_repo_binding_and_crystal_identity(self) -> None:
        cap.verify_home_binding(ROOT, check_legacy_manifest=False)

    def test_negative_reverted_ai_orb_binding_fails(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_capture_slice(root)
            btn = root / "recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/YuJianCaptureButton.kt"
            btn.write_text(
                btn.read_text(encoding="utf-8").replace(
                    "val HOME_IDLE: Int get() = R.drawable.r212_crystal",
                    "val HOME_IDLE: Int get() = R.drawable.ai_orb_camera_activated_v1",
                ),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ValueError, "ai_orb_camera_activated_v1"):
                cap.verify_home_binding(root, check_legacy_manifest=False)

    def test_negative_home_camera_button_drift_fails(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            _copy_capture_slice(root)
            home_btn = root / "app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt"
            home_btn.write_text(
                home_btn.read_text(encoding="utf-8").replace(
                    "frozenVisualResource = YuJianCaptureButtonAssets.HOME_IDLE",
                    "frozenVisualResource = R.drawable.capture_button_main_v1",
                ),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ValueError, "HomeCameraButton"):
                cap.verify_home_binding(root, check_legacy_manifest=False)

    def test_negative_crystal_wrong_size_or_opaque_corner_or_pixel_drift_in_apk(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            source = ROOT / "recognition-ui/src/main/res/drawable-nodpi/r212_crystal.png"

            # 1) Wrong dimensions in source mode -> fail
            with self.assertRaises(ValueError):
                cap.verify_r212_crystal_identity(_make_png(239, 239, 6), packaged=False, source_path=source)

            # 2) Opaque outer corner in APK mode -> fail
            opaque_apk = tmp / "opaque.apk"
            with zipfile.ZipFile(opaque_apk, "w") as z:
                z.writestr("res/drawable-nodpi-v4/r212_crystal.png", _make_png(240, 240, 6, (10, 20, 30, 255)))
            with self.assertRaisesRegex(ValueError, "not transparent"):
                cap.verify_apk_r212_crystal(opaque_apk, source_path=source)

            # 3) Different pixels (transparent corners, wrong RGB) in APK mode -> fail
            drift_apk = tmp / "drift.apk"
            with zipfile.ZipFile(drift_apk, "w") as z:
                z.writestr("res/drawable-nodpi-v4/r212_crystal.png", _make_png(240, 240, 6, (0, 0, 0, 0)))
            with self.assertRaisesRegex(ValueError, "pixels differ"):
                cap.verify_apk_r212_crystal(drift_apk, source_path=source)

            # 4) Missing entry in APK -> fail
            missing_apk = tmp / "missing.apk"
            with zipfile.ZipFile(missing_apk, "w") as z:
                z.writestr("res/drawable-nodpi-v4/other.png", b"x")
            with self.assertRaisesRegex(ValueError, "expected one packaged raster"):
                cap.verify_apk_r212_crystal(missing_apk, source_path=source)

            # 5) Valid exact source PNG inside APK -> pass
            valid_apk = tmp / "valid.apk"
            with zipfile.ZipFile(valid_apk, "w") as z:
                z.writestr("res/drawable-nodpi-v4/r212_crystal.png", source.read_bytes())
            cap.verify_apk_r212_crystal(valid_apk, source_path=source)


if __name__ == "__main__":
    unittest.main()
