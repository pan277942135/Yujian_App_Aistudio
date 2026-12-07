import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from validate_slimsam_preload_evidence import (  # noqa: E402
    DECODER_SHA256,
    INITIALIZATION_EVENTS,
    VISION_SHA256,
    validate,
)


class SlimSamPreloadEvidenceValidationTest(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        self.root = Path(self.temp_dir.name)
        self.workload = [
            {
                "sequence": index,
                "photo_sha256": f"{index:064x}",
                "source_bytes_sha256": f"{index + 100:064x}",
                "recognition_ready": True,
                "vision_encoder_count": 1,
                "mask_decoder_count": 1,
                "vision_session_count": 1,
                "decoder_session_count": 1,
                "cached_photo_count": 1,
                "encoder_detector_overlap_ms": 4.5,
                "encoder_classifier_overlap_ms": 2.5,
                "mask_status": "READY",
                "mask_quality": "GOOD",
                "mask_sha256": f"{index + 200:064x}",
                "mask_geometry_identity_valid": True,
            }
            for index in range(1, 6)
        ]
        runtime = {
            "status": "READY",
            "visionSessionReady": True,
            "decoderSessionReady": True,
            "visionModelSha256": VISION_SHA256,
            "decoderModelSha256": DECODER_SHA256,
            "visionSessionCount": 1,
            "decoderSessionCount": 1,
            "failure": None,
            "decoderSmokeStatus": "PASS",
            "encoderWarmupStatus": "DEFERRED_TO_FIRST_PRODUCTION_INFERENCE",
            "events": [{"eventName": name} for name in INITIALIZATION_EVENTS],
        }
        timing = {
            "startup_timing": {"preload_completed": True, "app_first_frame_duration_ms": 280.0,
                               "runtime_ready_duration_from_app_create_ms": 1_250.0,
                               "runtime_ready_uptime_ns": 900000000},
            "samePhotoRepeatTimingsMs": [0.5] * 5,
            "samePhotoCacheHitCount": 6,
            "visionEncoderExecutionCount": 2,
            "decoderExecutionCount": 1,
            "distinctPhotoWorkload": self.workload,
            "cancelledPhotoReplacement": {
                "cancellation_requested_after_encoder_start": True,
                "termination_requested": True,
                "cancelled_task_observed": True,
                "old_native_returned": True,
                "old_cleanup_completed": True,
                "old_session_poisoned": False,
                "replacement_embedding_ready": True,
                "active_operation_count_after_replace": 0,
                "active_native_run_lease_count_after_replace": 0,
                "cached_photo_count_after_replace": 1,
            },
        }
        stages = {"encoderDetectorOverlapMs": 30.0, "encoderClassifierOverlapMs": 20.0}
        samples = [{
            "uptime_ns": index * 500_000_000,
            "java_heap_used_bytes": 100,
            "native_heap_allocated_bytes": 200,
            "total_pss_kb": 300,
            "embedding_buffer_bytes": 8 * 1024 * 1024,
            "vision_session_count": 1,
            "decoder_session_count": 1,
            "cached_photo_count": 1,
            "active_operation_count": 0,
        } for index in range(1, 6)]
        memory = {"samples": samples, "five_photo_growth_delta": {"sample_count": 5}}
        performance = {
            "status": "BASELINE_CAPTURED",
            "runs": [{
                "iteration": index,
                "cache_status": "MISS",
                "result": "PASS",
                "encoder_native_ms": 200.0 + index,
                "decoder_native_ms": 20.0 + index,
                "mask_ready_ms_from_attempt_start": 300.0 + index,
            } for index in range(1, 11)],
            "cache_hits": [{"cache_status": "HIT"} for _ in range(5)],
            "performance_statistics": {
                "real_photo_encoder_native_ms": {"sample_count": 10, "median_ms": 205.5, "p95_ms": 210.0, "max_ms": 211.0},
                "decoder_native_ms": {"sample_count": 10, "median_ms": 25.5, "p95_ms": 30.0, "max_ms": 31.0},
                "mask_ready_ms_from_attempt_start": {"sample_count": 10, "median_ms": 305.5, "p95_ms": 310.0, "max_ms": 311.0},
            },
            "memory_sampling_interval_ms": 500,
            "native_heap_redline_exceeded": False,
            "periodic_memory_samples": [{
                "uptime_ns": index * 500_000_000,
                "native_heap_allocated_bytes": 200,
                "native_heap_size_bytes": 400,
                "native_heap_free_bytes": 200,
                "total_pss_kb": 300,
                "native_pss_kb": 100,
                "dalvik_pss_kb": 100,
                "rss_kb": 500,
                "rss_peak_kb": 600,
                "swap_kb": 0,
                "system_mem_available_kb": 1000000,
                "system_swap_free_kb": 0,
                "java_heap_used_bytes": 100,
                "gc_count": index,
                "active_operations": 0,
                "active_native_run_lease_count": 0,
            } for index in range(1, 6)],
        }
        for name, payload in (
            ("model_runtime_state.json", runtime),
            ("slimsam_timing.json", timing),
            ("recognition_stage_timing.json", stages),
            ("memory_profile.json", memory),
        ):
            (self.root / name).write_text(json.dumps(payload), encoding="utf-8")
        (self.root / "slimsam_execution_trace.csv").write_text("eventName\n", encoding="utf-8")
        (self.root / "four_photo_regression.json").write_text(json.dumps({
            "status": "PASS", "photo_count": 4, "passed_count": 4,
            "photos": [dict(row, mask_status="READY", mask_quality="GOOD") for row in self.workload[1:]],
        }), encoding="utf-8")
        baseline = self.root / "performance/baseline/api36_baseline.json"
        baseline.parent.mkdir(parents=True)
        baseline.write_text(json.dumps(performance), encoding="utf-8")

    def tearDown(self):
        self.temp_dir.cleanup()

    def test_complete_startup_parallelism_cache_and_memory_evidence_passes(self):
        result = validate(self.root)
        self.assertTrue(result["passed"], result)
        self.assertEqual("NONE", result["reason"])
        self.assertEqual(5, result["distinct_photo_count"])

    def test_missing_session_initialization_event_fails_closed(self):
        path = self.root / "model_runtime_state.json"
        payload = json.loads(path.read_text(encoding="utf-8"))
        payload["events"] = [event for event in payload["events"] if event["eventName"] != "DECODER_SESSION_CREATE_END"]
        path.write_text(json.dumps(payload), encoding="utf-8")

        result = validate(self.root)

        self.assertFalse(result["passed"])
        self.assertEqual("STARTUP_EVENT_MISSING:DECODER_SESSION_CREATE_END", result["reason"])

    def test_full_encoder_warmup_is_deferred_and_runtime_ready_is_bounded(self):
        result = validate(self.root)
        self.assertTrue(result["passed"], result)
        self.assertEqual(1_250.0, result["startup"]["runtime_ready_ms"])

        path = self.root / "slimsam_timing.json"
        timing = json.loads(path.read_text(encoding="utf-8"))
        timing["startup_timing"]["runtime_ready_duration_from_app_create_ms"] = 15_001.0
        path.write_text(json.dumps(timing), encoding="utf-8")
        result = validate(self.root)
        self.assertFalse(result["passed"])
        self.assertEqual("RUNTIME_READY_EXCEEDED_15S", result["reason"])

    def test_synthetic_encoder_warmup_pass_cannot_replace_deferred_startup_state(self):
        path = self.root / "model_runtime_state.json"
        payload = json.loads(path.read_text(encoding="utf-8"))
        payload["encoderWarmupStatus"] = "PASS"
        path.write_text(json.dumps(payload), encoding="utf-8")
        result = validate(self.root)
        self.assertFalse(result["passed"])
        self.assertEqual("SYNTHETIC_ENCODER_WARMUP_NOT_DEFERRED", result["reason"])

    def test_repeated_photo_hash_does_not_count_as_five_distinct_photos(self):
        path = self.root / "slimsam_timing.json"
        payload = json.loads(path.read_text(encoding="utf-8"))
        payload["distinctPhotoWorkload"][4]["photo_sha256"] = payload["distinctPhotoWorkload"][0]["photo_sha256"]
        path.write_text(json.dumps(payload), encoding="utf-8")

        result = validate(self.root)

        self.assertFalse(result["passed"])
        self.assertEqual("DISTINCT_PHOTO_IDENTITIES_DUPLICATED_OR_MISSING", result["reason"])

    def test_native_heap_redline_fails_closed(self):
        path = self.root / "memory_profile.json"
        payload = json.loads(path.read_text(encoding="utf-8"))
        payload["samples"][-1]["native_heap_allocated_bytes"] = 2 * 1024 * 1024 * 1024
        path.write_text(json.dumps(payload), encoding="utf-8")
        result = validate(self.root)
        self.assertFalse(result["passed"])
        self.assertEqual("MEMORY_REDLINE", result["reason"])

    def test_performance_baseline_requires_all_ten_cache_misses_and_five_hits(self):
        path = self.root / "performance/baseline/api36_baseline.json"
        payload = json.loads(path.read_text(encoding="utf-8"))
        payload["runs"][9]["result"] = "FAIL"
        path.write_text(json.dumps(payload), encoding="utf-8")
        result = validate(self.root)
        self.assertFalse(result["passed"])
        self.assertEqual("TEN_CACHE_MISS_BASELINE_HAS_FAILED_OR_CACHED_ROW", result["reason"])

    def test_periodic_memory_sampling_gap_fails_closed(self):
        path = self.root / "performance/baseline/api36_baseline.json"
        payload = json.loads(path.read_text(encoding="utf-8"))
        payload["periodic_memory_samples"][2]["uptime_ns"] += 1_000_000_000
        path.write_text(json.dumps(payload), encoding="utf-8")
        result = validate(self.root)
        self.assertFalse(result["passed"])
        self.assertEqual("PERFORMANCE_MEMORY_SAMPLE_TIMELINE_INVALID", result["reason"])

    def test_cancelled_native_run_requires_real_termination_and_return_receipts(self):
        path = self.root / "slimsam_timing.json"
        payload = json.loads(path.read_text(encoding="utf-8"))
        payload["cancelledPhotoReplacement"]["termination_requested"] = False
        path.write_text(json.dumps(payload), encoding="utf-8")

        result = validate(self.root)

        self.assertFalse(result["passed"])
        self.assertEqual("REAL_RUNOPTIONS_TERMINATION_REQUEST_MISSING", result["reason"])

    def test_poison_recovery_requires_return_close_generation_and_new_session(self):
        path = self.root / "slimsam_timing.json"
        payload = json.loads(path.read_text(encoding="utf-8"))
        payload["cancelledPhotoReplacement"].update({
            "old_session_poisoned": True,
            "old_generation_invalidated": True,
            "old_session_resources_closed": True,
            "poisoned_replacement_rejected": True,
            "recovery_completed": True,
            "poison_recovery_status": "PASS",
            "old_session_generation": 1,
            "new_session_generation": 2,
        })
        path.write_text(json.dumps(payload), encoding="utf-8")

        result = validate(self.root)

        self.assertTrue(result["passed"], result)
        self.assertEqual("PASS", result["cancellation_replacement"]["poison_recovery_status"])


if __name__ == "__main__":
    unittest.main()
