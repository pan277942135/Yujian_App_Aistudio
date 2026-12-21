#!/usr/bin/env python3
"""Positive and negative coverage for the acceptance APK content contract.

The gate must fail closed: a four-ABI APK, an APK without ARM64 libraries, an APK
that still carries training weights, a missing or tampered runtime model and a
duplicate model copy all have to be rejected.
"""

from __future__ import annotations

import hashlib
import importlib.util
import tempfile
import unittest
import zipfile
from pathlib import Path

MODULE_PATH = Path(__file__).resolve().parents[1] / "package_v21_build_only_apk.py"
SPEC = importlib.util.spec_from_file_location("acceptance_gate", MODULE_PATH)
gate = importlib.util.module_from_spec(SPEC)
assert SPEC.loader is not None
SPEC.loader.exec_module(gate)

SOURCE_SHA = "a" * 40
CLASSIFIER_BYTES = b"classifier-model-bytes"
TASK_BYTES = b"magic-touch-task-bytes"


def digest(payload: bytes) -> str:
    return hashlib.sha256(payload).hexdigest()


CONTRACT = {
    "application_id": "com.yujian.ai.uiv2",
    "expected_variant": "debug",
    "required_abis": ["arm64-v8a"],
    "forbidden_extensions": [".pth", ".pt", ".ckpt"],
    "forbidden_asset_prefixes": ["assets/models_", "assets/orb_v3/", "assets/transition_contracts/", "assets/home_normal/"],
    "forbidden_name_markers": ["best_ckpt", "state_dict", "torchscript", "confusion_matrix"],
    "model_binary_extensions": [".onnx", ".tflite", ".task"],
    "uncompressed_required_suffixes": [".task"],
    "required_assets": [
        {"path": "assets/fish_classifier.tflite", "sha256": digest(CLASSIFIER_BYTES)},
        {"path": "assets/models/magic_touch_v2_int8.task", "sha256": digest(TASK_BYTES)},
    ],
}


def write_apk(path: Path, entries: list[tuple[str, bytes, int]]) -> Path:
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
        for name, payload, compress_type in entries:
            info = zipfile.ZipInfo(name)
            info.compress_type = compress_type
            archive.writestr(info, payload)
    return path


def base_entries() -> list[tuple[str, bytes, int]]:
    return [
        ("lib/arm64-v8a/libwaterlight.so", b"arm64-native", zipfile.ZIP_DEFLATED),
        ("assets/fish_classifier.tflite", CLASSIFIER_BYTES, zipfile.ZIP_DEFLATED),
        ("assets/models/magic_touch_v2_int8.task", TASK_BYTES, zipfile.ZIP_STORED),
    ]


class AcceptanceContractTest(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def evaluate(self, entries, **overrides):
        apk = write_apk(self.tmp / "app-debug.apk", entries)
        kwargs = {
            "contract": CONTRACT,
            "application_id": "com.yujian.ai.uiv2",
            "version_code": "6",
            "version_name": "2.3.3",
            "signer_certs": ["b" * 64],
            "source_sha": SOURCE_SHA,
            "expected_source_sha": SOURCE_SHA,
        }
        kwargs.update(overrides)
        return gate.build_report(apk, **kwargs)

    def test_compliant_arm64_apk_passes(self) -> None:
        report, violations = self.evaluate(base_entries())
        self.assertEqual(violations, [])
        self.assertEqual(report["acceptance_contract"], "PASS")
        self.assertEqual(report["packaged_abis"], ["arm64-v8a"])

    def test_four_abi_apk_is_rejected(self) -> None:
        entries = base_entries() + [
            ("lib/armeabi-v7a/libwaterlight.so", b"arm32", zipfile.ZIP_DEFLATED),
            ("lib/x86/libwaterlight.so", b"x86", zipfile.ZIP_DEFLATED),
            ("lib/x86_64/libwaterlight.so", b"x86_64", zipfile.ZIP_DEFLATED),
        ]
        _, violations = self.evaluate(entries)
        self.assertTrue(any("packaged ABIs must be exactly" in item for item in violations), violations)

    def test_missing_arm64_native_library_is_rejected(self) -> None:
        entries = [item for item in base_entries() if not item[0].startswith("lib/")]
        entries.append(("lib/x86_64/libwaterlight.so", b"x64", zipfile.ZIP_DEFLATED))
        _, violations = self.evaluate(entries)
        self.assertTrue(any("no arm64-v8a native library" in item for item in violations), violations)

    def test_training_checkpoint_is_rejected(self) -> None:
        entries = base_entries() + [
            ("assets/models_DET_FISH_v0.3_best_ckpt.pth", b"pytorch", zipfile.ZIP_DEFLATED),
        ]
        _, violations = self.evaluate(entries)
        self.assertTrue(any("forbidden packaged file" in item for item in violations), violations)

    def test_torchscript_export_is_rejected(self) -> None:
        entries = base_entries() + [
            ("assets/export/model_torchscript.pt", b"torchscript", zipfile.ZIP_DEFLATED),
        ]
        _, violations = self.evaluate(entries)
        self.assertTrue(any("forbidden packaged file" in item for item in violations), violations)

    def test_mirrored_model_prefix_is_rejected(self) -> None:
        entries = base_entries() + [
            ("assets/models_MODEL_CROP_M1_v0.2_export_MODEL_CROP_M1_v0.2.tflite", b"dup", zipfile.ZIP_DEFLATED),
        ]
        _, violations = self.evaluate(entries)
        self.assertTrue(any("forbidden packaged file" in item for item in violations), violations)

    def test_missing_runtime_model_is_rejected(self) -> None:
        entries = [item for item in base_entries() if "task" not in item[0]]
        _, violations = self.evaluate(entries)
        self.assertTrue(any("required runtime asset missing" in item for item in violations), violations)

    def test_tampered_runtime_model_is_rejected(self) -> None:
        entries = [
            ("lib/arm64-v8a/libwaterlight.so", b"arm64-native", zipfile.ZIP_DEFLATED),
            ("assets/fish_classifier.tflite", b"tampered", zipfile.ZIP_DEFLATED),
            ("assets/models/magic_touch_v2_int8.task", TASK_BYTES, zipfile.ZIP_STORED),
        ]
        _, violations = self.evaluate(entries)
        self.assertTrue(any("required asset digest mismatch" in item for item in violations), violations)

    def test_compressed_task_asset_is_rejected(self) -> None:
        entries = [
            ("lib/arm64-v8a/libwaterlight.so", b"arm64-native", zipfile.ZIP_DEFLATED),
            ("assets/fish_classifier.tflite", CLASSIFIER_BYTES, zipfile.ZIP_DEFLATED),
            ("assets/models/magic_touch_v2_int8.task", TASK_BYTES, zipfile.ZIP_DEFLATED),
        ]
        _, violations = self.evaluate(entries)
        self.assertTrue(any("must stay uncompressed" in item for item in violations), violations)

    def test_legacy_orb_and_background_are_rejected(self) -> None:
        for name in ("assets/orb_v3/volume.bin", "assets/transition_contracts/old.json", "assets/home_normal/old.png"):
            _, violations = self.evaluate(base_entries() + [(name, b"legacy", zipfile.ZIP_DEFLATED)])
            self.assertTrue(any(name in item for item in violations), violations)

    def test_camera_and_kf00_are_not_forbidden(self) -> None:
        _, violations = self.evaluate(base_entries() + [
            ("assets/kf00/ag22/shaders/aqua_glass_v22.agsl", b"shader", zipfile.ZIP_DEFLATED),
            ("assets/shutter_ink/atlas.png", b"camera", zipfile.ZIP_DEFLATED),
        ])
        self.assertEqual(violations, [])

    def test_unexpected_model_binary_is_rejected(self) -> None:
        entries = base_entries() + [
            ("assets/extra_detector.onnx", b"extra", zipfile.ZIP_DEFLATED),
        ]
        _, violations = self.evaluate(entries)
        self.assertTrue(any("unexpected model binaries" in item for item in violations), violations)

    def test_unsigned_or_multi_signed_apk_is_rejected(self) -> None:
        _, violations = self.evaluate(base_entries(), signer_certs=[])
        self.assertTrue(any("signing certificate" in item for item in violations), violations)
        _, violations = self.evaluate(base_entries(), signer_certs=["b" * 64, "c" * 64])
        self.assertTrue(any("signing certificate" in item for item in violations), violations)

    def test_wrong_application_id_is_rejected(self) -> None:
        _, violations = self.evaluate(base_entries(), application_id="com.yujian.ai")
        self.assertTrue(any("unexpected application id" in item for item in violations), violations)

    def test_source_sha_mismatch_is_rejected(self) -> None:
        _, violations = self.evaluate(base_entries(), expected_source_sha="d" * 40)
        self.assertTrue(any("does not match checked-out HEAD" in item for item in violations), violations)


if __name__ == "__main__":
    unittest.main()
