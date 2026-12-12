#!/usr/bin/env python3
"""Validate the isolated Android Runtime tensor evidence artifact."""

from __future__ import annotations

import argparse
import hashlib
import json
import math
from pathlib import Path
import struct


ANDROID_MAIN_SHA = "9b803e59dfc107c1da6f676346386dbe48b01dc1"
ANDROID_RUNTIME_SOURCE_SHA = "e8b05e5bf2bd95bdae74bba3d816eb68aefeaf0c"
FIXTURE_SHA256 = "9e8d67756076cd28d7c5ca76594aae75ee311cb6f2ff0965af554d2633afa3ee"
DETECTOR_SHA256 = "98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1"
CLASSIFIER_SHA256 = "29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18"
EXPECTED_SHAPES = {
    "detector-input": [1, 3, 416, 416],
    "detector-output": [1, 3549, 6],
    "classifier-input": [1, 3, 224, 224],
    "classifier-output": [1, 15],
}


def _sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def validate(directory: Path, expected_source_sha: str) -> dict:
    manifest_path = directory / "manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    if manifest.get("status") != "ANDROID_REAL_RUNTIME_TENSORS_EXPORTED":
        raise ValueError(f"Android inference did not complete: {manifest.get('status')}")
    if manifest.get("product_android_main_sha") != ANDROID_MAIN_SHA:
        raise ValueError("diagnostic candidate does not identify the frozen Android Main source")
    if manifest.get("product_android_runtime_source_sha") != ANDROID_RUNTIME_SOURCE_SHA:
        raise ValueError("diagnostic candidate does not identify the Android production Runtime source")
    if manifest.get("diagnostic_source_sha") != expected_source_sha:
        raise ValueError("instrumented APK source SHA does not match the dispatched ref")
    if manifest.get("workflow_source_sha") != expected_source_sha:
        raise ValueError("instrumentation argument source SHA does not match the dispatched ref")
    if manifest.get("fixture_photo_sha256") != FIXTURE_SHA256:
        raise ValueError("Android test used a different photo than the shared licensed fixture")
    if manifest.get("fixture_license") != "CC-BY-3.0":
        raise ValueError("controlled fixture license is missing")
    if manifest.get("original_photo_file_included") is not False or manifest.get("user_photo_or_tensor_included") is not False:
        raise ValueError("evidence manifest must exclude original/user photos")
    if manifest.get("controlled_fixture_pixels_included") is not True:
        raise ValueError("authorized controlled fixture pixels were not identified")

    runtime = manifest.get("android_runtime", {})
    if runtime.get("api_level") != 36 or "x86_64" not in runtime.get("supported_abis", []):
        raise ValueError("Android runtime evidence must identify API 36 with x86_64 ABI support")
    if runtime.get("execution_providers") != ["ONNX Runtime Android default CPU", "TensorFlow Lite CPU"]:
        raise ValueError("Android execution provider identity is incomplete")
    provider_configuration = runtime.get("execution_provider_configuration", {})
    if provider_configuration.get("onnxruntime_provider_selection") != "DEFAULT_CPU_NO_PROVIDER_OVERRIDE":
        raise ValueError("ONNX Runtime provider selection is not recorded")
    if provider_configuration.get("tflite_explicit_delegate") != "NONE":
        raise ValueError("TensorFlow Lite explicit delegate selection is not recorded")
    if provider_configuration.get("tflite_delegate_policy") != "INTERPRETER_OPTIONS_DEFAULT_CPU_PATH":
        raise ValueError("TensorFlow Lite default delegate policy is not recorded")

    models = manifest.get("models", {})
    if models.get("detector_sha256") != DETECTOR_SHA256 or models.get("classifier_sha256") != CLASSIFIER_SHA256:
        raise ValueError("Android production model identities do not match the frozen assets")
    if "1.29.0" not in models.get("detector_runtime", ""):
        raise ValueError("ONNX Runtime version was not captured")
    if "2.16.1" not in models.get("classifier_runtime", ""):
        raise ValueError("TensorFlow Lite version was not captured")
    if manifest.get("quality_gate", {}).get("status") != "READY":
        raise ValueError("production single-fish business gate did not return READY")
    if manifest.get("quality_gate", {}).get("classifier_eligible") is not True:
        raise ValueError("the production classifier gate did not admit the fixture")

    tensors = manifest.get("tensors", [])
    found_names = {item.get("name") for item in tensors if isinstance(item, dict)}
    if not set(EXPECTED_SHAPES).issubset(found_names):
        raise ValueError(f"full real Android tensors are incomplete: {sorted(found_names)}")
    validated_tensors = []
    records_by_name: dict[str, list[dict]] = {}
    for item in tensors:
        if not isinstance(item, dict):
            raise ValueError("tensor manifest contains a non-object entry")
        name = item.get("name")
        if name not in EXPECTED_SHAPES:
            raise ValueError(f"unexpected tensor name {name!r}")
        if item.get("shape") != EXPECTED_SHAPES[name]:
            raise ValueError(f"{name} shape mismatch: {item.get('shape')}")
        if item.get("dtype") != "float32" or item.get("byte_order") != "little":
            raise ValueError(f"{name} must be float32 little-endian")
        if item.get("finite_values") is not True:
            raise ValueError(f"{name} contains a non-finite value")
        filename = item.get("filename")
        if not isinstance(filename, str) or Path(filename).name != filename:
            raise ValueError(f"unsafe tensor artifact filename: {filename!r}")
        data = (directory / filename).read_bytes()
        expected_count = math.prod(EXPECTED_SHAPES[name])
        if len(data) != expected_count * 4 or item.get("byte_count") != len(data):
            raise ValueError(f"{name} tensor byte count does not match its shape")
        if item.get("sha256") != _sha256(data):
            raise ValueError(f"{name} tensor SHA-256 mismatch")
        if not all(math.isfinite(value[0]) for value in struct.iter_unpack("<f", data)):
            raise ValueError(f"{name} tensor has NaN or Infinity")
        records_by_name.setdefault(name, []).append(item)
        validated_tensors.append({"name": name, "sha256": item["sha256"], "shape": item["shape"], "byte_count": len(data)})

    classifier = manifest.get("classifier", {})
    latest_classifier_input = records_by_name["classifier-input"][-1]
    latest_classifier_output = records_by_name["classifier-output"][-1]
    if classifier.get("input_receipt_sha256") != latest_classifier_input.get("sha256"):
        raise ValueError("production classifier input receipt differs from the submitted tensor")
    if classifier.get("output_receipt_sha256") != latest_classifier_output.get("sha256"):
        raise ValueError("production classifier output receipt differs from the actual logits")
    top_k = classifier.get("top_k", [])
    if len(top_k) != 3:
        raise ValueError("the Android production classifier did not report Top-3")

    source_image = manifest.get("source_image", {})
    canonical = source_image.get("canonical_rgb", {})
    canonical_bytes = (directory / canonical["filename"]).read_bytes()
    if len(canonical_bytes) != canonical["width"] * canonical["height"] * 3:
        raise ValueError("Android canonical RGB8 pixel dimensions do not match its bytes")
    if canonical.get("pixel_format") != "RGB8" or canonical.get("row_stride_bytes") != canonical["width"] * 3:
        raise ValueError("Android canonical pixel format or row stride is invalid")
    if canonical.get("sha256") != _sha256(canonical_bytes):
        raise ValueError("Android canonical RGB8 SHA-256 mismatch")

    crop = classifier.get("crop_rgb")
    if not isinstance(crop, dict):
        raise ValueError("Android production crop RGB8 pixels were not exported")
    crop_bytes = (directory / crop["filename"]).read_bytes()
    if len(crop_bytes) != crop["width"] * crop["height"] * 3 or crop.get("sha256") != _sha256(crop_bytes):
        raise ValueError("Android production classifier crop RGB8 evidence is invalid")

    return {
        "valid": True,
        "status": manifest["status"],
        "diagnostic_source_sha": expected_source_sha,
        "product_android_main_sha": ANDROID_MAIN_SHA,
        "product_android_runtime_source_sha": ANDROID_RUNTIME_SOURCE_SHA,
        "android_runtime": runtime,
        "detector_count": len(manifest.get("detector", {}).get("detections", [])),
        "classifier_top_k": top_k,
        "canonical_rgb_sha256": canonical["sha256"],
        "tensor_records": validated_tensors,
        "controlled_fixture_photo_sha256": FIXTURE_SHA256,
        "original_photo_included": False,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", type=Path, required=True)
    parser.add_argument("--expected-source-sha", required=True)
    args = parser.parse_args()
    print(json.dumps(validate(args.directory, args.expected_source_sha), indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
