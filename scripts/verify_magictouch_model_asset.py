#!/usr/bin/env python3
"""Verify the pinned MagicTouch V2 source model and its packaged APK bytes."""

from __future__ import annotations

import hashlib
import io
import json
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets/models"
MODEL_NAME = "magic_touch_v2_int8.task"
MANIFEST_NAME = "magic_touch_v2_int8.manifest.json"
EXPECTED_BYTES = 30_525_312
EXPECTED_SHA256 = "38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03"
EXPECTED_MEMBERS = {
    "interactive_segmentation_decoder.int8.tflite": 2_268_000,
    "interactive_segmentation_encoder.int8.tflite": 28_256_696,
    "manifest.pb": 50,
    "metadata.pb": 12,
}


def verify_bytes(data: bytes, manifest: dict) -> None:
    actual_sha = hashlib.sha256(data).hexdigest()
    if len(data) != EXPECTED_BYTES or actual_sha != EXPECTED_SHA256:
        raise ValueError(
            f"model identity mismatch: bytes={len(data)} sha256={actual_sha}"
        )
    if manifest.get("bytes") != EXPECTED_BYTES or manifest.get("sha256") != EXPECTED_SHA256:
        raise ValueError("manifest bytes/SHA-256 do not match the pinned model")
    with zipfile.ZipFile(io.BytesIO(data)) as bundle:
        actual_members = {item.filename: item.file_size for item in bundle.infolist()}
        if actual_members != EXPECTED_MEMBERS:
            raise ValueError(f"task bundle members mismatch: {actual_members}")
        bundle_manifest = bundle.read("manifest.pb")
        expected_license_marker = b"\x0a\x0aGoogle LLC\x12\x18interactive_segmenter_v2\x1a\x0aApache 2.0"
        if expected_license_marker not in bundle_manifest:
            raise ValueError("task bundle manifest is missing Google/Apache-2.0 identity")


def verify_source() -> None:
    model_path = ASSETS / MODEL_NAME
    manifest_path = ASSETS / MANIFEST_NAME
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    verify_bytes(model_path.read_bytes(), manifest)
    app_gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
    runtime_gradle = (ROOT / "magictouch-runtime/build.gradle.kts").read_text(encoding="utf-8")
    if 'implementation("com.google.mediapipe:tasks-vision:1.3.0")' not in runtime_gradle:
        raise ValueError("MagicTouch Runtime must keep MediaPipe Tasks Vision pinned to 1.3.0")
    if 'implementation(project(":magictouch-runtime"))' not in app_gradle:
        raise ValueError("app must package the isolated MagicTouch Runtime module")
    if 'implementation("com.google.mediapipe:tasks-vision:' in app_gradle:
        raise ValueError("MediaPipe Tasks Vision must remain scoped to the isolated runtime module")
    if 'noCompress += "task"' not in app_gradle:
        raise ValueError(".task assets must remain uncompressed for AssetManager mmap")


def verify_apk(apk_path: Path) -> None:
    manifest = json.loads((ASSETS / MANIFEST_NAME).read_text(encoding="utf-8"))
    asset_path = f"assets/models/{MODEL_NAME}"
    with zipfile.ZipFile(apk_path) as apk:
        info = apk.getinfo(asset_path)
        if info.compress_type != zipfile.ZIP_STORED:
            raise ValueError(f"{asset_path} is compressed in APK; expected ZIP_STORED")
        verify_bytes(apk.read(asset_path), manifest)


def main() -> int:
    try:
        verify_source()
        if len(sys.argv) == 3 and sys.argv[1] == "--apk":
            verify_apk(Path(sys.argv[2]))
        elif len(sys.argv) != 1:
            raise ValueError("usage: verify_magictouch_model_asset.py [--apk PATH]")
    except (OSError, ValueError, json.JSONDecodeError, zipfile.BadZipFile) as error:
        print(f"MAGICTOUCH_MODEL_ASSET_VERIFY=FAIL: {error}", file=sys.stderr)
        return 1
    print("MAGICTOUCH_MODEL_ASSET_VERIFY=PASS")
    print(f"bytes={EXPECTED_BYTES}")
    print(f"sha256={EXPECTED_SHA256}")
    if len(sys.argv) == 3:
        print(f"apk={sys.argv[2]}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
