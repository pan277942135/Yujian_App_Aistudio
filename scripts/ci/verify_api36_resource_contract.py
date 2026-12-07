#!/usr/bin/env python3
"""Fail closed unless the produced API36 V3.4 report matches this source SHA."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import sys

try:
    from .prepare_api36_emulator_avd import AvdPreparationError, normalize_generated_config
    from .check_api36_emulator_resources import (
        evaluate_avd_layers,
        parse_ini_text,
        validate_resource_contract,
    )
except ImportError:  # Executed as a standalone script by the smoke runner.
    from prepare_api36_emulator_avd import AvdPreparationError, normalize_generated_config
    from check_api36_emulator_resources import (
        evaluate_avd_layers,
        parse_ini_text,
        validate_resource_contract,
    )


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def verify_report(path: Path, expected_source_sha: str) -> list[str]:
    if not path.is_file() or path.stat().st_size == 0:
        return ["RESOURCE_REPORT_MISSING_OR_EMPTY"]
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        return [f"RESOURCE_REPORT_INVALID:{type(error).__name__}:{error}"]
    if not isinstance(payload, dict):
        return ["RESOURCE_REPORT_NOT_OBJECT"]
    failures = validate_resource_contract(payload, expected_source_sha)
    evidence_dir = path.parent
    evidence = {
        "prelaunch_report": evidence_dir / "avd-prelaunch-report.json",
        "generated_config": evidence_dir / "avd-config-generated.txt",
        "config_before_launch": evidence_dir / "avd-config-before-launch.txt",
        "config_after_launch": evidence_dir / "avd-config-after-launch.ini",
        "effective_hardware": evidence_dir / "hardware-qemu-effective.ini",
        "emulator_version": evidence_dir / "emulator-version.txt",
        "emulator_version_probe": evidence_dir / "emulator-version-probe.json",
        "emulator_host_processes": evidence_dir / "emulator-host-processes.json",
        "device_properties": evidence_dir / "device-properties.txt",
        "device_readiness": evidence_dir / "device-readiness.txt",
        "guest_meminfo": evidence_dir / "guest-proc-meminfo.txt",
        "guest_cpuinfo": evidence_dir / "guest-proc-cpuinfo.txt",
        "guest_swaps": evidence_dir / "guest-proc-swaps.txt",
        "kvm_preflight": evidence_dir / "kvm-preflight.txt",
    }
    for key, artifact in evidence.items():
        if not artifact.is_file() or artifact.stat().st_size == 0:
            failures.append(f"RESOURCE_EVIDENCE_FILE_MISSING:{artifact.name}")

    if all(artifact.is_file() for artifact in evidence.values()):
        def compare_artifact_hash(path_key: str, report_key: str, mismatch: str) -> None:
            expected_hash = payload.get(report_key)
            if expected_hash is None:
                failures.append(f"RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:{report_key}")
            elif _sha256(evidence[path_key]) != expected_hash:
                failures.append(mismatch)

        compare_artifact_hash("generated_config", "generated_config_sha256", "RESOURCE_GENERATED_CONFIG_ARTIFACT_SHA256_MISMATCH")
        compare_artifact_hash("config_before_launch", "config_sha256", "RESOURCE_PRELAUNCH_CONFIG_ARTIFACT_SHA256_MISMATCH")
        compare_artifact_hash("config_after_launch", "postlaunch_config_sha256", "RESOURCE_POSTLAUNCH_CONFIG_ARTIFACT_SHA256_MISMATCH")
        compare_artifact_hash("effective_hardware", "hardware_qemu_ini_sha256", "RESOURCE_EFFECTIVE_HARDWARE_SHA256_MISMATCH")

        prelaunch = {}
        try:
            prelaunch = json.loads(evidence["prelaunch_report"].read_text(encoding="utf-8"))
            if prelaunch.get("source_sha") != expected_source_sha:
                failures.append("RESOURCE_PRELAUNCH_SOURCE_SHA_MISMATCH")
            if prelaunch.get("status") != "PRELAUNCH_CONFIG_PASS":
                failures.append("RESOURCE_PRELAUNCH_STATUS_NOT_PASS")
            for prelaunch_key, payload_key, mismatch in (
                ("config_sha256", "config_sha256", "RESOURCE_PRELAUNCH_CONFIG_SHA256_MISMATCH"),
                ("generated_config_sha256", "generated_config_sha256", "RESOURCE_GENERATED_CONFIG_SHA256_MISMATCH"),
                ("vm_heap_request_action", "vm_heap_request_action", "RESOURCE_VM_HEAP_REQUEST_ACTION_MISMATCH"),
                ("vm_heap_request_prior_value", "vm_heap_request_prior_value", "RESOURCE_VM_HEAP_REQUEST_PRIOR_VALUE_MISMATCH"),
                ("requested_config_normalizations", "requested_config_normalizations", "RESOURCE_CONFIG_NORMALIZATIONS_MISMATCH"),
            ):
                observed = prelaunch.get(prelaunch_key)
                expected_value = payload.get(payload_key)
                if observed is None or expected_value is None:
                    failures.append(f"RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH.{prelaunch_key}")
                elif observed != expected_value:
                    failures.append(mismatch)
            if prelaunch.get("emulator_version") != payload.get("emulator_version"):
                failures.append("RESOURCE_PRELAUNCH_EMULATOR_VERSION_MISMATCH")
            if str(prelaunch.get("emulator_build_id")) != str(payload.get("emulator_build_id")):
                failures.append("RESOURCE_PRELAUNCH_EMULATOR_BUILD_ID_MISMATCH")
            if prelaunch.get("emulator_binary") != payload.get("emulator_binary"):
                failures.append("RESOURCE_PRELAUNCH_EMULATOR_BINARY_MISMATCH")
            if prelaunch.get("emulator_binary_sha256") != payload.get("emulator_binary_sha256"):
                failures.append("RESOURCE_PRELAUNCH_EMULATOR_BINARY_SHA256_MISMATCH")
            if prelaunch.get("hardware_qemu_ini_exists_before_launch") is not False:
                failures.append("RESOURCE_PRELAUNCH_PROFILE_ALREADY_EXISTED")
            if prelaunch.get("emulator_probe") != json.loads(
                evidence["emulator_version_probe"].read_text(encoding="utf-8")
            ):
                failures.append("RESOURCE_EMULATOR_VERSION_PROBE_ARTIFACT_MISMATCH")
            if payload.get("actual_launch") != json.loads(
                evidence["emulator_host_processes"].read_text(encoding="utf-8")
            ):
                failures.append("RESOURCE_ACTUAL_LAUNCH_ARTIFACT_MISMATCH")
        except (OSError, json.JSONDecodeError, AttributeError):
            failures.append("RESOURCE_PRELAUNCH_REPORT_INVALID")

        before_text = evidence["config_before_launch"].read_text(encoding="utf-8", errors="replace")
        generated_text = evidence["generated_config"].read_text(encoding="utf-8", errors="replace")
        config_values = parse_ini_text(before_text)
        try:
            expected_before_text, expected_normalizations = normalize_generated_config(generated_text)
        except AvdPreparationError as error:
            expected_before_text = ""
            expected_normalizations = None
            failures.append(f"RESOURCE_GENERATED_CONFIG_NORMALIZATION_INVALID:{error}")
        if expected_before_text != before_text:
            failures.append("RESOURCE_NORMALIZED_CONFIG_DOES_NOT_MATCH_GENERATED_CONFIG")
        if expected_normalizations is not None:
            payload_normalizations = payload.get("requested_config_normalizations")
            if payload_normalizations is None:
                failures.append("RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:requested_config_normalizations")
            elif payload_normalizations != expected_normalizations:
                failures.append("RESOURCE_ARTIFACT_CONFIG_NORMALIZATIONS_MISMATCH")
            prelaunch_normalizations = prelaunch.get("requested_config_normalizations")
            if prelaunch_normalizations is None:
                failures.append("RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH.requested_config_normalizations")
            elif prelaunch_normalizations != expected_normalizations:
                failures.append("RESOURCE_PRELAUNCH_CONFIG_NORMALIZATIONS_MISMATCH")
            heap_normalization = expected_normalizations["vm.heapSize"]
            expected_action = heap_normalization["action"]
            heap_prior_values = heap_normalization["prior_values"]
            previous_value = ",".join(heap_prior_values) if heap_prior_values else None
        else:
            expected_action = "INVALID"
            previous_value = "INVALID"
        if payload.get("vm_heap_request_action") is None:
            failures.append("RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:vm_heap_request_action")
        elif payload.get("vm_heap_request_action") != expected_action:
            failures.append("RESOURCE_ARTIFACT_VM_HEAP_REQUEST_ACTION_MISMATCH")
        if payload.get("vm_heap_request_action") is not None and payload.get("vm_heap_request_prior_value") != previous_value:
            failures.append("RESOURCE_ARTIFACT_VM_HEAP_REQUEST_PRIOR_VALUE_MISMATCH")
        effective_values = parse_ini_text(
            evidence["effective_hardware"].read_text(encoding="utf-8", errors="replace")
        )
        _, layer_errors = evaluate_avd_layers(config_values, effective_values)
        failures.extend(f"RESOURCE_ARTIFACT_{item}" for item in layer_errors)

        version_text = evidence["emulator_version"].read_text(encoding="utf-8", errors="replace")
        if "Android emulator version 37.3.10.0" not in version_text or "build_id 16970787" not in version_text:
            failures.append("RESOURCE_EMULATOR_VERSION_ARTIFACT_MISMATCH")
        if payload.get("guest_proc_swaps_status") not in {"READABLE", "UNAVAILABLE"}:
            failures.append("RESOURCE_GUEST_SWAPS_STATUS_INVALID")
        swaps_text = evidence["guest_swaps"].read_text(encoding="utf-8", errors="replace")
        if payload.get("guest_proc_swaps_status") == "UNAVAILABLE" and not swaps_text.startswith("UNAVAILABLE:"):
            failures.append("RESOURCE_GUEST_SWAPS_UNAVAILABLE_MARKER_MISSING")
        properties = evidence["device_properties"].read_text(encoding="utf-8", errors="replace")
        if not re.search(r"^\[dalvik\.vm\.heapsize\]:\s*\[576m\]\s*$", properties, re.M):
            failures.append("RESOURCE_GUEST_DALVIK_HEAP_ARTIFACT_MISMATCH")
        if not re.search(r"^\[ro\.build\.version\.sdk\]:\s*\[36\]\s*$", properties, re.M):
            failures.append("RESOURCE_GUEST_API_ARTIFACT_MISMATCH")
        if not re.search(r"^\[ro\.product\.cpu\.abi\]:\s*\[x86_64\]\s*$", properties, re.M):
            failures.append("RESOURCE_GUEST_ABI_ARTIFACT_MISMATCH")
        readiness = evidence["device_readiness"].read_text(encoding="utf-8", errors="replace")
        for required in ("sys.boot_completed=1", "api_level=36", "abi=x86_64"):
            if required not in readiness:
                failures.append(f"RESOURCE_DEVICE_READINESS_ARTIFACT_MISMATCH:{required}")
        meminfo = evidence["guest_meminfo"].read_text(encoding="utf-8", errors="replace")
        total = re.search(r"^MemTotal:\s*(\d+)\s+kB\s*$", meminfo, re.M)
        report_total = payload.get("guest_mem_total_kb")
        if total is None or int(total.group(1)) != report_total:
            failures.append("RESOURCE_GUEST_MEMINFO_ARTIFACT_MISMATCH")
        cpuinfo = evidence["guest_cpuinfo"].read_text(encoding="utf-8", errors="replace")
        cores = len(re.findall(r"^processor\s*:\s*\d+\s*$", cpuinfo, re.M))
        if cores != payload.get("cpu_cores") or cores != 4:
            failures.append("RESOURCE_GUEST_CPUINFO_ARTIFACT_MISMATCH")
        kvm = evidence["kvm_preflight"].read_text(encoding="utf-8", errors="replace")
        if "classification=KVM_READY" not in kvm:
            failures.append("RESOURCE_KVM_ARTIFACT_MISMATCH")
    return failures


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--report",
        type=Path,
        default=Path("evidence/runtime/recognition-result-api36/emulator-resource-contract.json"),
    )
    parser.add_argument("--source-sha", default=os.environ.get("SOURCE_SHA", ""))
    args = parser.parse_args()
    failures = verify_report(args.report, args.source_sha)
    if failures:
        for failure in failures:
            print(f"API36_RESOURCE_CONTRACT_FAIL={failure}")
        return 1
    print("API36_RESOURCE_CONTRACT_PASS")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
