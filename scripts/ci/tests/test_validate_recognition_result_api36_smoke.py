import json
import hashlib
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from validate_recognition_result_api36_smoke import (  # noqa: E402
    REQUIRED_ARTIFACTS,
    REQUIRED_EVENTS,
    REQUIRED_SUBSTAGES,
    REQUIRED_STAGE_SEQUENCE,
    REQUIRED_STAGE_DURATIONS_MS,
    TARGET_CLASS,
    TARGET_METHOD,
    validate_run,
)
from scripts.ci.prepare_api36_emulator_avd import normalize_generated_config


SOURCE_SHA = "a" * 40
EMULATOR_BINARY = "/opt/android-sdk/emulator/emulator"
EMULATOR_SHA = "b" * 64
EMULATOR_PROBE = {
    "executable": EMULATOR_BINARY,
    "binary_sha256": EMULATOR_SHA,
    "version": {"argv": [EMULATOR_BINARY, "-version"], "return_code": 0},
}
ACTUAL_LAUNCH = {
    "status": "OBSERVED",
    "avd_name": "test",
    "processes": [{
        "binary_sha256_matches_prelaunch": True,
        "has_expected_avd_argument": True,
    }],
}


def instrumentation_case(test, method):
    return {
        "test": f"{test}#{method}",
        "test_method": method,
        "started": True,
        "completed": True,
        "instrumentation_status_codes": [1, 0],
        "instrumentation_codes": [-1],
        "command_exit_code": 0,
        "timed_out": False,
        "lmk_or_process_death_observed": False,
        "normal_summary": True,
        "passed": True,
        "reason": "NONE",
        "app_pids": ["1142"],
        "instrumentation_pids": ["1142"],
        "start_time_utc": "2026-11-26T12:00:00Z",
        "end_time_utc": "2026-11-26T12:00:01Z",
    }


def instrumentation_log(include_finish=True, crashed=False, final_code=-1):
    rows = [
        "INSTRUMENTATION_STATUS: class=" + TARGET_CLASS,
        "INSTRUMENTATION_STATUS: test=" + TARGET_METHOD,
        "INSTRUMENTATION_STATUS_CODE: 1",
    ]
    if include_finish:
        rows.extend([
            "INSTRUMENTATION_STATUS: class=" + TARGET_CLASS,
            "INSTRUMENTATION_STATUS: test=" + TARGET_METHOD,
            "INSTRUMENTATION_STATUS_CODE: 0",
        ])
    rows.append("INSTRUMENTATION_RESULT: stream=\n")
    if crashed:
        rows.append("INSTRUMENTATION_RESULT: shortMsg=Process crashed.")
    rows.append(f"INSTRUMENTATION_CODE: {final_code}")
    return "\n".join(rows) + "\n"


def write_resource_contract(evidence_dir):
    generated_config = (
        "hw.cpu.ncore=4\nhw.ramSize=4096M\nvm.heapSize=512\n"
        "hw.cpu.arch=x86_64\nimage.sysdir.1=system-images/android-36/google_apis/x86_64/\n"
    )
    config, config_normalizations = normalize_generated_config(generated_config)
    effective = "hw.ramSize=4096\nvm.heapSize=576M\n"
    generated_sha = hashlib.sha256(generated_config.encode()).hexdigest()
    config_sha = hashlib.sha256(config.encode()).hexdigest()
    hardware_sha = hashlib.sha256(effective.encode()).hexdigest()
    (evidence_dir / "avd-config-generated.txt").write_text(generated_config, encoding="utf-8")
    (evidence_dir / "avd-config-before-launch.txt").write_text(config, encoding="utf-8")
    (evidence_dir / "avd-config-after-launch.ini").write_text(config, encoding="utf-8")
    (evidence_dir / "hardware-qemu-effective.ini").write_text(effective, encoding="utf-8")
    (evidence_dir / "avd-prelaunch-report.json").write_text(json.dumps({
        "source_sha": SOURCE_SHA,
        "status": "PRELAUNCH_CONFIG_PASS",
        "generated_config_sha256": generated_sha,
        "vm_heap_request_action": "RETAINED_512_REQUEST",
        "vm_heap_request_prior_value": "512",
        "requested_config_normalizations": config_normalizations,
        "config_sha256": config_sha,
        "emulator_probe": EMULATOR_PROBE,
        "emulator_binary_sha256": EMULATOR_SHA,
        "emulator_version": "37.3.10.0",
        "emulator_build_id": "16970787",
        "emulator_binary": EMULATOR_BINARY,
        "hardware_qemu_ini_exists_before_launch": False,
    }), encoding="utf-8")
    (evidence_dir / "emulator-version.txt").write_text(
        "Android emulator version 37.3.10.0 (build_id 16970787)\n", encoding="utf-8"
    )
    (evidence_dir / "emulator-version-probe.json").write_text(
        json.dumps(EMULATOR_PROBE), encoding="utf-8"
    )
    (evidence_dir / "emulator-host-processes.json").write_text(
        json.dumps(ACTUAL_LAUNCH), encoding="utf-8"
    )
    (evidence_dir / "device-properties.txt").write_text(
        "[dalvik.vm.heapsize]: [576m]\n[ro.build.version.sdk]: [36]\n"
        "[ro.product.cpu.abi]: [x86_64]\n", encoding="utf-8"
    )
    (evidence_dir / "device-readiness.txt").write_text(
        "sys.boot_completed=1\napi_level=36\nabi=x86_64\n", encoding="utf-8"
    )
    (evidence_dir / "guest-proc-meminfo.txt").write_text("MemTotal: 4000000 kB\n", encoding="utf-8")
    (evidence_dir / "guest-proc-cpuinfo.txt").write_text(
        "processor : 0\nprocessor : 1\nprocessor : 2\nprocessor : 3\n", encoding="utf-8"
    )
    (evidence_dir / "guest-proc-swaps.txt").write_text("Filename Type Size Used Priority\n", encoding="utf-8")
    (evidence_dir / "kvm-preflight.txt").write_text("classification=KVM_READY\n", encoding="utf-8")
    (evidence_dir / "emulator-resource-contract.json").write_text(json.dumps({
        "contract_version": "API36_RESOURCE_CONTRACT_V3_4",
        "source_sha": SOURCE_SHA,
        "timestamp_utc": "2026-11-29T00:00:00+00:00",
        "test_stage": "POST_BOOT_RESOURCE_GATE",
        "status": "PASS",
        "resource_gate": "PASS",
        "failures": [],
        "runner": "ubuntu-24.04",
        "kvm_ready": True,
        "emulator_version": "37.3.10.0",
        "emulator_build_id": "16970787",
        "emulator_binary": "/opt/android-sdk/emulator/emulator",
        "api_level": 36,
        "abi": "x86_64",
        "cpu_cores": 4,
        "requested_ram_mb": 4096,
        "effective_ram_mb": 4096,
        "requested_vm_heap_mb": 512,
        "effective_vm_heap_mb": 576,
        "effective_vm_heap_observed": True,
        "normalization_reason": "AOSP_RAM_BASED_MINIMUM",
        "unsupported_hw_heap_size_present": False,
        "guest_dalvik_vm_heapsize": "576m",
        "guest_dalvik_vm_heapsize_mb": 576,
        "guest_mem_total_kb": 4000000,
        "boot_completed": "1",
        "generated_config_sha256": generated_sha,
        "vm_heap_request_action": "RETAINED_512_REQUEST",
        "vm_heap_request_prior_value": "512",
        "requested_config_normalizations": config_normalizations,
        "config_sha256": config_sha,
        "postlaunch_config_sha256": config_sha,
        "hardware_qemu_ini_sha256": hardware_sha,
        "guest_proc_swaps_status": "READABLE",
        "emulator_binary": EMULATOR_BINARY,
        "emulator_binary_sha256": EMULATOR_SHA,
        "emulator_probe": EMULATOR_PROBE,
        "actual_launch": ACTUAL_LAUNCH,
    }), encoding="utf-8")


def business_report():
    facts = {
        "slimsam_terminal": {"status": "READY", "quality": "GOOD", "contour_segments": 4, "timestamp_uptime_ms": 100},
        "path_bound": {"binding_state": "BOUND", "path_id": "path-1", "segment_count": 3, "timestamp_uptime_ms": 200},
        "stage10": {"navigation_status": "NAVIGATION_REQUESTED", "navigation_requests": 1, "timestamp_uptime_ms": 300},
        "result_route_attached": {"status": "RESULT_ATTACHED", "result_entries": 1, "timestamp_uptime_ms": 400},
        "return_event": {"accepted": True, "feedback": "RETURN", "source": "FISH_CONTOUR", "render_canvas_receipt_ready": True, "segment_count": 3, "path_id": "path-1", "timestamp_uptime_ms": 500},
        "orb_to_name": {"stage": "ORB_TO_NAME", "timestamp_uptime_ms": 600},
        "glyph": {"glyph_path_ready": True, "glyph_reveal_rendered": True, "name_stable": True, "rendered_progress": 1.0, "fill_path_drawn": True, "contour_path_drawn": True, "draw_pass_sequence": 9, "timestamp_uptime_ms": 700},
        "name_stable": {"accepted": True, "event_sequence": 1, "timestamp_uptime_ms": 700},
        "geometry": {"status": "RESOLVED", "geometry_version": 9, "return_path_segment_count": 3},
        "result_scene": {"accepted": True, "result_scene_stable": True, "all_stages_visited": True, "stage_count": 13, "completed_handoff_substages": REQUIRED_SUBSTAGES, "timestamp_uptime_ms": 800},
    }
    fact_names = [
        "slimsam_terminal", "path_bound", "stage10", "result_route_attached", "return_event",
        "orb_to_name", "glyph", "name_stable", "result_scene",
    ]
    return {
        "status": "PASS",
        "test": f"{TARGET_CLASS}#{TARGET_METHOD}",
        "source_build_sha": SOURCE_SHA,
        "model_contract_build_sha": SOURCE_SHA,
        "event_chain": [
            {"name": event, "timestamp_uptime_ms": facts[fact]["timestamp_uptime_ms"]}
            for event, fact in zip(REQUIRED_EVENTS, fact_names)
        ],
        "facts": facts,
        "evidence_files": REQUIRED_ARTIFACTS,
    }


class Api36SmokeValidationTest(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        self.evidence_dir = Path(self.temp_dir.name)
        facts = business_report()["facts"]
        stage_starts = {"ORB_TO_NAME": facts["orb_to_name"]["timestamp_uptime_ms"]}
        stage_rows = []
        current_start = 1
        for stage, duration in zip(REQUIRED_STAGE_SEQUENCE, REQUIRED_STAGE_DURATIONS_MS):
            start = stage_starts.get(stage, current_start)
            stage_rows.append({
                "stage": stage,
                "stage_start_timestamp_ms": start,
                "stage_end_timestamp_ms": start + duration,
                "stage_duration_ms": duration,
                "required_duration_ms": duration,
            })
            current_start = start + duration + 1
        artifacts = {
            "Stage_Timeline.json": {"status": "PASS", "stages": stage_rows},
            "Result_Navigation_Trace.json": {"status": "PASS", "transitions": [
                {"status": status, "monotonicTimestampMs": timestamp} for status, timestamp in [
                    ("CREATED", 1), ("PROCESSING_COMPLETE", 2), ("HANDOFF_READY", 3),
                    ("NAVIGATION_REQUESTED", 300), ("RESULT_ATTACHED", 400), ("HANDOFF_COMPLETED", 800),
                ]
            ]},
            "Result_Geometry.json": {"status": "RESOLVED", "geometry_version": 9, "return_path_segment_count": 3, "return_path_id": "path-1"},
            "Return_Event.json": {"accepted": True, "feedback": "RETURN", "source": "FISH_CONTOUR", "render_canvas_receipt_ready": True, "segment_count": 3, "path_id": "path-1", "timestamp_uptime_ms": 500},
            "Result_Handoff_Trace.json": {
                "transactionStatus": "HANDOFF_COMPLETED",
                "playbackStatus": "COMPLETED",
                "resultStableTimestampMs": 800,
                "geometryReleasedTimestampMs": 900,
                "resultSceneStable": True,
                "events": [
                    {"substage": name, "accepted": True, "glyphPathReady": True, "glyphRevealRendered": True,
                     "glyphNameStable": True, "glyphDrawPassSequence": 1, "glyphDrawProgress": 1.0,
                     "timestamp": 700 if name == "NAME_STABLE" else 800 if name == "RESULT_SCENE_STABLE" else 650 + index}
                    for index, name in enumerate(REQUIRED_SUBSTAGES)
                ],
            },
        }
        for name, payload in artifacts.items():
            (self.evidence_dir / name).write_text(json.dumps(payload), encoding="utf-8")

    def tearDown(self):
        self.temp_dir.cleanup()

    def test_normal_success_is_pass(self):
        result = validate_run(instrumentation_log(), 0, business_report(), SOURCE_SHA,
                              business_evidence_dir=self.evidence_dir)
        self.assertTrue(result.passed, result.reason)

    def test_process_crashed_with_zero_exit_is_rejected(self):
        result = validate_run(instrumentation_log(crashed=True, final_code=0), 0, business_report(), SOURCE_SHA,
                              business_evidence_dir=self.evidence_dir)
        self.assertFalse(result.passed)
        self.assertEqual("INSTRUMENTATION_ABORT_OR_TEST_FAILURE", result.reason)

    def test_missing_test_completion_marker_is_rejected(self):
        result = validate_run(instrumentation_log(include_finish=False), 0, business_report(), SOURCE_SHA,
                              business_evidence_dir=self.evidence_dir)
        self.assertFalse(result.passed)
        self.assertEqual("TARGET_TEST_COMPLETION_MISSING_OR_DUPLICATED", result.reason)


class Api36SmokeSummaryFinalizerTest(unittest.TestCase):
    def setUp(self):
        self.temp_dir = tempfile.TemporaryDirectory()
        self.root = Path(self.temp_dir.name)
        self.evidence_dir = self.root / "evidence"
        self.evidence_dir.mkdir()
        self.apk_dir = self.root / "apks"
        self.apk_dir.mkdir()
        self.result_path = self.evidence_dir / "runtime-result.json"
        self.summary_path = self.root / "step-summary.md"
        self.result_path.write_text(json.dumps({
            "source_sha": SOURCE_SHA,
            "classification": "YUJIAN_API36_V3_4_FULL_ACCEPTANCE_PASS",
            "e2e_acceptance_mode": "API36_FULL_ACCEPTANCE",
            "API36_FULL_ACCEPTANCE_PASS": True,
            "failure_reason": "NONE",
            "validation_reason": "NONE",
            "instrumentation_started": True,
            "instrumentation_attempted": True,
            "instrumentation_command_exit_code": 0,
            "instrumentation_timed_out": False,
            "emulator_boot_pass": True,
            "EMULATOR_BOOT_PASS": True,
            "BUILD_PASS": True,
            "KVM_READY": True,
            "AUTO_SMOKE_PASS": True,
            "instrumentation_cases": {
                "classifier_tensor_binding": instrumentation_case(
                    "com.yujian.ai.ClassifierRealTfliteTensorBindingTest",
                    "packagedClassifierRunsWithFrozenTensorBinding",
                ),
                "production_night_catch_reveal": instrumentation_case(
                    "com.yujian.ai.RecognitionRevealProductionRuntimeTest",
                    "realNightCatchHandoffDrivesTheNativeResultReveal",
                ),
                "production_home_picker_auto": instrumentation_case(
                    "com.yujian.ai.RecognitionResultHandoffProductionNavigationTest",
                    "hostedApi36HomePickerAutoRecognitionCompletesResultHandoff",
                ),
                "cold_start_session_preload": [instrumentation_case(
                    "com.yujian.ai.FishMaskApi36PerformanceBaselineTest",
                    "coldStartWaitsForRealVisionAndDecoderSessions",
                ) for _ in range(3)],
                "fishmask_demo_performance_baseline": instrumentation_case(
                    "com.yujian.ai.FishMaskApi36PerformanceBaselineTest",
                    "tenPresetFishCacheMissesRunProductionRecognitionAndMask",
                ),
            },
            "CLASSIFIER_TFLITE_RUNTIME_PASS": True,
            "PRODUCTION_REVEAL_INSTRUMENTATION_PASS": True,
            "AUTO_PRODUCTION_SMOKE_PASS": True,
            "API36_INSTRUMENTATION_PASS": True,
            "APP_FORCE_STOP_VERIFIED_BETWEEN_TESTS": True,
            "APP_FORCE_STOP_VERIFIED_BETWEEN_REVEAL_AND_AUTO": True,
            "FOUR_FISH_MASK_REGRESSION_PASS": True,
            "FIVE_DISTINCT_PHOTO_WORKLOAD_PASS": True,
            "TEN_CACHE_MISS_PASS": True,
            "FIVE_CACHE_HIT_PASS": True,
            "THREE_COLD_START_PASS": True,
            "FISHMASK_DEMO_PERFORMANCE_BASELINE_PASS": True,
            "NATIVE_LIFECYCLE_PASS": True,
            "NATIVE_POISON_RECOVERY_PASS": True,
            "RESULT_13_5_PASS": True,
            "ALL_INSTRUMENTATION_ZERO_SKIPPED": True,
            "DEVICE_QA_PENDING": True,
        }), encoding="utf-8")
        (self.evidence_dir / "host-memory-preflight.json").write_text(json.dumps({
            "mem_total_kb": 16000000,
            "mem_available_kb": 12000000,
            "swap_total_kb": 0,
            "swap_free_kb": 0,
        }), encoding="utf-8")
        write_resource_contract(self.evidence_dir)
        (self.apk_dir / "app-debug.apk").write_bytes(b"app-apk-fixture")
        (self.apk_dir / "app-debug-androidTest.apk").write_bytes(b"android-test-apk-fixture")

    def tearDown(self):
        self.temp_dir.cleanup()

    def finalize(self, smoke_result="success", corrupt_host_json=False):
        if corrupt_host_json:
            (self.evidence_dir / "host-memory-preflight.json").write_text("{bad", encoding="utf-8")
        script = Path(__file__).resolve().parents[1] / "finalize_recognition_result_api36_smoke.py"
        return subprocess.run([
            sys.executable,
            str(script),
            "--result", str(self.result_path),
            "--evidence-dir", str(self.evidence_dir),
            "--summary", str(self.summary_path),
            "--apk-dir", str(self.apk_dir),
            "--build-result", "success",
            "--smoke-result", smoke_result,
            "--source-sha", SOURCE_SHA,
            "--kvm-ready", "true",
        ], capture_output=True, text=True, check=False)

    def configure_e2e_result(self, classification, full_pass):
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        payload.update({
            "e2e_acceptance_mode": "API36_FULL_ACCEPTANCE",
            "single_photo_e2e_status": "PASS" if full_pass else "FAIL",
            "five_photo_e2e_status": "PASS" if full_pass else "FAIL",
            "API36_FULL_ACCEPTANCE_PASS": full_pass,
            "classification": classification,
            "failure_reason": "fixture reason",
        })
        self.result_path.write_text(json.dumps(payload), encoding="utf-8")

    def test_partial_acceptance_cannot_claim_full_pass(self):
        self.configure_e2e_result("YUJIAN_API36_V3_4_PARTIAL_PASS", False)
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        payload["FIVE_DISTINCT_PHOTO_WORKLOAD_PASS"] = False
        self.result_path.write_text(json.dumps(payload), encoding="utf-8")
        process = self.finalize(smoke_result="failure")
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertIs(payload["API36_FULL_ACCEPTANCE_PASS"], False)
        self.assertEqual("YUJIAN_API36_V3_4_INFRA_BLOCKED", payload["classification"])

    def test_stale_full_success_classification_is_downgraded(self):
        self.configure_e2e_result("YUJIAN_API36_V3_4_FULL_ACCEPTANCE_PASS", False)
        process = self.finalize(smoke_result="failure")
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertIs(payload["API36_FULL_ACCEPTANCE_PASS"], False)
        self.assertEqual("YUJIAN_API36_V3_4_INFRA_BLOCKED", payload["classification"])
        self.assertIn("FAILED_GATES", payload["failure_reason"])

    def test_valid_exact_head_auto_pass_is_preserved(self):
        process = self.finalize()
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertEqual("YUJIAN_API36_V3_4_FULL_ACCEPTANCE_PASS", payload["classification"])
        self.assertIs(payload["AUTO_SMOKE_PASS"], True)
        self.assertEqual(4096, payload["avd_ram_mb"])
        self.assertEqual(512, payload["requested_vm_heap_mb"])
        self.assertEqual(576, payload["effective_vm_heap_mb"])
        self.assertTrue(payload["API36_RESOURCE_CONTRACT_PASS"])
        self.assertTrue(payload["app_apk_sha256"])
        self.assertIn("runtime-result.json", (self.evidence_dir / "evidence-sha256sums.txt").read_text())
        self.assertFalse((self.evidence_dir / "summary-finalization-error.txt").exists())

    def test_runner_failure_downgrades_a_prior_auto_flag(self):
        process = self.finalize(smoke_result="failure")
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertEqual("YUJIAN_API36_V3_4_INFRA_BLOCKED", payload["classification"])
        self.assertIn("API36_RUNNER", payload["failure_reason"])
        self.assertIs(payload["AUTO_SMOKE_PASS"], False)

    def test_resource_gate_requires_the_generated_effective_profile(self):
        (self.evidence_dir / "hardware-qemu-effective.ini").unlink()
        process = self.finalize()
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertIs(payload["API36_RESOURCE_CONTRACT_PASS"], False)
        self.assertEqual("YUJIAN_API36_V3_4_INFRA_BLOCKED", payload["classification"])
        self.assertIn("RESOURCE_EVIDENCE_FILE_MISSING:hardware-qemu-effective.ini", payload["resource_contract_failure_reason"])

    def test_missing_runtime_source_sha_cannot_be_filled_from_expected_sha(self):
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        payload.pop("source_sha")
        self.result_path.write_text(json.dumps(payload), encoding="utf-8")
        process = self.finalize()
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertIsNone(payload.get("source_sha"))
        self.assertEqual("YUJIAN_API36_V3_4_INFRA_BLOCKED", payload["classification"])
        self.assertIn("RUNTIME_RESULT_SOURCE_SHA_MISSING", payload["failure_reason"])
        self.assertIs(payload["AUTO_SMOKE_PASS"], False)

    def test_boot_failure_cannot_keep_auto_pass(self):
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        payload["EMULATOR_BOOT_PASS"] = False
        self.result_path.write_text(json.dumps(payload), encoding="utf-8")
        process = self.finalize()
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertEqual("YUJIAN_API36_V3_4_INFRA_BLOCKED", payload["classification"])
        self.assertIn("EMULATOR_BOOT", payload["failure_reason"])
        self.assertIs(payload["AUTO_SMOKE_PASS"], False)

    def test_missing_classifier_instrumentation_cannot_keep_auto_pass(self):
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        payload["instrumentation_cases"].pop("classifier_tensor_binding")
        payload["CLASSIFIER_TFLITE_RUNTIME_PASS"] = False
        payload["API36_INSTRUMENTATION_PASS"] = False
        self.result_path.write_text(json.dumps(payload), encoding="utf-8")
        process = self.finalize()
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertEqual("YUJIAN_API36_V3_4_PARTIAL_PASS", payload["classification"])
        self.assertIn("CLASSIFIER_TFLITE_RUNTIME_PASS", payload["failure_reason"])
        self.assertIs(payload["AUTO_SMOKE_PASS"], False)

    def test_missing_real_home_picker_auto_cannot_keep_auto_pass(self):
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        payload["instrumentation_cases"].pop("production_home_picker_auto")
        self.result_path.write_text(json.dumps(payload), encoding="utf-8")
        process = self.finalize()
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertEqual("YUJIAN_API36_V3_4_PARTIAL_PASS", payload["classification"])
        self.assertIn("AUTO_PRODUCTION_SMOKE_PASS", payload["failure_reason"])
        self.assertIs(payload["AUTO_SMOKE_PASS"], False)

    def test_lmk_marked_classifier_case_cannot_keep_auto_pass(self):
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        payload["instrumentation_cases"]["classifier_tensor_binding"]["lmk_or_process_death_observed"] = True
        self.result_path.write_text(json.dumps(payload), encoding="utf-8")
        process = self.finalize()
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertEqual("YUJIAN_API36_V3_4_PARTIAL_PASS", payload["classification"])
        self.assertIn("CLASSIFIER_TFLITE_RUNTIME_PASS", payload["failure_reason"])
        self.assertIs(payload["AUTO_SMOKE_PASS"], False)

    def test_failed_case_diagnostics_are_visible_in_summary_and_annotations(self):
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        failed_case = payload["instrumentation_cases"]["production_home_picker_auto"]
        failed_case.update({
            "passed": False,
            "failure_phase": "SLIMSAM_VALIDATION",
            "failure_reason": "SLIMSAM_RUNTIME_EVIDENCE_INVALID:ENCODER_DEADLINE_EXCEEDED",
            "reason": "SLIMSAM_RUNTIME_EVIDENCE_INVALID:ENCODER_DEADLINE_EXCEEDED",
            "root_cause": "SLIMSAM_TIMEOUT",
            "exception": "EncoderInferenceTimeoutException",
            "command_exit_code": 1,
            "timed_out": True,
            "relevant_log_excerpt": "encoder stage exceeded shared model deadline; attempt=abc123",
        })
        payload["classification"] = "BUSINESS_LOGIC_FAILURE"
        payload["failure_reason"] = "SLIMSAM_RUNTIME_EVIDENCE_INVALID:ENCODER_DEADLINE_EXCEEDED"
        payload["AUTO_SMOKE_PASS"] = False
        payload["AUTO_PRODUCTION_SMOKE_PASS"] = False
        self.result_path.write_text(json.dumps(payload), encoding="utf-8")

        process = self.finalize(smoke_result="failure")

        summary = self.summary_path.read_text(encoding="utf-8")
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertIn("Home Picker AUTO", summary)
        self.assertIn("SLIMSAM_VALIDATION", summary)
        self.assertIn("ENCODER_DEADLINE_EXCEEDED", summary)
        self.assertIn("SLIMSAM_TIMEOUT", summary)
        self.assertIn("EncoderInferenceTimeoutException", summary)
        self.assertIn("encoder stage exceeded shared model deadline", summary)
        self.assertIn("::error title=API36 Test C — Home picker AUTO failed::", process.stdout)
        self.assertIn("root_cause=SLIMSAM_TIMEOUT", process.stdout)
        self.assertIn("ENCODER_DEADLINE_EXCEEDED", process.stdout)

    def test_bad_memory_input_is_reported_and_fails_closed(self):
        process = self.finalize(corrupt_host_json=True)
        payload = json.loads(self.result_path.read_text(encoding="utf-8"))
        self.assertEqual(0, process.returncode, process.stderr)
        self.assertEqual("YUJIAN_API36_V3_4_INFRA_BLOCKED", payload["classification"])
        self.assertIs(payload["AUTO_SMOKE_PASS"], False)
        self.assertTrue(payload["failure_reason"].startswith("SMOKE_RESULT_FINALIZATION_FAILED:"))
        self.assertTrue((self.evidence_dir / "summary-finalization-error.txt").is_file())
        self.assertIn("INFRA_BLOCKED", self.summary_path.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
