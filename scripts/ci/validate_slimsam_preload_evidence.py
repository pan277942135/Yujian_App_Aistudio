#!/usr/bin/env python3
"""Fail closed on missing or incomplete real SlimSAM startup/runtime evidence."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any


VISION_SHA256 = "cce23c7b2e5d4f330932738fb67ba518e04b0d99ccdd1cccd22a7da4e01f2971"
DECODER_SHA256 = "cb90b279f549d2cab7fd6e20c38522438c65d84bdcca3d2a764cff7d857fdce2"
REQUIRED_FILES = (
    "model_runtime_state.json",
    "slimsam_timing.json",
    "recognition_stage_timing.json",
    "memory_profile.json",
    "slimsam_execution_trace.csv",
    "four_photo_regression.json",
    "performance/baseline/api36_baseline.json",
)
INITIALIZATION_EVENTS = (
    "APP_CREATE_START",
    "APP_CREATE_END",
    "APP_FIRST_FRAME",
    "MODEL_VERIFY_START",
    "MODEL_VERIFY_END",
    "ORT_INITIALIZATION_START",
    "ORT_INITIALIZATION_END",
    "VISION_SESSION_CREATE_START",
    "VISION_SESSION_CREATE_END",
    "DECODER_SESSION_CREATE_START",
    "DECODER_SESSION_CREATE_END",
    "DECODER_REAL_SMOKE_CHECK_END",
    "PROCESSOR_ASSETS_READY",
    "NATIVE_SESSION_GATE_HEALTHY",
    "SESSION_GENERATION_VALID",
    "ENCODER_SYNTHETIC_WARMUP_DEFERRED",
    "SLIMSAM_RUNTIME_READY",
)


def _object(path: Path) -> dict[str, Any]:
    value = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(value, dict):
        raise ValueError(f"{path.name} must be a JSON object")
    return value


def validate(evidence_dir: Path) -> dict[str, Any]:
    absent = [name for name in REQUIRED_FILES if not (evidence_dir / name).is_file()]
    if absent:
        return {"passed": False, "reason": "REQUIRED_SLIMSAM_EVIDENCE_MISSING", "missing_files": absent}
    try:
        runtime = _object(evidence_dir / "model_runtime_state.json")
        timing = _object(evidence_dir / "slimsam_timing.json")
        stages = _object(evidence_dir / "recognition_stage_timing.json")
        memory = _object(evidence_dir / "memory_profile.json")
    except (OSError, json.JSONDecodeError, ValueError) as error:
        return {"passed": False, "reason": "SLIMSAM_EVIDENCE_JSON_INVALID", "detail": str(error)}

    events = runtime.get("events")
    if not isinstance(events, list) or not all(isinstance(event, dict) for event in events):
        return {"passed": False, "reason": "RUNTIME_EVENT_TRACE_MISSING"}
    names = [event.get("eventName") for event in events]
    for name in INITIALIZATION_EVENTS:
        if name not in names:
            return {"passed": False, "reason": f"STARTUP_EVENT_MISSING:{name}"}
    if runtime.get("status") != "READY" or runtime.get("visionSessionReady") is not True or runtime.get("decoderSessionReady") is not True:
        return {"passed": False, "reason": "BOTH_ONNX_SESSIONS_NOT_READY"}
    if runtime.get("visionModelSha256") != VISION_SHA256 or runtime.get("decoderModelSha256") != DECODER_SHA256:
        return {"passed": False, "reason": "MODEL_SHA256_CONTRACT_MISMATCH"}
    if runtime.get("visionSessionCount") != 1 or runtime.get("decoderSessionCount") != 1:
        return {"passed": False, "reason": "SESSION_COUNT_NOT_EXACTLY_ONE"}
    if runtime.get("failure") not in (None, ""):
        return {"passed": False, "reason": "INSTRUMENTATION_RECORDED_FAILURE", "detail": runtime.get("failure")}
    if runtime.get("decoderSmokeStatus") != "PASS":
        return {"passed": False, "reason": "REAL_DECODER_SMOKE_NOT_PASSED"}
    if runtime.get("encoderWarmupStatus") != "DEFERRED_TO_FIRST_PRODUCTION_INFERENCE":
        return {"passed": False, "reason": "SYNTHETIC_ENCODER_WARMUP_NOT_DEFERRED"}

    startup = timing.get("startup_timing")
    if not isinstance(startup, dict) or startup.get("preload_completed") is not True:
        return {"passed": False, "reason": "ASYNC_PRELOAD_COMPLETION_NOT_RECORDED"}
    first_frame_ms = startup.get("app_first_frame_duration_ms")
    if not isinstance(first_frame_ms, (int, float)) or isinstance(first_frame_ms, bool) or first_frame_ms <= 0:
        return {"passed": False, "reason": "APP_FIRST_FRAME_TIMING_MISSING"}
    runtime_ready_ms = startup.get("runtime_ready_duration_from_app_create_ms")
    if not isinstance(runtime_ready_ms, (int, float)) or isinstance(runtime_ready_ms, bool):
        return {"passed": False, "reason": "RUNTIME_READY_DURATION_MISSING"}
    if runtime_ready_ms < 0 or runtime_ready_ms > 15_000:
        return {"passed": False, "reason": "RUNTIME_READY_EXCEEDED_15S", "runtime_ready_ms": runtime_ready_ms}
    names = [event.get("eventName") for event in events]
    if names.index("ENCODER_SYNTHETIC_WARMUP_DEFERRED") >= names.index("SLIMSAM_RUNTIME_READY"):
        return {"passed": False, "reason": "ENCODER_WARMUP_DEFERRED_AFTER_RUNTIME_READY"}
    repeats = timing.get("samePhotoRepeatTimingsMs")
    if not isinstance(repeats, list) or len(repeats) != 5 or not all(isinstance(value, (int, float)) for value in repeats):
        return {"passed": False, "reason": "FIVE_SAME_PHOTO_CACHE_REPEATS_MISSING"}
    if timing.get("samePhotoCacheHitCount", 0) < 5:
        return {"passed": False, "reason": "SAME_PHOTO_EMBEDDING_CACHE_HITS_INSUFFICIENT"}
    if timing.get("visionEncoderExecutionCount", 0) < 1 or timing.get("decoderExecutionCount", 0) < 1:
        return {"passed": False, "reason": "REAL_ENCODER_OR_DECODER_EXECUTION_MISSING"}

    detector_overlap = stages.get("encoderDetectorOverlapMs")
    classifier_overlap = stages.get("encoderClassifierOverlapMs")
    if not isinstance(detector_overlap, (int, float)) or detector_overlap <= 0:
        return {"passed": False, "reason": "ENCODER_DETECTOR_OVERLAP_NOT_OBSERVED"}
    if not isinstance(classifier_overlap, (int, float)) or classifier_overlap <= 0:
        return {"passed": False, "reason": "ENCODER_CLASSIFIER_OVERLAP_NOT_OBSERVED"}

    workload = timing.get("distinctPhotoWorkload")
    if not isinstance(workload, list) or len(workload) != 5:
        return {"passed": False, "reason": "FIVE_DISTINCT_PHOTO_WORKLOAD_MISSING"}
    photo_hashes = [row.get("photo_sha256") for row in workload if isinstance(row, dict)]
    if len(photo_hashes) != 5 or len(set(photo_hashes)) != 5:
        return {"passed": False, "reason": "DISTINCT_PHOTO_IDENTITIES_DUPLICATED_OR_MISSING"}
    for index, row in enumerate(workload, start=1):
        if row.get("recognition_ready") is not True:
            return {"passed": False, "reason": f"PRODUCTION_RECOGNITION_NOT_READY_FOR_PHOTO_{index}"}
        for field in ("photo_sha256", "source_bytes_sha256"):
            value = row.get(field)
            if not isinstance(value, str) or len(value) != 64 or any(char not in "0123456789abcdefABCDEF" for char in value):
                return {"passed": False, "reason": f"PHOTO_{index}_IDENTITY_HASH_INVALID:{field}"}
        if row.get("vision_encoder_count") != 1 or row.get("mask_decoder_count") != 1:
            return {"passed": False, "reason": f"PHOTO_{index}_REAL_ENCODER_OR_DECODER_COUNT_INVALID"}
        if row.get("vision_session_count") != 1 or row.get("decoder_session_count") != 1 or row.get("cached_photo_count") != 1:
            return {"passed": False, "reason": f"PHOTO_{index}_SESSION_OR_CACHE_LIFECYCLE_INVALID"}
        if row.get("encoder_detector_overlap_ms", 0) <= 0 or row.get("encoder_classifier_overlap_ms", 0) <= 0:
            return {"passed": False, "reason": f"PHOTO_{index}_THREE_WAY_OVERLAP_NOT_OBSERVED"}
        if row.get("mask_status") != "READY" or row.get("mask_quality") != "GOOD":
            return {"passed": False, "reason": f"PHOTO_{index}_MASK_NOT_TRUSTED"}
        mask_sha = row.get("mask_sha256")
        if not isinstance(mask_sha, str) or len(mask_sha) != 64 or any(char not in "0123456789abcdefABCDEF" for char in mask_sha):
            return {"passed": False, "reason": f"PHOTO_{index}_MASK_SHA_INVALID"}
        if row.get("mask_geometry_identity_valid") is not True:
            return {"passed": False, "reason": f"PHOTO_{index}_MASK_GEOMETRY_IDENTITY_INVALID"}

    four_photo = _object(evidence_dir / "four_photo_regression.json")
    if four_photo.get("status") != "PASS" or four_photo.get("photo_count") != 4 or four_photo.get("passed_count") != 4:
        return {"passed": False, "reason": "FOUR_FISH_MASK_REGRESSION_NOT_4_OF_4"}
    fixture_rows = four_photo.get("photos")
    if not isinstance(fixture_rows, list) or len(fixture_rows) != 4:
        return {"passed": False, "reason": "FOUR_FISH_MASK_REGRESSION_ROWS_MISSING"}
    if any(row.get("mask_status") != "READY" or row.get("mask_quality") != "GOOD" for row in fixture_rows if isinstance(row, dict)):
        return {"passed": False, "reason": "FOUR_FISH_MASK_REGRESSION_HAS_UNTRUSTED_MASK"}

    cancellation = timing.get("cancelledPhotoReplacement")
    if not isinstance(cancellation, dict) or cancellation.get("cancellation_requested_after_encoder_start") is not True:
        return {"passed": False, "reason": "IN_FLIGHT_PHOTO_CANCELLATION_NOT_EXERCISED"}
    if cancellation.get("termination_requested") is not True:
        return {"passed": False, "reason": "REAL_RUNOPTIONS_TERMINATION_REQUEST_MISSING"}
    if cancellation.get("cancelled_task_observed") is not True:
        return {"passed": False, "reason": "CANCELLED_PHOTO_REPLACEMENT_NOT_ISOLATED"}
    if cancellation.get("active_operation_count_after_replace") != 0 or cancellation.get("active_native_run_lease_count_after_replace") != 0:
        return {"passed": False, "reason": "CANCELLED_PHOTO_LEFT_STALE_RUNTIME_STATE"}
    native_returned = cancellation.get("old_native_returned") is True
    cleanup_completed = cancellation.get("old_cleanup_completed") is True
    poisoned = cancellation.get("old_session_poisoned") is True
    if not native_returned:
        return {"passed": False, "reason": "NATIVE_TERMINATION_NOT_CONFIRMED_BY_RETURN"}
    if not cleanup_completed:
        return {"passed": False, "reason": "CANCELLED_NATIVE_RESOURCE_CLEANUP_NOT_CONFIRMED"}
    if poisoned:
        if cancellation.get("old_generation_invalidated") is not True:
            return {"passed": False, "reason": "POISONED_SESSION_GENERATION_NOT_INVALIDATED"}
        if cancellation.get("old_session_resources_closed") is not True:
            return {"passed": False, "reason": "POISONED_SESSION_RESOURCES_NOT_CLOSED"}
        if cancellation.get("poisoned_replacement_rejected") is not True:
            return {"passed": False, "reason": "POISONED_SESSION_ADMITTED_REPLACEMENT"}
        if cancellation.get("recovery_completed") is not True or cancellation.get("poison_recovery_status") != "PASS":
            return {"passed": False, "reason": "SAFE_POISONED_SESSION_RECOVERY_NOT_COMPLETED"}
        if cancellation.get("new_session_generation", 0) <= cancellation.get("old_session_generation", 0):
            return {"passed": False, "reason": "RECOVERY_DID_NOT_ADVANCE_SESSION_GENERATION"}
    elif cancellation.get("replacement_embedding_ready") is not True:
        return {"passed": False, "reason": "CLEAN_NATIVE_CANCELLATION_REPLACEMENT_NOT_READY"}
    if cancellation.get("active_operation_count_after_replace") != 0 or cancellation.get("cached_photo_count_after_replace") != 1:
        return {"passed": False, "reason": "CANCELLED_PHOTO_LEFT_STALE_RUNTIME_STATE"}

    performance = _object(evidence_dir / "performance/baseline/api36_baseline.json")
    performance_runs = performance.get("runs")
    cache_hits = performance.get("cache_hits")
    if performance.get("status") != "BASELINE_CAPTURED" or not isinstance(performance_runs, list) or len(performance_runs) != 10:
        return {"passed": False, "reason": "TEN_REAL_PHOTO_CACHE_MISS_BASELINE_MISSING"}
    if any(not isinstance(row, dict) or row.get("cache_status") != "MISS" or row.get("result") != "PASS" for row in performance_runs):
        return {"passed": False, "reason": "TEN_CACHE_MISS_BASELINE_HAS_FAILED_OR_CACHED_ROW"}
    if not isinstance(cache_hits, list) or len(cache_hits) != 5 or any(
        not isinstance(row, dict) or row.get("cache_status") != "HIT" for row in cache_hits
    ):
        return {"passed": False, "reason": "FIVE_REAL_PHOTO_CACHE_HITS_MISSING"}
    stats = performance.get("performance_statistics")
    if not isinstance(stats, dict):
        return {"passed": False, "reason": "REAL_ENCODER_DECODER_STATISTICS_MISSING"}
    for name in ("real_photo_encoder_native_ms", "decoder_native_ms", "mask_ready_ms_from_attempt_start"):
        distribution = stats.get(name)
        if not isinstance(distribution, dict) or distribution.get("sample_count") != 10:
            return {"passed": False, "reason": f"PERFORMANCE_DISTRIBUTION_INCOMPLETE:{name}"}
        if any(not isinstance(distribution.get(key), (int, float)) or distribution[key] <= 0 for key in ("median_ms", "p95_ms", "max_ms")):
            return {"passed": False, "reason": f"PERFORMANCE_DISTRIBUTION_INVALID:{name}"}
    if performance.get("memory_sampling_interval_ms") != 500 or performance.get("native_heap_redline_exceeded") is not False:
        return {"passed": False, "reason": "PERFORMANCE_MEMORY_SAMPLING_OR_REDLINE_INVALID"}
    periodic_samples = performance.get("periodic_memory_samples")
    if not isinstance(periodic_samples, list) or len(periodic_samples) < 5:
        return {"passed": False, "reason": "PERIODIC_NATIVE_MEMORY_SAMPLES_MISSING"}
    performance_sample_times = [row.get("uptime_ns") for row in periodic_samples if isinstance(row, dict)]
    if len(performance_sample_times) != len(periodic_samples) or any(
        not isinstance(value, (int, float)) for value in performance_sample_times
    ):
        return {"passed": False, "reason": "PERFORMANCE_MEMORY_SAMPLE_TIMESTAMP_MISSING"}
    if any(right <= left for left, right in zip(performance_sample_times, performance_sample_times[1:])):
        return {"passed": False, "reason": "PERFORMANCE_MEMORY_SAMPLE_TIMELINE_INVALID"}
    max_sample_gap_ms = max(
        ((right - left) / 1_000_000.0 for left, right in zip(performance_sample_times, performance_sample_times[1:])),
        default=0.0,
    )
    if max_sample_gap_ms > 750.0:
        return {"passed": False, "reason": "PERFORMANCE_MEMORY_SAMPLE_GAP_EXCEEDED", "max_gap_ms": max_sample_gap_ms}
    performance_required_metrics = (
        "native_heap_allocated_bytes", "native_heap_size_bytes", "native_heap_free_bytes",
        "total_pss_kb", "native_pss_kb", "dalvik_pss_kb", "rss_kb", "rss_peak_kb",
        "swap_kb", "system_mem_available_kb", "system_swap_free_kb", "java_heap_used_bytes",
        "gc_count", "active_operations", "active_native_run_lease_count",
    )
    if any(not isinstance(row, dict) or any(metric not in row for metric in performance_required_metrics)
           for row in periodic_samples):
        return {"passed": False, "reason": "PERFORMANCE_MEMORY_METRIC_MISSING"}

    samples = memory.get("samples")
    if not isinstance(samples, list) or len(samples) < 5:
        return {"passed": False, "reason": "MEMORY_PROFILE_SAMPLES_INSUFFICIENT"}
    required_metrics = (
        "java_heap_used_bytes", "native_heap_allocated_bytes", "total_pss_kb",
        "embedding_buffer_bytes", "vision_session_count", "decoder_session_count",
        "cached_photo_count", "active_operation_count",
    )
    if any(not isinstance(sample, dict) or any(metric not in sample for metric in required_metrics) for sample in samples):
        return {"passed": False, "reason": "MEMORY_PROFILE_METRIC_MISSING"}
    redline_bytes = 2 * 1024 * 1024 * 1024
    native_heap_peak = max((sample.get("native_heap_allocated_bytes", 0) for sample in samples
                            if isinstance(sample.get("native_heap_allocated_bytes"), (int, float))), default=0)
    if native_heap_peak >= redline_bytes:
        return {"passed": False, "reason": "MEMORY_REDLINE", "native_heap_peak_bytes": native_heap_peak}
    sample_times = [sample.get("uptime_ns") for sample in samples if isinstance(sample.get("uptime_ns"), (int, float))]
    if len(sample_times) < 5 or any(right <= left for left, right in zip(sample_times, sample_times[1:])):
        return {"passed": False, "reason": "MEMORY_SAMPLE_TIMELINE_INVALID"}
    growth = memory.get("five_photo_growth_delta")
    if not isinstance(growth, dict) or growth.get("sample_count") != 5:
        return {"passed": False, "reason": "FIVE_PHOTO_MEMORY_GROWTH_NOT_MEASURED"}

    return {
        "passed": True,
        "reason": "NONE",
        "startup": {
            "app_first_frame_ms": first_frame_ms,
            "runtime_ready_ms": runtime_ready_ms,
            "runtime_ready_timestamp_ns": startup.get("runtime_ready_uptime_ns"),
        },
        "session_counts": {"vision": 1, "decoder": 1},
        "same_photo_cache_hits": timing["samePhotoCacheHitCount"],
        "same_photo_repeat_count": len(repeats),
        "distinct_photo_count": len(photo_hashes),
        "encoder_detector_overlap_ms": detector_overlap,
        "encoder_classifier_overlap_ms": classifier_overlap,
        "five_photo_memory_growth": growth,
        "native_heap_peak_bytes": native_heap_peak,
        "cancellation_replacement": cancellation,
        "performance_baseline": {
            "cache_misses": len(performance_runs),
            "cache_hits": len(cache_hits),
            "encoder_statistics": stats["real_photo_encoder_native_ms"],
            "decoder_statistics": stats["decoder_native_ms"],
            "maximum_memory_sample_gap_ms": max_sample_gap_ms,
        },
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--evidence-dir", required=True, type=Path)
    args = parser.parse_args()
    result = validate(args.evidence_dir)
    print(json.dumps(result, indent=2, sort_keys=True))
    return 0 if result.get("passed") is True else 1


if __name__ == "__main__":
    sys.exit(main())
