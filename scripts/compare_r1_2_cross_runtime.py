#!/usr/bin/env python3
"""Compare the real Android diagnostic runtime with tensors emitted by the iOS app."""

from __future__ import annotations

import argparse
import hashlib
import json
import math
from pathlib import Path
import struct


ANDROID_MAIN_SHA = "4250c595bd4668c5cc78a9c812754a23306990a4"
ANDROID_RUNTIME_SOURCE_SHA = "e8b05e5bf2bd95bdae74bba3d816eb68aefeaf0c"
PHOTO_SHA256 = "9e8d67756076cd28d7c5ca76594aae75ee311cb6f2ff0965af554d2633afa3ee"
DETECTOR_SHA256 = "98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1"
CLASSIFIER_SHA256 = "29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18"
SHAPES = {
    "detector-input": [1, 3, 416, 416],
    "detector-output": [1, 3549, 6],
    "classifier-input": [1, 3, 224, 224],
    "classifier-output": [1, 15],
}
THRESHOLDS = {
    "detector_input": {"max_absolute_difference": 1.0, "mean_absolute_difference": 0.1,
                       "cosine_similarity_min": 0.99999},
    "detector_output": {"max_absolute_difference": 0.005, "mean_absolute_difference": 0.0001,
                        "cosine_similarity_min": 0.9999},
    "classifier_input": {"max_absolute_difference": 0.02, "mean_absolute_difference": 0.005,
                         "cosine_similarity_min": 0.999},
    "classifier_output": {"max_absolute_difference": 0.01, "mean_absolute_difference": 0.001,
                          "cosine_similarity_min": 0.9999},
    "bbox_iou_min": 0.99,
    "rgb8_max_absolute_difference": 0,
    "top_k_order_equal": True,
}


def _sha256(contents: bytes) -> str:
    return hashlib.sha256(contents).hexdigest()


def byte_metrics(reference: bytes, observed: bytes) -> dict:
    common = min(len(reference), len(observed))
    deltas = [abs(left - right) for left, right in zip(reference[:common], observed[:common], strict=True)]
    if len(reference) != len(observed):
        deltas.extend([255] * abs(len(reference) - len(observed)))
    padded_reference = reference + bytes(max(0, len(observed) - len(reference)))
    padded_observed = observed + bytes(max(0, len(reference) - len(observed)))
    pixel_count = max(len(reference), len(observed)) // 3
    different_pixels = sum(
        any(padded_reference[offset + channel] != padded_observed[offset + channel] for channel in range(3))
        for offset in range(0, pixel_count * 3, 3)
    )
    return {
        "reference_byte_count": len(reference),
        "observed_byte_count": len(observed),
        "same_length": len(reference) == len(observed),
        "pixel_count": pixel_count,
        "different_pixels": different_pixels,
        "different_bytes": sum(value != 0 for value in deltas),
        "max_absolute_difference": max(deltas, default=0),
        "mean_absolute_difference": math.fsum(deltas) / len(deltas) if deltas else 0.0,
        "reference_sha256": _sha256(reference),
        "observed_sha256": _sha256(observed),
        "sha256_equal": reference == observed,
    }


def float_metrics(reference: list[float], observed: list[float]) -> dict:
    if len(reference) != len(observed):
        raise ValueError("tensor float arrays have different element counts")
    if not all(math.isfinite(value) for value in reference + observed):
        raise ValueError("tensor float arrays must be finite")
    deltas = [abs(left - right) for left, right in zip(reference, observed, strict=True)]
    reference_norm = math.sqrt(math.fsum(value * value for value in reference))
    observed_norm = math.sqrt(math.fsum(value * value for value in observed))
    if reference_norm == 0 or observed_norm == 0:
        cosine = 1.0 if reference == observed else 0.0
    else:
        cosine = math.fsum(left * right for left, right in zip(reference, observed, strict=True)) / (
            reference_norm * observed_norm
        )
    reference_bytes = struct.pack(f"<{len(reference)}f", *reference)
    observed_bytes = struct.pack(f"<{len(observed)}f", *observed)
    return {
        "element_count": len(deltas),
        "max_absolute_difference": max(deltas, default=0.0),
        "mean_absolute_difference": math.fsum(deltas) / len(deltas) if deltas else 0.0,
        "cosine_similarity": cosine,
        "reference_sha256": _sha256(reference_bytes),
        "observed_sha256": _sha256(observed_bytes),
        "sha256_equal": reference_bytes == observed_bytes,
    }


def passes(metrics: dict, thresholds: dict) -> bool:
    return (
        metrics.get("max_absolute_difference", math.inf) <= thresholds["max_absolute_difference"]
        and metrics.get("mean_absolute_difference", math.inf) <= thresholds["mean_absolute_difference"]
        and metrics.get("cosine_similarity", -math.inf) >= thresholds["cosine_similarity_min"]
    )


def bbox_iou(first: list[float], second: list[float]) -> float:
    if len(first) != 4 or len(second) != 4:
        raise ValueError("BBOX must have four normalized XYXY coordinates")
    left = max(first[0], second[0])
    top = max(first[1], second[1])
    right = min(first[2], second[2])
    bottom = min(first[3], second[3])
    intersection = max(0.0, right - left) * max(0.0, bottom - top)
    area_first = max(0.0, first[2] - first[0]) * max(0.0, first[3] - first[1])
    area_second = max(0.0, second[2] - second[0]) * max(0.0, second[3] - second[1])
    union = area_first + area_second - intersection
    return intersection / union if union > 0 else 0.0


def _load_json(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def _float_file(path: Path, shape: list[int]) -> list[float]:
    data = path.read_bytes()
    if len(data) != math.prod(shape) * 4:
        raise ValueError(f"{path.name} byte count does not match shape {shape}")
    values = [item[0] for item in struct.iter_unpack("<f", data)]
    if not all(math.isfinite(value) for value in values):
        raise ValueError(f"{path.name} contains NaN or Infinity")
    return values


def _cross_runtime_file(directory: Path, manifest: dict, filename: str) -> bytes:
    records = manifest.get("cross_runtime", {}).get("files", {})
    record = records.get(filename)
    if not isinstance(record, dict):
        raise ValueError(f"Android same-input evidence is missing its file record: {filename}")
    data = (directory / filename).read_bytes()
    if record.get("byte_count") != len(data) or record.get("sha256") != _sha256(data):
        raise ValueError(f"Android same-input artifact integrity check failed: {filename}")
    return data


def detector_preprocessing_metrics(
    android_directory: Path,
    android_manifest: dict,
    ios_reference_directory: Path,
    ios_reference: dict,
) -> dict:
    """Compare E02 after Android preprocesses the exact iOS Canonical RGB8 pixels."""
    cross_runtime = android_manifest.get("cross_runtime")
    if not isinstance(cross_runtime, dict) or cross_runtime.get("detector_input_source") != "IOS_CANONICAL_RGB8":
        raise ValueError("E02 evidence must use the iOS Canonical RGB8 pixels as its fixed input")
    if cross_runtime.get("detector_preprocess_orientation") != ios_reference.get("detector_selected_orientation"):
        raise ValueError("E02 Android and iOS detector preprocessing orientations differ")

    filename = "android-detector-input-from-ios-canonical.f32le"
    if cross_runtime.get("detector_input_from_ios_canonical_file") != filename:
        raise ValueError("E02 evidence is missing the Android detector tensor from iOS Canonical RGB8")
    android_bytes = _cross_runtime_file(android_directory, android_manifest, filename)
    android_values = [item[0] for item in struct.iter_unpack("<f", android_bytes)]
    if len(android_values) != math.prod(SHAPES["detector-input"]) or not all(math.isfinite(value) for value in android_values):
        raise ValueError("E02 Android detector tensor has an invalid shape or non-finite values")

    ios_filename = ios_reference.get("detector_input_filename")
    if not isinstance(ios_filename, str) or Path(ios_filename).name != ios_filename:
        raise ValueError("E02 iOS detector tensor filename is invalid")
    ios_values = _float_file(ios_reference_directory / ios_filename, SHAPES["detector-input"])
    return float_metrics(ios_values, android_values)


def classifier_preprocessing_metrics(
    android_directory: Path,
    android_manifest: dict,
    ios_reference_directory: Path,
    ios_reference: dict,
) -> dict:
    """Compare E06 after Android preprocesses the exact iOS classifier-crop RGB8 pixels."""
    cross_runtime = android_manifest.get("cross_runtime")
    if not isinstance(cross_runtime, dict) or cross_runtime.get("classifier_input_source") != "IOS_CLASSIFIER_CROP_RGB8":
        raise ValueError("E06 evidence must use the iOS classifier-crop RGB8 pixels as its fixed input")

    filename = "android-classifier-input-from-ios-crop.f32le"
    if cross_runtime.get("classifier_input_from_ios_crop_file") != filename:
        raise ValueError("E06 evidence is missing the Android classifier tensor from iOS crop RGB8")
    ios_crop_filename = ios_reference.get("classifier_crop_rgb_filename")
    if not isinstance(ios_crop_filename, str) or Path(ios_crop_filename).name != ios_crop_filename:
        raise ValueError("E06 iOS classifier-crop RGB8 filename is invalid")
    ios_crop = (ios_reference_directory / ios_crop_filename).read_bytes()
    if cross_runtime.get("classifier_input_crop_sha256") != _sha256(ios_crop):
        raise ValueError("E06 Android preprocessing input does not bind the iOS classifier-crop RGB8 SHA")

    android_bytes = _cross_runtime_file(android_directory, android_manifest, filename)
    android_values = [item[0] for item in struct.iter_unpack("<f", android_bytes)]
    if len(android_values) != math.prod(SHAPES["classifier-input"]) or not all(math.isfinite(value) for value in android_values):
        raise ValueError("E06 Android classifier tensor has an invalid shape or non-finite values")

    ios_filename = ios_reference.get("classifier_input_filename")
    if not isinstance(ios_filename, str) or Path(ios_filename).name != ios_filename:
        raise ValueError("E06 iOS classifier tensor filename is invalid")
    ios_values = _float_file(ios_reference_directory / ios_filename, SHAPES["classifier-input"])
    return float_metrics(ios_values, android_values)


def _selected_tensor(manifest: dict, name: str, orientation: str | None = None) -> dict:
    rows = [item for item in manifest.get("tensors", []) if item.get("name") == name]
    if orientation is not None:
        selected = [item for item in rows if item.get("orientation_attempt") == orientation]
        if selected:
            rows = selected
    if not rows:
        raise ValueError(f"Android runtime evidence is missing {name}")
    return rows[-1]


def _find_detection(detections: list[dict], bbox: list[float]) -> tuple[dict | None, float]:
    if not detections:
        return None, 0.0
    best = max(detections, key=lambda item: bbox_iou(item["bbox_xyxy_normalized_top_left"], bbox))
    return best, bbox_iou(best["bbox_xyxy_normalized_top_left"], bbox)


def validate_reference_lineage(android: dict, ios: dict) -> str:
    ios_source = ios.get("source_sha")
    if not isinstance(ios_source, str) or len(ios_source) != 40:
        raise ValueError("iOS reference source SHA is missing")
    android_reference = android.get("ios_reference")
    if not isinstance(android_reference, dict):
        raise ValueError("Android evidence did not capture the bundled iOS reference")
    cross_runtime = android.get("cross_runtime")
    if not isinstance(cross_runtime, dict):
        raise ValueError("Android evidence is missing same-tensor runtime lineage")
    if android_reference.get("source_sha") != ios_source:
        raise ValueError("Android evidence does not bind the supplied iOS reference source SHA")
    if cross_runtime.get("ios_source_sha") != ios_source:
        raise ValueError("same-tensor Android evidence does not bind the supplied iOS source SHA")
    return ios_source


def compare(android_directory: Path, ios_reference_directory: Path) -> dict:
    android = _load_json(android_directory / "manifest.json")
    ios = _load_json(ios_reference_directory / "reference-manifest.json")
    runtime = android.get("android_runtime", {})
    models = android.get("models", {})
    if android.get("product_android_main_sha") != ANDROID_MAIN_SHA:
        raise ValueError("Android evidence is not based on the frozen Android Main commit")
    if android.get("product_android_runtime_source_sha") != ANDROID_RUNTIME_SOURCE_SHA:
        raise ValueError("Android evidence does not identify the production Runtime source commit")
    if ios.get("evidence_type") != "IOS_MODEL_REFERENCE":
        raise ValueError("iOS reference has an invalid evidence type")
    if android.get("fixture_photo_sha256") != PHOTO_SHA256 or ios.get("photo_sha256") != PHOTO_SHA256:
        raise ValueError("Android and iOS did not use the same authorized photo SHA")
    if models.get("detector_sha256") != DETECTOR_SHA256 or ios.get("detector_model_sha256") != DETECTOR_SHA256:
        raise ValueError("Detector model SHA differs from the frozen contract")
    if models.get("classifier_sha256") != CLASSIFIER_SHA256 or ios.get("classifier_model_sha256") != CLASSIFIER_SHA256:
        raise ValueError("Classifier model SHA differs from the frozen contract")
    if runtime.get("api_level") != 36 or "x86_64" not in runtime.get("supported_abis", []):
        raise ValueError("Android evidence must identify API 36 and x86_64")

    android_source = android.get("diagnostic_source_sha")
    if not isinstance(android_source, str) or len(android_source) != 40:
        raise ValueError("Android diagnostic source SHA is missing")
    if android.get("status") != "ANDROID_REAL_RUNTIME_TENSORS_EXPORTED":
        raise ValueError("Android production inference evidence is incomplete")
    if android.get("quality_gate", {}).get("status") != "READY":
        raise ValueError("Android end-to-end single-fish result did not reach READY")

    ios_source = validate_reference_lineage(android, ios)
    ios_orientation = ios["detector_selected_orientation"]
    tensors = android.get("tensors", [])
    android_images = android.get("source_image", {}).get("canonical_rgb", {})
    android_canonical = (android_directory / android_images["filename"]).read_bytes()
    ios_canonical = (ios_reference_directory / ios["canonical_rgb_filename"]).read_bytes()
    if android_images.get("width") != ios["source_width"] or android_images.get("height") != ios["source_height"]:
        canonical_shapes_equal = False
    else:
        canonical_shapes_equal = True
    canonical_metrics = byte_metrics(ios_canonical, android_canonical)
    e01_pass = canonical_shapes_equal and canonical_metrics["sha256_equal"]

    e02_metrics = detector_preprocessing_metrics(android_directory, android, ios_reference_directory, ios)
    e02_pass = passes(e02_metrics, THRESHOLDS["detector_input"])

    detector_reference_output = _float_file(ios_reference_directory / ios["detector_output_filename"], SHAPES["detector-output"])
    _cross_runtime_file(android_directory, android, "android-detector-output-from-ios-input.f32le")
    android_detector_same_input = _float_file(android_directory / "android-detector-output-from-ios-input.f32le", SHAPES["detector-output"])
    e03_metrics = float_metrics(detector_reference_output, android_detector_same_input)
    e03_pass = passes(e03_metrics, THRESHOLDS["detector_output"])

    _cross_runtime_file(android_directory, android, "android-decoded-ios-detector-output.json")
    e04_json = _load_json(android_directory / "android-decoded-ios-detector-output.json")
    e04_android_detections = e04_json.get("detections", [])
    e04_ios_detections = ios.get("ios_detections", [])
    e04_iou = 0.0
    if len(e04_android_detections) == len(e04_ios_detections) and e04_ios_detections:
        overlap_scores = [
            max(bbox_iou(android_item["bbox_xyxy_normalized_top_left"], ios_item["bbox_xyxy_normalized_top_left"])
                for android_item in e04_android_detections)
            for ios_item in e04_ios_detections
        ]
        e04_iou = min(overlap_scores, default=0.0)
    e04_pass = len(e04_android_detections) == len(e04_ios_detections) and e04_iou >= THRESHOLDS["bbox_iou_min"]

    android_crop = _cross_runtime_file(android_directory, android, "android-crop-from-ios-canonical.rgb8")
    ios_crop = (ios_reference_directory / ios["classifier_crop_rgb_filename"]).read_bytes()
    android_crop_bounds = android.get("cross_runtime", {}).get("crop_pixel_bounds_left_top_right_bottom")
    ios_crop_bounds = ios["classifier_crop_pixel_bounds_left_top_right_bottom"]
    e05_metrics = byte_metrics(ios_crop, android_crop)
    e05_pass = android_crop_bounds == ios_crop_bounds and e05_metrics["sha256_equal"]

    e06_metrics = classifier_preprocessing_metrics(android_directory, android, ios_reference_directory, ios)
    e06_pass = passes(e06_metrics, THRESHOLDS["classifier_input"])

    ios_classifier_output = _float_file(ios_reference_directory / ios["classifier_output_filename"], SHAPES["classifier-output"])
    _cross_runtime_file(android_directory, android, "android-classifier-output-from-ios-input.f32le")
    android_classifier_same_input = _float_file(android_directory / "android-classifier-output-from-ios-input.f32le", SHAPES["classifier-output"])
    e07_metrics = float_metrics(ios_classifier_output, android_classifier_same_input)
    e07_pass = passes(e07_metrics, THRESHOLDS["classifier_output"])

    android_detector_output = _selected_tensor(android, "detector-output", android.get("detector", {}).get("selected_orientation"))
    android_detector_output_values = _float_file(android_directory / android_detector_output["filename"], SHAPES["detector-output"])
    ios_detector_output_values = _float_file(ios_reference_directory / ios["detector_output_filename"], SHAPES["detector-output"])
    e08_detector_metrics = float_metrics(ios_detector_output_values, android_detector_output_values)
    e08_detector_pass = passes(e08_detector_metrics, THRESHOLDS["detector_output"])
    android_classifier_output = _selected_tensor(android, "classifier-output")
    android_classifier_output_values = _float_file(android_directory / android_classifier_output["filename"], SHAPES["classifier-output"])
    e08_classifier_metrics = float_metrics(ios_classifier_output, android_classifier_output_values)
    e08_classifier_pass = passes(e08_classifier_metrics, THRESHOLDS["classifier_output"])

    android_detections = android.get("detector", {}).get("detections", [])
    ios_primary_bbox = ios.get("primary_bbox_xyxy_normalized_top_left", [])
    android_primary, e08_bbox_iou = _find_detection(android_detections, ios_primary_bbox) if len(ios_primary_bbox) == 4 else (None, 0.0)
    android_top3 = [item.get("species_key") for item in android.get("classifier", {}).get("top_k", [])]
    ios_top3 = [item.get("species_key") for item in ios.get("classifier_top_3", [])]
    statuses_equal = android.get("quality_gate", {}).get("status", "").lower() == ios.get("single_fish_status", "").lower()
    e08_pass = (
        e08_detector_pass and e08_classifier_pass and len(android_detections) == len(ios.get("ios_detections", []))
        and e08_bbox_iou >= THRESHOLDS["bbox_iou_min"] and android_top3 == ios_top3 and statuses_equal
    )

    e03_e07_same_input_pass = e03_pass and e07_pass
    experiment_results = {
        "E01_same_photo_canonical_rgb": {
            "pass": e01_pass, "same_dimensions": canonical_shapes_equal, **canonical_metrics,
            "thresholds": {"pixel_sha256_equal": True, "max_absolute_difference": 0},
        },
        "E02_same_canonical_rgb_detector_preprocessing": {
            "pass": e02_pass, "metrics": e02_metrics, "thresholds": THRESHOLDS["detector_input"],
            "fixed_input": "iOS Canonical RGB8 reconstituted in an Android sRGB Bitmap",
            "android_orientation": android["cross_runtime"]["detector_preprocess_orientation"],
            "ios_orientation": ios_orientation,
        },
        "E03_same_detector_tensor_onnx_runtime": {
            "pass": e03_pass, "metrics": e03_metrics, "thresholds": THRESHOLDS["detector_output"],
        },
        "E04_same_detector_raw_output_postprocess": {
            "pass": e04_pass, "android_detection_count": len(e04_android_detections),
            "ios_detection_count": len(e04_ios_detections), "minimum_matched_bbox_iou": e04_iou,
            "thresholds": {"detection_count_equal": True, "bbox_iou_min": THRESHOLDS["bbox_iou_min"]},
        },
        "E05_same_canonical_pixels_and_classifier_crop_bbox": {
            "pass": e05_pass, "pixel_bounds_equal": android_crop_bounds == ios_crop_bounds,
            "android_pixel_bounds": android_crop_bounds, "ios_pixel_bounds": ios_crop_bounds,
            "metrics": e05_metrics, "thresholds": {"rgb8_sha256_equal": True, "max_absolute_difference": 0},
        },
        "E06_same_classifier_crop_android_preprocessing": {
            "pass": e06_pass, "metrics": e06_metrics, "thresholds": THRESHOLDS["classifier_input"],
        },
        "E07_same_classifier_tensor_tflite_runtime": {
            "pass": e07_pass, "metrics": e07_metrics, "thresholds": THRESHOLDS["classifier_output"],
        },
        "E08_independent_full_pipeline": {
            "pass": e08_pass, "detector_output_pass": e08_detector_pass,
            "classifier_output_pass": e08_classifier_pass, "bbox_iou": e08_bbox_iou,
            "android_detection_count": len(android_detections),
            "ios_detection_count": len(ios.get("ios_detections", [])),
            "android_status": android.get("quality_gate", {}).get("status"),
            "ios_status": ios.get("single_fish_status"), "statuses_equal": statuses_equal,
            "android_top_3_species_keys": android_top3, "ios_top_3_species_keys": ios_top3,
            "top_3_order_equal": android_top3 == ios_top3,
            "detector_output_metrics": e08_detector_metrics,
            "classifier_output_metrics": e08_classifier_metrics,
            "thresholds": {"detector_output": THRESHOLDS["detector_output"],
                           "classifier_output": THRESHOLDS["classifier_output"],
                           "bbox_iou_min": THRESHOLDS["bbox_iou_min"],
                           "top_k_order_equal": True},
        },
    }
    all_pass = all(item["pass"] for item in experiment_results.values())
    same_model = models.get("detector_sha256") == ios.get("detector_model_sha256") and models.get("classifier_sha256") == ios.get("classifier_model_sha256")
    return {
        "schema_version": 1,
        "evidence_type": "ANDROID_IOS_RUNTIME_PARITY_DIAGNOSTIC",
        "status": "ANDROID_IOS_RUNTIME_PARITY_PASS" if all_pass and same_model else "ANDROID_IOS_RUNTIME_PARITY_FAIL",
        "same_tensor_runtime_status": "SAME_TENSOR_RUNTIME_PARITY_PASS" if e03_e07_same_input_pass and same_model else "SAME_TENSOR_RUNTIME_PARITY_FAIL",
        "model_reference_status": "SAME_MODEL_AS_FROZEN_CONTRACT" if same_model else "MODEL_IDENTITY_INVALID",
        "android_product_main_sha": ANDROID_MAIN_SHA,
        "android_runtime_source_sha": ANDROID_RUNTIME_SOURCE_SHA,
        "android_diagnostic_source_sha": android_source,
        "ios_source_sha": ios_source,
        "photo_sha256": PHOTO_SHA256,
        "models": {"detector_sha256": DETECTOR_SHA256, "classifier_sha256": CLASSIFIER_SHA256},
        "runtimes": {"android_detector": models.get("detector_runtime"),
                      "android_classifier": models.get("classifier_runtime"),
                      "ios_detector": ios.get("detector_runtime"),
                      "ios_classifier": ios.get("classifier_runtime"),
                      "android_api": runtime.get("api_level"),
                      "android_supported_abis": runtime.get("supported_abis")},
        "all_experiments_pass": all_pass,
        "experiments": experiment_results,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--android-directory", type=Path, required=True)
    parser.add_argument("--ios-reference-directory", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--require-pass", action="store_true")
    args = parser.parse_args()
    report = compare(args.android_directory, args.ios_reference_directory)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps({"status": report["status"], "same_tensor_runtime_status": report["same_tensor_runtime_status"],
                      "output": str(args.output)}, indent=2, sort_keys=True))
    if args.require_pass and report["status"] != "ANDROID_IOS_RUNTIME_PARITY_PASS":
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
