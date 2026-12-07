#!/usr/bin/env python3
"""Publish a fail-closed API36 smoke summary and evidence hashes."""

from __future__ import annotations

import argparse
import hashlib
import json
import pathlib
import re
import sys
import traceback
from typing import Any

try:
    from .verify_api36_resource_contract import verify_report
except ImportError:
    from verify_api36_resource_contract import verify_report


TEST_A = "com.yujian.ai.ClassifierRealTfliteTensorBindingTest#packagedClassifierRunsWithFrozenTensorBinding"
TEST_B = "com.yujian.ai.RecognitionRevealProductionRuntimeTest#realNightCatchHandoffDrivesTheNativeResultReveal"
TEST_C = "com.yujian.ai.RecognitionResultHandoffProductionNavigationTest#hostedApi36HomePickerAutoRecognitionCompletesResultHandoff"
INSTRUMENTATION_CASES = (
    ("Test A — Classifier TFLite", "classifier_tensor_binding", TEST_A),
    ("Test B — Production reveal", "production_night_catch_reveal", TEST_B),
    ("Test C — Home picker AUTO", "production_home_picker_auto", TEST_C),
)


def _case_passes(value: Any, expected_test: str) -> bool:
    return (
        isinstance(value, dict)
        and value.get("test") == expected_test
        and value.get("passed") is True
        and value.get("started") is True
        and value.get("completed") is True
        and value.get("command_exit_code") == 0
        and value.get("timed_out") is False
        and value.get("lmk_or_process_death_observed") is False
        and value.get("normal_summary") is True
        and value.get("instrumentation_codes") == [-1]
        and value.get("instrumentation_status_codes", []).count(0) == 1
    )


def _load_object(path: pathlib.Path) -> dict[str, Any]:
    value = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(value, dict):
        raise ValueError(f"{path} must contain a JSON object")
    return value


def _sha256(path: pathlib.Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def _write_hashes(evidence_dir: pathlib.Path) -> None:
    sums_path = evidence_dir / "evidence-sha256sums.txt"
    rows = []
    for path in sorted(p for p in evidence_dir.rglob("*") if p.is_file() and p != sums_path):
        rows.append(f"{_sha256(path)}  {path.relative_to(evidence_dir).as_posix()}")
    sums_path.write_text("\n".join(rows) + ("\n" if rows else ""), encoding="utf-8")


def _summary_cell(value: Any, limit: int = 1200) -> str:
    if value is None:
        return "NOT_RECORDED"
    text = re.sub(r"\s+", " ", str(value)).strip()
    text = text.replace("|", "/").replace("`", "'")
    if len(text) > limit:
        text = text[:limit] + "…"
    return text or "NOT_RECORDED"


def _append_summary(summary_path: pathlib.Path, payload: dict[str, Any]) -> None:
    fields = [
        ("BUILD_PASS", payload.get("BUILD_PASS", False)),
        ("KVM_READY", payload.get("KVM_READY", False)),
        ("EMULATOR_BOOT_PASS", payload.get("EMULATOR_BOOT_PASS", "NOT_CONFIRMED")),
        ("API36_RESOURCE_CONTRACT_PASS", payload.get("API36_RESOURCE_CONTRACT_PASS", False)),
        ("requested_vm_heap_mb", payload.get("requested_vm_heap_mb", "NOT_CONFIRMED")),
        ("effective_vm_heap_mb", payload.get("effective_vm_heap_mb", "NOT_CONFIRMED")),
        ("AUTO_SMOKE_PASS", payload.get("AUTO_SMOKE_PASS", False)),
        ("DEVICE_QA_PENDING", payload.get("DEVICE_QA_PENDING", True)),
        ("classification", payload.get("classification", "UNKNOWN")),
        ("failure_reason", payload.get("failure_reason", "UNKNOWN")),
        ("validation_reason", payload.get("validation_reason", "NOT_CONFIRMED")),
        ("instrumentation_attempted", payload.get("instrumentation_attempted", "NOT_CONFIRMED")),
        ("instrumentation_started", payload.get("instrumentation_started", "NOT_CONFIRMED")),
        ("instrumentation_command_exit_code", payload.get("instrumentation_command_exit_code", "NOT_CONFIRMED")),
        ("instrumentation_timed_out", payload.get("instrumentation_timed_out", "NOT_CONFIRMED")),
        ("CLASSIFIER_TFLITE_RUNTIME_PASS", payload.get("CLASSIFIER_TFLITE_RUNTIME_PASS", False)),
        ("PRODUCTION_REVEAL_INSTRUMENTATION_PASS", payload.get("PRODUCTION_REVEAL_INSTRUMENTATION_PASS", False)),
        ("AUTO_PRODUCTION_SMOKE_PASS", payload.get("AUTO_PRODUCTION_SMOKE_PASS", False)),
        ("API36_INSTRUMENTATION_PASS", payload.get("API36_INSTRUMENTATION_PASS", False)),
        ("APP_FORCE_STOP_VERIFIED_BETWEEN_TESTS", payload.get("APP_FORCE_STOP_VERIFIED_BETWEEN_TESTS", False)),
        ("APP_FORCE_STOP_VERIFIED_BETWEEN_REVEAL_AND_AUTO", payload.get("APP_FORCE_STOP_VERIFIED_BETWEEN_REVEAL_AND_AUTO", False)),
        ("smoke_step_outcome", payload.get("smoke_step_outcome", "NOT_CONFIRMED")),
        ("source_sha", payload.get("source_sha", "UNKNOWN")),
        ("app_apk_sha256", payload.get("app_apk_sha256", "NOT_RECORDED")),
        ("android_test_apk_sha256", payload.get("android_test_apk_sha256", "NOT_RECORDED")),
        ("host_mem_available_kb", payload.get("host_mem_available_kb", "NOT_RECORDED")),
        ("host_swap_total_kb", payload.get("host_swap_total_kb", "NOT_RECORDED")),
        ("avd_ram_mb", payload.get("avd_ram_mb", "NOT_CONFIRMED")),
        ("e2e_acceptance_mode", payload.get("e2e_acceptance_mode", "LEGACY_API36_SMOKE")),
        ("single_photo_e2e_status", payload.get("single_photo_e2e_status", "NOT_RUN")),
        ("single_photo_e2e_reason", payload.get("single_photo_e2e_reason", "NOT_RECORDED")),
        ("five_photo_e2e_status", payload.get("five_photo_e2e_status", "NOT_RUN")),
        ("API36_SINGLE_PHOTO_E2E_PASS", payload.get("API36_SINGLE_PHOTO_E2E_PASS", False)),
        ("API36_FIVE_PHOTO_E2E_PASS", payload.get("API36_FIVE_PHOTO_E2E_PASS", False)),
        ("API36_E2E_ACCEPTANCE_PASS", payload.get("API36_E2E_ACCEPTANCE_PASS", False)),
        ("API36_FULL_ACCEPTANCE_PASS", payload.get("API36_FULL_ACCEPTANCE_PASS", False)),
        ("FOUR_FISH_MASK_REGRESSION_PASS", payload.get("FOUR_FISH_MASK_REGRESSION_PASS", False)),
        ("FIVE_DISTINCT_PHOTO_WORKLOAD_PASS", payload.get("FIVE_DISTINCT_PHOTO_WORKLOAD_PASS", False)),
        ("NATIVE_LIFECYCLE_PASS", payload.get("NATIVE_LIFECYCLE_PASS", False)),
        ("NATIVE_POISON_RECOVERY_PASS", payload.get("NATIVE_POISON_RECOVERY_PASS", False)),
        ("RESULT_13_5_PASS", payload.get("RESULT_13_5_PASS", False)),
        ("ALL_INSTRUMENTATION_ZERO_SKIPPED", payload.get("ALL_INSTRUMENTATION_ZERO_SKIPPED", False)),
        ("failed_acceptance_gates", payload.get("failed_acceptance_gates", [])),
    ]
    markdown = [
        "## API 36 production AUTO smoke result",
        "",
        "| Field | Value |",
        "| --- | --- |",
    ]
    for name, value in fields:
        safe_value = str(value).replace("|", "/").replace("`", "'").replace("\r", " ").replace("\n", " ")
        markdown.append(f"| `{name}` | `{safe_value}` |")
    markdown.extend([
        "",
        "### Instrumentation case details",
        "",
        "| Case | Started | Completed | Passed | Failure phase | Failure reason | Root cause | Exception | Exit | Timed out | Relevant log excerpt |",
        "| --- | --- | --- | --- | --- | --- | --- | --- | ---: | --- | --- |",
    ])
    cases = payload.get("instrumentation_cases")
    if not isinstance(cases, dict):
        cases = {}
    cases_to_report = (
        ("Single photo production E2E", "production_home_picker_auto", TEST_C)
        if payload.get("e2e_acceptance_mode") == "API36_FULL_ACCEPTANCE"
        else INSTRUMENTATION_CASES
    )
    if payload.get("e2e_acceptance_mode") == "API36_FULL_ACCEPTANCE":
        cases_to_report = (
            ("Classifier TFLite", "classifier_tensor_binding", TEST_A),
            ("Production reveal", "production_night_catch_reveal", TEST_B),
            ("Home Picker AUTO", "production_home_picker_auto", TEST_C),
        )
    for label, key, expected_test in cases_to_report:
        case = cases.get(key)
        if not isinstance(case, dict):
            case = {}
        values = (
            label,
            case.get("started", "NOT_RECORDED"),
            case.get("completed", "NOT_RECORDED"),
            case.get("passed", "NOT_RECORDED"),
            case.get("failure_phase", "NOT_RECORDED"),
            case.get("failure_reason", case.get("reason", "NOT_RECORDED")),
            case.get("root_cause", "NOT_RECORDED"),
            case.get("exception", "NOT_RECORDED"),
            case.get("command_exit_code", "NOT_RECORDED"),
            case.get("timed_out", "NOT_RECORDED"),
            case.get("relevant_log_excerpt", "NOT_RECORDED"),
        )
        markdown.append("| " + " | ".join(_summary_cell(value) for value in values) + " |")
        if case.get("test") not in (None, expected_test):
            markdown.append(f"\nExpected `{expected_test}`; observed `{_summary_cell(case.get('test'))}`.")
    markdown.extend([
        "",
        "Evidence hashes: `evidence/runtime/recognition-result-api36/evidence-sha256sums.txt`.",
    ])
    with summary_path.open("a", encoding="utf-8") as output:
        output.write("\n".join(markdown) + "\n")


def _error_annotation(classification: str, reason: str, payload: dict[str, Any] | None = None) -> None:
    def command_escape(value: str) -> str:
        return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")

    title = (
        "API36 V3.4 full acceptance failed"
        if isinstance(payload, dict) and payload.get("e2e_acceptance_mode") == "API36_FULL_ACCEPTANCE"
        else "API36 production AUTO smoke failed"
    )
    print(
        f"::error title={title}::"
        f"classification={command_escape(classification)}; reason={command_escape(reason)}"
    )
    if not isinstance(payload, dict):
        return
    if isinstance(payload, dict) and payload.get("e2e_acceptance_mode") == "API36_FULL_ACCEPTANCE":
        print(f"::error title=API36 V3.4 acceptance gates::{command_escape(','.join(payload.get('failed_acceptance_gates', [])))}")
    cases = payload.get("instrumentation_cases")
    if not isinstance(cases, dict):
        cases = {}
    for label, key, expected_test in INSTRUMENTATION_CASES:
        case = cases.get(key)
        if not _case_passes(case, expected_test):
            case = case if isinstance(case, dict) else {}
            details = (
                ("test", case.get("test", expected_test)),
                ("started", case.get("started", "NOT_RECORDED")),
                ("completed", case.get("completed", "NOT_RECORDED")),
                ("passed", case.get("passed", "NOT_RECORDED")),
                ("failure_phase", case.get("failure_phase", payload.get("failure_phase", "NOT_RECORDED"))),
                ("failure_reason", case.get("failure_reason", case.get("reason", "CASE_RESULT_MISSING"))),
                ("root_cause", case.get("root_cause", "NOT_RECORDED")),
                ("exception", case.get("exception", "NOT_RECORDED")),
                ("command_exit_code", case.get("command_exit_code", "NOT_RECORDED")),
                ("timed_out", case.get("timed_out", "NOT_RECORDED")),
                ("relevant_log_excerpt", case.get("relevant_log_excerpt", "NOT_RECORDED")),
            )
            data = "; ".join(f"{name}={command_escape(_summary_cell(value, 1400))}" for name, value in details)
            print(f"::error title=API36 {label} failed::{data}")


def _enrich(payload: dict[str, Any], args: argparse.Namespace) -> None:
    observed_source_sha = payload.get("source_sha")
    if observed_source_sha != args.source_sha:
        payload["classification"] = "INFRA_BLOCKED"
        payload["failure_reason"] = (
            "RUNTIME_RESULT_SOURCE_SHA_MISSING"
            if not observed_source_sha
            else "RUNTIME_RESULT_SOURCE_SHA_MISMATCH"
        )
        payload["AUTO_SMOKE_PASS"] = False

    payload["BUILD_PASS"] = args.build_result == "success"
    payload["smoke_step_outcome"] = args.smoke_result
    payload["KVM_READY"] = args.kvm_ready.lower() == "true"
    payload.setdefault("EMULATOR_BOOT_PASS", payload.get("emulator_boot_pass", "NOT_CONFIRMED"))
    payload.setdefault("AUTO_SMOKE_PASS", False)
    payload["DEVICE_QA_PENDING"] = True

    resource_path = args.evidence_dir / "emulator-resource-contract.json"
    resource_errors = ["RESOURCE_REPORT_MISSING"]
    if resource_path.is_file():
        try:
            resource = _load_object(resource_path)
            resource_errors = verify_report(resource_path, args.source_sha)
            payload["requested_vm_heap_mb"] = resource.get("requested_vm_heap_mb")
            payload["effective_vm_heap_mb"] = resource.get("effective_vm_heap_mb")
            payload["emulator_resource_contract_sha256"] = _sha256(resource_path)
            payload["emulator_resource_contract"] = resource
        except Exception as exc:
            resource_errors = [f"RESOURCE_REPORT_INVALID:{type(exc).__name__}:{exc}"]
    payload["API36_RESOURCE_CONTRACT_PASS"] = not resource_errors
    if resource_errors:
        payload["resource_contract_failure_reason"] = ";".join(resource_errors)

    payload["runner_classification"] = payload.get("runner_classification", payload.get("classification", "UNKNOWN"))
    full_mode = payload.get("e2e_acceptance_mode") == "API36_FULL_ACCEPTANCE"
    payload["API36_SINGLE_PHOTO_E2E_PASS"] = payload.get("single_photo_e2e_status") == "PASS"
    payload["API36_FIVE_PHOTO_E2E_PASS"] = payload.get("five_photo_e2e_status") == "PASS"
    payload["API36_E2E_ACCEPTANCE_PASS"] = payload.get("API36_FULL_ACCEPTANCE_PASS") is True

    required_fields = (
        "BUILD_PASS", "KVM_READY", "EMULATOR_BOOT_PASS", "API36_RESOURCE_CONTRACT_PASS",
        "CLASSIFIER_TFLITE_RUNTIME_PASS", "PRODUCTION_REVEAL_INSTRUMENTATION_PASS",
        "FOUR_FISH_MASK_REGRESSION_PASS", "FIVE_DISTINCT_PHOTO_WORKLOAD_PASS",
        "TEN_CACHE_MISS_PASS", "FIVE_CACHE_HIT_PASS", "THREE_COLD_START_PASS",
        "FISHMASK_DEMO_PERFORMANCE_BASELINE_PASS", "AUTO_PRODUCTION_SMOKE_PASS",
        "NATIVE_LIFECYCLE_PASS", "NATIVE_POISON_RECOVERY_PASS", "RESULT_13_5_PASS",
        "API36_INSTRUMENTATION_PASS", "ALL_INSTRUMENTATION_ZERO_SKIPPED",
        "API36_FULL_ACCEPTANCE_PASS",
    )
    failed_gates = [field for field in required_fields if payload.get(field) is not True]
    cases = payload.get("instrumentation_cases")
    if not isinstance(cases, dict):
        cases = {}
    for key, expected_test, gate in (
        ("classifier_tensor_binding", TEST_A, "CLASSIFIER_TFLITE_RUNTIME_PASS"),
        ("production_night_catch_reveal", TEST_B, "PRODUCTION_REVEAL_INSTRUMENTATION_PASS"),
        ("production_home_picker_auto", TEST_C, "AUTO_PRODUCTION_SMOKE_PASS"),
    ):
        if not _case_passes(cases.get(key), expected_test):
            failed_gates.append(f"INSTRUMENTATION_CASE:{gate}")
    cold_starts = cases.get("cold_start_session_preload")
    if not isinstance(cold_starts, list) or len(cold_starts) != 3 or any(
        not _case_passes(case, "com.yujian.ai.FishMaskApi36PerformanceBaselineTest#coldStartWaitsForRealVisionAndDecoderSessions")
        for case in cold_starts
    ):
        failed_gates.append("INSTRUMENTATION_CASE:THREE_COLD_START_PASS")
    if not _case_passes(
        cases.get("fishmask_demo_performance_baseline"),
        "com.yujian.ai.FishMaskApi36PerformanceBaselineTest#tenPresetFishCacheMissesRunProductionRecognitionAndMask",
    ):
        failed_gates.append("INSTRUMENTATION_CASE:FISHMASK_DEMO_PERFORMANCE_BASELINE_PASS")
    if not full_mode:
        failed_gates.append("API36_FULL_ACCEPTANCE_MODE")
    if observed_source_sha != args.source_sha:
        failed_gates.append("SOURCE_SHA")
    if args.build_result != "success":
        failed_gates.append("BUILD")
    if args.kvm_ready.lower() != "true":
        failed_gates.append("KVM")
    if payload.get("EMULATOR_BOOT_PASS") is not True:
        failed_gates.append("EMULATOR_BOOT")
    business_runner_failure = payload.get("runner_classification") in {
        "BUSINESS_LOGIC_FAILURE", "PERFORMANCE_BASELINE_FAILED", "RESOURCE_EXHAUSTED"
    }
    if args.smoke_result != "success" and not business_runner_failure:
        failed_gates.append("API36_RUNNER")
    failed_gates = list(dict.fromkeys(failed_gates))

    infra_gate_failures = {"API36_FULL_ACCEPTANCE_MODE", "SOURCE_SHA", "BUILD", "KVM", "EMULATOR_BOOT", "API36_RESOURCE_CONTRACT_PASS", "API36_RUNNER"}
    if not failed_gates:
        payload["classification"] = "YUJIAN_API36_V3_4_FULL_ACCEPTANCE_PASS"
        payload["API36_FULL_ACCEPTANCE_PASS"] = True
        payload["API36_E2E_ACCEPTANCE_PASS"] = True
        payload["AUTO_SMOKE_PASS"] = True
        payload["failure_reason"] = "NONE"
    else:
        payload["API36_FULL_ACCEPTANCE_PASS"] = False
        payload["API36_E2E_ACCEPTANCE_PASS"] = False
        payload["AUTO_SMOKE_PASS"] = False
        if infra_gate_failures.intersection(failed_gates):
            final_status = "YUJIAN_API36_V3_4_INFRA_BLOCKED"
        elif payload.get("runner_classification") in {"INFRA_BLOCKED", "MEMORY_DIAGNOSTIC_EVIDENCE_WRITE_FAILED"}:
            final_status = "YUJIAN_API36_V3_4_INFRA_BLOCKED"
        elif payload.get("runner_classification") in {"BUSINESS_LOGIC_FAILURE", "PERFORMANCE_BASELINE_FAILED", "RESOURCE_EXHAUSTED"}:
            final_status = "YUJIAN_API36_V3_4_RUNTIME_FAILED"
        elif payload.get("CLASSIFIER_TFLITE_RUNTIME_PASS") is True or payload.get("PRODUCTION_REVEAL_INSTRUMENTATION_PASS") is True:
            final_status = "YUJIAN_API36_V3_4_PARTIAL_PASS"
        else:
            final_status = "YUJIAN_API36_V3_4_RUNTIME_FAILED"
        payload["classification"] = final_status
        prior_reason = payload.get("failure_reason") or "ACCEPTANCE_GATES_INCOMPLETE"
        payload["failure_reason"] = f"{prior_reason};FAILED_GATES={','.join(failed_gates)}"
        payload["failed_acceptance_gates"] = failed_gates

    for field, filename in (
        ("app_apk_sha256", "app-debug.apk"),
        ("android_test_apk_sha256", "app-debug-androidTest.apk"),
    ):
        apk = args.apk_dir / filename
        if apk.is_file():
            payload[field] = _sha256(apk)

    host_json = args.evidence_dir / "host-memory-preflight.json"
    if host_json.is_file():
        host = _load_object(host_json)
        for field in ("mem_total_kb", "mem_available_kb", "swap_total_kb", "swap_free_kb"):
            if field in host:
                payload[f"host_{field}"] = host[field]

    avd_report = args.evidence_dir / "avd-config-before-launch.txt"
    if avd_report.is_file():
        avd_text = avd_report.read_text(encoding="utf-8", errors="replace")
        for expression, field in ((r"^hw\.ramSize=(\d+)(?:M)?$", "avd_ram_mb"), (r"^vm\.heapSize=(\d+)(?:M)?$", "requested_vm_heap_mb")):
            match = re.search(expression, avd_text, re.MULTILINE | re.IGNORECASE)
            if match:
                payload[field] = int(match.group(1))


def _finalize(args: argparse.Namespace) -> int:
    args.evidence_dir.mkdir(parents=True, exist_ok=True)
    try:
        payload = _load_object(args.result)
        _enrich(payload, args)
        args.result.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")
        _write_hashes(args.evidence_dir)
        _append_summary(args.summary, payload)
    except Exception as exc:  # Keep reporting fail-closed if the summary itself has bad input.
        try:
            try:
                payload = _load_object(args.result)
            except Exception:
                payload = {}
            reason = f"SMOKE_RESULT_FINALIZATION_FAILED:{type(exc).__name__}:{str(exc)[:400]}"
            payload.update({
                "source_sha": args.source_sha,
                "runner_classification": payload.get("classification", "UNKNOWN"),
                "classification": "YUJIAN_API36_V3_4_INFRA_BLOCKED",
                "e2e_acceptance_mode": "API36_FULL_ACCEPTANCE",
                "failure_reason": reason,
                "validation_reason": payload.get("validation_reason", "NOT_CONFIRMED"),
                "BUILD_PASS": args.build_result == "success",
                "KVM_READY": args.kvm_ready.lower() == "true",
                "EMULATOR_BOOT_PASS": payload.get("EMULATOR_BOOT_PASS", payload.get("emulator_boot_pass", "NOT_CONFIRMED")),
                "AUTO_SMOKE_PASS": False,
                "API36_FULL_ACCEPTANCE_PASS": False,
                "API36_E2E_ACCEPTANCE_PASS": False,
                "DEVICE_QA_PENDING": True,
                "smoke_step_outcome": args.smoke_result,
            })
            error_path = args.evidence_dir / "summary-finalization-error.txt"
            error_path.write_text(traceback.format_exc(), encoding="utf-8")
            args.result.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")
            try:
                _write_hashes(args.evidence_dir)
            except Exception as hash_exc:
                error_path.write_text(
                    traceback.format_exc() + f"\nHASH_WRITE_FAILED: {type(hash_exc).__name__}: {hash_exc}\n",
                    encoding="utf-8",
                )
            try:
                _append_summary(args.summary, payload)
            except Exception as summary_exc:
                print(f"API36_STEP_SUMMARY_WRITE_FAILED:{type(summary_exc).__name__}:{summary_exc}")
            _error_annotation("INFRA_BLOCKED", reason, payload)
            return 0
        except Exception as fallback_exc:
            reason = f"SMOKE_RESULT_FINALIZATION_AND_FALLBACK_FAILED:{type(fallback_exc).__name__}:{str(fallback_exc)[:400]}"
            print(f"API36_FINALIZATION_FATAL:{reason}")
            _error_annotation("INFRA_BLOCKED", reason, payload)
            return 0

    full_acceptance_pass = payload.get("classification") == "YUJIAN_API36_V3_4_FULL_ACCEPTANCE_PASS"
    if not full_acceptance_pass:
        _error_annotation(
            str(payload.get("classification", "UNKNOWN")),
            str(payload.get("failure_reason", "UNKNOWN")),
            payload,
        )
    elif full_acceptance_pass:
        print(f"YUJIAN_API36_V3_4_FULL_ACCEPTANCE_PASS source_sha={payload.get('source_sha')}")
    else:
        print(f"API36_PRODUCTION_AUTO_SMOKE=AUTO_SMOKE_PASS source_sha={payload['source_sha']}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--result", required=True, type=pathlib.Path)
    parser.add_argument("--evidence-dir", required=True, type=pathlib.Path)
    parser.add_argument("--summary", required=True, type=pathlib.Path)
    parser.add_argument("--apk-dir", required=True, type=pathlib.Path)
    parser.add_argument("--build-result", required=True)
    parser.add_argument("--smoke-result", required=True)
    parser.add_argument("--source-sha", required=True)
    parser.add_argument("--kvm-ready", required=True)
    args = parser.parse_args()
    return _finalize(args)


if __name__ == "__main__":
    raise SystemExit(main())
