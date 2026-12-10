#!/usr/bin/env python3
"""Verify recognition assets packaged into the Aistudio Debug APK."""

from __future__ import annotations

import hashlib
import json
import sys
import zipfile
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))

from production_model_contract import (  # noqa: E402
    ANDROID_CLASS_MAP_FILE,
    ANDROID_METADATA_FILE,
    ANDROID_MODEL_FILE,
    ANDROID_SNAPSHOT_FILE,
    ANDROID_TENSOR_CONTRACT_FILE,
    ModelContractError,
    sha256_bytes,
    snapshot_summary,
    verify_model_snapshot,
)


def _read_entry(archive: zipfile.ZipFile, name: str) -> bytes:
    try:
        return archive.read(name)
    except KeyError as error:
        raise RuntimeError(f"APK_ASSET_MISSING: {name}") from error


def verify_packaged_apk(apk: Path) -> dict[str, Any]:
    if not apk.is_file() or apk.stat().st_size == 0:
        raise RuntimeError(f"APK_ASSET_MISSING: {apk}")

    entries = {
        "classifier": f"assets/{ANDROID_MODEL_FILE}",
        "model_metadata": f"assets/{ANDROID_METADATA_FILE}",
        "class_map": f"assets/{ANDROID_CLASS_MAP_FILE}",
        "tensor_contract": f"assets/{ANDROID_TENSOR_CONTRACT_FILE}",
        "model_snapshot": f"assets/{ANDROID_SNAPSHOT_FILE}",
        "detector": "assets/fish_detector_yolox_nano_v0_1.onnx",
        "detector_metadata": "assets/detector_metadata.json",
        "recognition_pipeline": "assets/recognition_pipeline_v1.json",
    }
    try:
        with zipfile.ZipFile(apk) as archive:
            payloads = {key: _read_entry(archive, path) for key, path in entries.items()}
    except zipfile.BadZipFile as error:
        raise RuntimeError(f"invalid APK archive: {apk}") from error

    snapshot = json.loads(payloads["model_snapshot"])
    model_trace = verify_model_snapshot(
        model=payloads["classifier"],
        metadata_bytes=payloads["model_metadata"],
        class_map_bytes=payloads["class_map"],
        tensor_contract_bytes=payloads["tensor_contract"],
        snapshot=snapshot,
    )

    detector_metadata = json.loads(payloads["detector_metadata"])
    detector_sha = hashlib.sha256(payloads["detector"]).hexdigest()
    if detector_metadata.get("onnx_sha256") != detector_sha:
        raise RuntimeError("APK detector metadata does not match packaged ONNX SHA")
    if int(detector_metadata.get("onnx_bytes") or 0) != len(payloads["detector"]):
        raise RuntimeError("APK detector metadata does not match packaged ONNX size")
    json.loads(payloads["recognition_pipeline"])

    return {
        "model": snapshot_summary(model_trace),
        "model_snapshot_sha256": sha256_bytes(payloads["model_snapshot"]),
        "detector_sha256": detector_sha,
    }


def main() -> int:
    apk = ROOT / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
    try:
        verification = verify_packaged_apk(apk)
    except (OSError, RuntimeError, ValueError, ModelContractError) as error:
        print(f"PACKAGED_RECOGNITION_ASSETS_FAIL: {error}", file=sys.stderr)
        return 1
    print("PACKAGED_RECOGNITION_ASSETS_PASS")
    print(f"apk={apk}")
    print(f"verification={json.dumps(verification, ensure_ascii=False, sort_keys=True)}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
