#!/usr/bin/env python3
"""Package validated iOS model tensors and licensed fixture pixels for Android parity tests."""

from __future__ import annotations

import argparse
import hashlib
import json
import math
from pathlib import Path
import struct
import zipfile


PHOTO_SHA256 = "9e8d67756076cd28d7c5ca76594aae75ee311cb6f2ff0965af554d2633afa3ee"
DETECTOR_SHA256 = "98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1"
CLASSIFIER_SHA256 = "29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18"
DETECTOR_INPUT_SHAPE = [1, 3, 416, 416]
DETECTOR_OUTPUT_SHAPE = [1, 3549, 6]
CLASSIFIER_INPUT_SHAPE = [1, 3, 224, 224]
CLASSIFIER_OUTPUT_SHAPE = [1, 15]


def _sha256(contents: bytes) -> str:
    return hashlib.sha256(contents).hexdigest()


def _zip_json(archive: zipfile.ZipFile, name: str) -> dict:
    return json.loads(archive.read(name))


def _float_tensor(values: list[float], *, shape: list[int], expected_sha256: str, name: str) -> bytes:
    expected_count = math.prod(shape)
    if len(values) != expected_count or not all(math.isfinite(value) for value in values):
        raise ValueError(f"{name} values do not match the finite FLOAT32 shape {shape}")
    encoded = struct.pack(f"<{expected_count}f", *values)
    if _sha256(encoded) != expected_sha256:
        raise ValueError(f"{name} bytes do not match the iOS evidence tensor SHA")
    return encoded


def _read_tensor(directory: Path, name: str, shape: list[int], expected_sha256: str) -> bytes:
    path = directory / name
    data = path.read_bytes()
    if len(data) != math.prod(shape) * 4 or _sha256(data) != expected_sha256:
        raise ValueError(f"iOS input tensor artifact is invalid: {name}")
    return data


def _read_rgb(directory: Path, metadata: dict, *, name: str) -> bytes:
    if metadata.get("image_name") != name or metadata.get("pixel_format") != "RGB8":
        raise ValueError(f"iOS {name} is not an RGB8 image")
    if metadata.get("user_photo_included") is not False or metadata.get("controlled_test_pixels_included") is not True:
        raise ValueError(f"iOS {name} is not identified as controlled test pixels")
    path_name = metadata.get("filename")
    if not isinstance(path_name, str) or Path(path_name).name != path_name:
        raise ValueError(f"unsafe iOS RGB8 artifact filename: {path_name!r}")
    data = (directory / path_name).read_bytes()
    width, height = metadata.get("width"), metadata.get("height")
    if not isinstance(width, int) or not isinstance(height, int) or width <= 0 or height <= 0:
        raise ValueError(f"iOS {name} dimensions are invalid")
    if metadata.get("row_stride_bytes") != width * 3 or len(data) != width * height * 3:
        raise ValueError(f"iOS {name} byte layout does not match its dimensions")
    if metadata.get("byte_count") != len(data) or metadata.get("sha256") != _sha256(data):
        raise ValueError(f"iOS {name} bytes do not match their pixel manifest")
    return data


def export_ios_reference(
    *,
    evidence_zip: Path,
    tensor_directory: Path,
    image_directory: Path,
    output_directory: Path,
    expected_source_sha: str,
) -> dict:
    with zipfile.ZipFile(evidence_zip) as archive:
        evidence = _zip_json(archive, "manifest.json")
        model_identity = _zip_json(archive, "model_identity.json")
        detector = _zip_json(archive, "detector_summary.json")
        classifier = _zip_json(archive, "classifier_summary.json")
        bbox = _zip_json(archive, "bbox_contract.json")

    if evidence.get("source_sha") != expected_source_sha:
        raise ValueError("iOS evidence source SHA does not match the expected source SHA")
    if evidence.get("photo_sha256") != PHOTO_SHA256:
        raise ValueError("iOS evidence does not use the authorized parity photo SHA")
    privacy = evidence.get("privacy", {})
    if privacy.get("original_photo_included") is not False or privacy.get("photo_tensor_included") is not False:
        raise ValueError("iOS source evidence must exclude original photo and its tensors")
    if model_identity.get("detector", {}).get("model_id") != "DET_FISH_v0.3":
        raise ValueError("iOS detector model ID does not match the frozen contract")
    if model_identity.get("detector", {}).get("sha256") != DETECTOR_SHA256:
        raise ValueError("iOS detector model SHA does not match the frozen contract")
    if model_identity.get("classifier", {}).get("model_id") != "MODEL_CROP_M1_v0.2":
        raise ValueError("iOS classifier model ID does not match the frozen contract")
    if model_identity.get("classifier", {}).get("sha256") != CLASSIFIER_SHA256:
        raise ValueError("iOS classifier model SHA does not match the frozen contract")
    for summary, model_sha, input_shape, output_shape, name in (
        (detector, DETECTOR_SHA256, DETECTOR_INPUT_SHAPE, DETECTOR_OUTPUT_SHAPE, "detector"),
        (classifier, CLASSIFIER_SHA256, CLASSIFIER_INPUT_SHAPE, CLASSIFIER_OUTPUT_SHAPE, "classifier"),
    ):
        if summary.get("model_sha256") != model_sha:
            raise ValueError(f"iOS {name} model SHA does not match the frozen contract")
        if summary.get("input_tensor_shape") != input_shape or summary.get("output_tensor_shape") != output_shape:
            raise ValueError(f"iOS {name} tensor shape does not match the frozen contract")

    source_tensors = {
        "detector-input.f32le": _read_tensor(
            tensor_directory, "detector-input.f32le", DETECTOR_INPUT_SHAPE, detector["input_tensor_sha256"]
        ),
        "classifier-input.f32le": _read_tensor(
            tensor_directory, "classifier-input.f32le", CLASSIFIER_INPUT_SHAPE, classifier["input_tensor_sha256"]
        ),
        "detector-output.f32le": _float_tensor(
            detector.get("raw_output_values", []),
            shape=DETECTOR_OUTPUT_SHAPE,
            expected_sha256=detector["output_tensor_sha256"],
            name="detector output",
        ),
        "classifier-output.f32le": _float_tensor(
            classifier.get("output_logits", []),
            shape=CLASSIFIER_OUTPUT_SHAPE,
            expected_sha256=classifier["output_tensor_sha256"],
            name="classifier output",
        ),
    }

    pixel_manifest = json.loads((image_directory / "pixel-image-manifest.json").read_text(encoding="utf-8"))
    if pixel_manifest.get("source_sha") != expected_source_sha or pixel_manifest.get("photo_sha256") != PHOTO_SHA256:
        raise ValueError("iOS pixel evidence source/photo identity does not match the model evidence")
    images = {item.get("image_name"): item for item in pixel_manifest.get("images", [])}
    canonical_metadata = images.get("canonical-rgb")
    crop_metadata = images.get("classifier-crop-rgb")
    if not canonical_metadata or not crop_metadata:
        raise ValueError("iOS evidence is missing canonical RGB or classifier crop pixels")
    canonical_rgb = _read_rgb(
        image_directory, canonical_metadata, name="canonical-rgb",
    )
    crop_rgb = _read_rgb(
        image_directory, crop_metadata, name="classifier-crop-rgb",
    )
    crop_bounds = crop_metadata.get("attributes", {}).get("pixel_bounds_left_top_right_bottom")
    if not isinstance(crop_bounds, list) or len(crop_bounds) != 4 or not all(isinstance(value, int) for value in crop_bounds):
        raise ValueError("iOS classifier crop is missing exact half-open pixel bounds")
    left, top, right, bottom = crop_bounds
    if not (0 <= left < right <= canonical_metadata["width"] and 0 <= top < bottom <= canonical_metadata["height"]):
        raise ValueError("iOS classifier crop pixel bounds fall outside canonical pixels")
    if crop_metadata["width"] != right - left or crop_metadata["height"] != bottom - top:
        raise ValueError("iOS raw crop dimensions do not match its exact pixel bounds")

    output_directory.mkdir(parents=True, exist_ok=True)
    payloads = {
        **source_tensors,
        "canonical-rgb.rgb8": canonical_rgb,
        "classifier-crop-rgb.rgb8": crop_rgb,
    }
    files = {}
    for filename, data in payloads.items():
        (output_directory / filename).write_bytes(data)
        files[filename] = {"byte_count": len(data), "sha256": _sha256(data)}

    manifest = {
        "schema_version": 1,
        "evidence_type": "IOS_MODEL_REFERENCE",
        "source_sha": expected_source_sha,
        "photo_sha256": PHOTO_SHA256,
        "original_photo_included": False,
        "user_photo_or_tensor_included": False,
        "detector_model_id": "DET_FISH_v0.3",
        "detector_model_sha256": DETECTOR_SHA256,
        "classifier_model_id": "MODEL_CROP_M1_v0.2",
        "classifier_model_sha256": CLASSIFIER_SHA256,
        "runtime_version": model_identity.get("runtime_version"),
        "detector_runtime": "ONNX Runtime Objective-C 1.29.0",
        "classifier_runtime": classifier.get("runtime"),
        "source_width": canonical_metadata["width"],
        "source_height": canonical_metadata["height"],
        "canonical_rgb_filename": "canonical-rgb.rgb8",
        "canonical_rgb_sha256": files["canonical-rgb.rgb8"]["sha256"],
        "classifier_crop_rgb_filename": "classifier-crop-rgb.rgb8",
        "classifier_crop_rgb_sha256": files["classifier-crop-rgb.rgb8"]["sha256"],
        "classifier_crop_width": crop_metadata["width"],
        "classifier_crop_height": crop_metadata["height"],
        "classifier_crop_pixel_bounds_left_top_right_bottom": crop_bounds,
        "classifier_crop_bbox_xyxy_normalized_top_left": bbox["classifier_crop_bbox_xyxy_normalized_top_left"],
        "primary_bbox_xyxy_normalized_top_left": bbox["primary_bbox_xyxy_normalized_top_left"],
        "single_fish_status": bbox["status"],
        "classifier_eligible": bbox["classifier_eligible"],
        "detector_selected_orientation": detector["selected_orientation"],
        "detector_input_filename": "detector-input.f32le",
        "detector_input_shape": DETECTOR_INPUT_SHAPE,
        "detector_input_sha256": files["detector-input.f32le"]["sha256"],
        "detector_output_filename": "detector-output.f32le",
        "detector_output_shape": DETECTOR_OUTPUT_SHAPE,
        "detector_output_sha256": files["detector-output.f32le"]["sha256"],
        "ios_detections": detector.get("detections", []),
        "classifier_input_filename": "classifier-input.f32le",
        "classifier_input_shape": CLASSIFIER_INPUT_SHAPE,
        "classifier_input_sha256": files["classifier-input.f32le"]["sha256"],
        "classifier_output_filename": "classifier-output.f32le",
        "classifier_output_shape": CLASSIFIER_OUTPUT_SHAPE,
        "classifier_output_sha256": files["classifier-output.f32le"]["sha256"],
        "classifier_top_3": classifier.get("predictions_top_k", []),
        "files": files,
    }
    manifest_path = output_directory / "reference-manifest.json"
    manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    return manifest


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--evidence-zip", type=Path, required=True)
    parser.add_argument("--tensor-directory", type=Path, required=True)
    parser.add_argument("--image-directory", type=Path, required=True)
    parser.add_argument("--output-directory", type=Path, required=True)
    parser.add_argument("--expected-source-sha", required=True)
    args = parser.parse_args()
    manifest = export_ios_reference(
        evidence_zip=args.evidence_zip,
        tensor_directory=args.tensor_directory,
        image_directory=args.image_directory,
        output_directory=args.output_directory,
        expected_source_sha=args.expected_source_sha,
    )
    print(json.dumps({"status": "IOS_REFERENCE_EXPORTED", "source_sha": manifest["source_sha"],
                      "photo_sha256": manifest["photo_sha256"], "files": manifest["files"]}, indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
