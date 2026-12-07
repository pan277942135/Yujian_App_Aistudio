#!/usr/bin/env python3
"""Observe the running API 36 Emulator and enforce Resource Contract V3.4."""

from __future__ import annotations

from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import platform
import re
import subprocess
import sys

try:
    from .prepare_api36_emulator_avd import AvdPreparationError, normalize_generated_config
except ImportError:  # Executed as a standalone script by the smoke runner.
    from prepare_api36_emulator_avd import AvdPreparationError, normalize_generated_config


EVIDENCE_DIR = Path("evidence/runtime/recognition-result-api36")
EXPECTED_SOURCE = re.compile(r"^[0-9a-f]{40}$")
EXPECTED_EMULATOR_VERSION = "37.3.10.0"
EXPECTED_EMULATOR_BUILD_ID = "16970787"


def parse_ini_text(text: str) -> dict[str, list[str]]:
    values: dict[str, list[str]] = {}
    for line in text.splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith(("#", ";")):
            continue
        key, sep, value = stripped.partition("=")
        if sep:
            values.setdefault(key.strip(), []).append(value.strip())
    return values


def parse_memory_mb(value: str) -> int:
    match = re.fullmatch(r"(?i)\s*(\d+)\s*(?:m|mb)?\s*", value)
    if not match:
        raise ValueError(f"invalid memory value: {value!r}")
    return int(match.group(1))


def parse_mem_total_kb(meminfo: str) -> int | None:
    match = re.search(r"^MemTotal:\s*(\d+)\s+kB\s*$", meminfo, re.M)
    return int(match.group(1)) if match else None


def evaluate_avd_layers(
    config: dict[str, list[str]],
    effective: dict[str, list[str]] | None,
    *,
    requested_collected: bool = True,
    effective_collected: bool = True,
) -> tuple[dict[str, object], list[str]]:
    """Validate requested config and actual generated QEMU config separately."""
    errors: list[str] = []
    facts: dict[str, object] = {
        "requested_ram_mb": None,
        "effective_ram_mb": None,
        "requested_vm_heap_mb": None,
        "effective_vm_heap_mb": None,
        "unsupported_hw_heap_size_present": bool(config.get("hw.heapSize")),
        "effective_vm_heap_observed": False,
    }

    if requested_collected:
        for key in ("hw.cpu.ncore", "hw.ramSize", "vm.heapSize", "hw.cpu.arch", "image.sysdir.1"):
            values = config.get(key, [])
            if len(values) > 1:
                errors.append(f"PRELAUNCH_CONFIG_DUPLICATE:{key}")
        if config.get("hw.heapSize"):
            errors.append("UNSUPPORTED_HW_HEAP_SIZE_PRESENT")
    else:
        errors.append("NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH_CONFIG")

    def config_single(key: str) -> str | None:
        values = config.get(key, [])
        if len(values) != 1:
            errors.append(f"PRELAUNCH_CONFIG_{key}_NOT_UNIQUE")
            return None
        return values[0]

    if requested_collected:
        cpu = config_single("hw.cpu.ncore")
        if cpu is not None and cpu != "4":
            errors.append(f"REQUESTED_CPU_MISMATCH:{cpu}:expected=4")
        ram = config_single("hw.ramSize")
        if ram is not None:
            try:
                facts["requested_ram_mb"] = parse_memory_mb(ram)
            except ValueError:
                errors.append("REQUESTED_RAM_INVALID")
            if facts["requested_ram_mb"] != 4096:
                errors.append(f"REQUESTED_RAM_MISMATCH:{facts['requested_ram_mb']}:expected=4096")
        requested_heap = config_single("vm.heapSize")
        if requested_heap is not None:
            try:
                facts["requested_vm_heap_mb"] = parse_memory_mb(requested_heap)
            except ValueError:
                errors.append("REQUESTED_VM_HEAP_INVALID")
            if facts["requested_vm_heap_mb"] != 512:
                errors.append(f"REQUESTED_VM_HEAP_MISMATCH:{facts['requested_vm_heap_mb']}:expected=512")
        arch = config_single("hw.cpu.arch")
        if arch is not None and arch.lower() != "x86_64":
            errors.append(f"REQUESTED_ABI_MISMATCH:{arch}:expected=x86_64")
        image = config_single("image.sysdir.1")
        if image is not None and not image.replace("\\", "/").rstrip("/").endswith(
            "system-images/android-36/google_apis/x86_64"
        ):
            errors.append(f"REQUESTED_SYSTEM_IMAGE_MISMATCH:{image}")

    if not effective_collected:
        errors.append("NOT_COLLECTED_UPSTREAM_FAILURE:EFFECTIVE_HARDWARE_QEMU_INI")
        return facts, errors
    if effective is None:
        errors.append("EFFECTIVE_HARDWARE_QEMU_INI_NOT_FOUND")
        return facts, errors

    for key in ("hw.ramSize", "vm.heapSize"):
        if len(effective.get(key, [])) > 1:
            errors.append(f"EFFECTIVE_CONFIG_DUPLICATE:{key}")
    if effective.get("hw.heapSize"):
        facts["unsupported_hw_heap_size_present"] = True
        errors.append("UNSUPPORTED_HW_HEAP_SIZE_PRESENT_IN_EFFECTIVE_CONFIG")

    for key, field, expected in (
        ("hw.ramSize", "effective_ram_mb", 4096),
        ("vm.heapSize", "effective_vm_heap_mb", 576),
    ):
        values = effective.get(key, [])
        if len(values) != 1:
            if key == "vm.heapSize":
                errors.append("EFFECTIVE_VM_HEAP_NOT_OBSERVED")
            else:
                errors.append(f"EFFECTIVE_CONFIG_{key}_NOT_UNIQUE")
            continue
        if key == "vm.heapSize":
            facts["effective_vm_heap_observed"] = True
        try:
            facts[field] = parse_memory_mb(values[0])
        except ValueError:
            errors.append(f"EFFECTIVE_CONFIG_{key}_INVALID")
            continue
        if facts[field] != expected:
            errors.append(f"EFFECTIVE_{key.upper()}_MISMATCH:{facts[field]}:expected={expected}")

    return facts, errors


def validate_resource_contract(report: dict[str, object], expected_source_sha: str) -> list[str]:
    """Enforce the exact V3.4 report contract, including its provenance."""
    errors: list[str] = []
    upstream_incomplete = report.get("status") != "PASS" or report.get("resource_gate") != "PASS"

    def missing(field: str, value: object) -> bool:
        if value is not None and value not in ("", "NOT_OBSERVED", "NOT_CAPTURED", "unknown"):
            return False
        if upstream_incomplete:
            errors.append(f"RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:{field}")
        else:
            errors.append(f"RESOURCE_REPORT_REQUIRED_FIELD_MISSING:{field}")
        return True
    if report.get("contract_version") != "API36_RESOURCE_CONTRACT_V3_4":
        errors.append("RESOURCE_CONTRACT_VERSION_MISMATCH")
    if not EXPECTED_SOURCE.fullmatch(expected_source_sha or ""):
        errors.append("EXPECTED_SOURCE_SHA_INVALID")
    if report.get("source_sha") != expected_source_sha:
        errors.append("RESOURCE_REPORT_SOURCE_SHA_MISMATCH")
    if not isinstance(report.get("timestamp_utc"), str) or not report["timestamp_utc"]:
        errors.append("RESOURCE_REPORT_TIMESTAMP_MISSING")
    if report.get("test_stage") != "POST_BOOT_RESOURCE_GATE":
        errors.append("RESOURCE_REPORT_TEST_STAGE_MISMATCH")
    if report.get("status") != "PASS" or report.get("resource_gate") != "PASS":
        errors.append("RESOURCE_GATE_NOT_PASS")
    if report.get("failures") not in (None, []):
        errors.append("RESOURCE_REPORT_HAS_FAILURES")

    expected = {
        "runner": "ubuntu-24.04",
        "kvm_ready": True,
        "emulator_version": EXPECTED_EMULATOR_VERSION,
        "emulator_build_id": EXPECTED_EMULATOR_BUILD_ID,
        "api_level": 36,
        "abi": "x86_64",
        "cpu_cores": 4,
        "requested_ram_mb": 4096,
        "effective_ram_mb": 4096,
        "requested_vm_heap_mb": 512,
        "effective_vm_heap_mb": 576,
        "normalization_reason": "AOSP_RAM_BASED_MINIMUM",
        "unsupported_hw_heap_size_present": False,
        "guest_dalvik_vm_heapsize_mb": 576,
    }
    for key, value in expected.items():
        actual = report.get(key)
        if missing(key, actual):
            continue
        if actual != value:
            errors.append(f"RESOURCE_REPORT_FIELD_MISMATCH:{key}:expected={value}:actual={report.get(key)}")
    guest_mem_total = report.get("guest_mem_total_kb")
    if missing("guest_mem_total_kb", guest_mem_total):
        pass
    elif not isinstance(guest_mem_total, int) or not 3840 * 1024 <= guest_mem_total <= 4096 * 1024:
        errors.append(f"RESOURCE_REPORT_GUEST_RAM_OUT_OF_RANGE:{guest_mem_total}")
    if missing("boot_completed", report.get("boot_completed")):
        pass
    elif report.get("boot_completed") != "1":
        errors.append(f"RESOURCE_REPORT_GUEST_BOOT_NOT_COMPLETE:{report.get('boot_completed')}")
    for key in (
        "config_sha256", "postlaunch_config_sha256", "generated_config_sha256",
        "hardware_qemu_ini_sha256", "emulator_binary_sha256",
    ):
        value = report.get(key)
        if missing(key, value):
            continue
        if not isinstance(value, str) or not re.fullmatch(r"[0-9a-f]{64}", value):
            errors.append(f"RESOURCE_REPORT_HASH_MISSING_OR_INVALID:{key}")
    if report.get("effective_vm_heap_observed") is not True:
        errors.append("EFFECTIVE_VM_HEAP_NOT_OBSERVED")
    if report.get("guest_proc_swaps_status") not in {"READABLE", "UNAVAILABLE"}:
        if missing("guest_proc_swaps_status", report.get("guest_proc_swaps_status")):
            pass
        else:
            errors.append("RESOURCE_REPORT_GUEST_SWAPS_STATUS_INVALID")
    emulator_binary = report.get("emulator_binary")
    if missing("emulator_binary", emulator_binary):
        pass
    elif not isinstance(emulator_binary, str):
        errors.append("RESOURCE_REPORT_EMULATOR_BINARY_INVALID")
    emulator_probe = report.get("emulator_probe")
    if not isinstance(emulator_probe, dict):
        missing("emulator_probe", emulator_probe)
    else:
        version_probe = emulator_probe.get("version")
        if not isinstance(version_probe, dict) or version_probe.get("return_code") != 0:
            errors.append("RESOURCE_EMULATOR_VERSION_PROBE_NOT_PASS")
        if emulator_probe.get("binary_sha256") != report.get("emulator_binary_sha256"):
            errors.append("RESOURCE_EMULATOR_VERSION_PROBE_BINARY_SHA256_MISMATCH")
        if emulator_probe.get("executable") != emulator_binary:
            errors.append("RESOURCE_EMULATOR_VERSION_PROBE_BINARY_PATH_MISMATCH")
    actual_launch = report.get("actual_launch")
    if not isinstance(actual_launch, dict):
        missing("actual_launch", actual_launch)
    elif actual_launch.get("status") != "OBSERVED":
        if missing("actual_launch.processes", actual_launch.get("status")):
            pass
        else:
            errors.append("RESOURCE_ACTUAL_EMULATOR_PROCESS_NOT_OBSERVED")
    else:
        processes = actual_launch.get("processes")
        if not isinstance(processes, list) or not any(
            isinstance(item, dict)
            and item.get("binary_sha256_matches_prelaunch") is True
            and item.get("has_expected_avd_argument") is True
            for item in processes
        ):
            errors.append("RESOURCE_ACTUAL_EMULATOR_PROCESS_IDENTITY_MISMATCH")
    if report.get("vm_heap_request_action") not in {
        "ADDED_REQUEST", "RETAINED_512_REQUEST", "REPLACED_AOSP_DEFAULT_228_WITH_512",
    }:
        errors.append("RESOURCE_REPORT_VM_HEAP_REQUEST_ACTION_INVALID")
    prior_value = report.get("vm_heap_request_prior_value")
    if prior_value is not None and not isinstance(prior_value, str):
        errors.append("RESOURCE_REPORT_VM_HEAP_REQUEST_PRIOR_VALUE_INVALID")
    normalizations = report.get("requested_config_normalizations")
    if not isinstance(normalizations, dict):
        missing("requested_config_normalizations", normalizations)
    else:
        expected_requested = {
            "hw.cpu.ncore": "4",
            "hw.ramSize": "4096M",
            "vm.heapSize": "512",
            "hw.cpu.arch": "x86_64",
        }
        for key, requested_value in expected_requested.items():
            entry = normalizations.get(key)
            if not isinstance(entry, dict) or entry.get("requested_value") != requested_value:
                if entry is None and upstream_incomplete:
                    errors.append(f"RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:requested_config_normalizations.{key}")
                else:
                    errors.append(f"RESOURCE_REPORT_CONFIG_NORMALIZATION_MISMATCH:{key}")
            elif not isinstance(entry.get("prior_values"), list):
                errors.append(f"RESOURCE_REPORT_CONFIG_NORMALIZATION_PRIOR_VALUES_INVALID:{key}")
        image = normalizations.get("image.sysdir.1")
        if not isinstance(image, dict) or not isinstance(image.get("prior_values"), list):
            if image is None and upstream_incomplete:
                errors.append("RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:requested_config_normalizations.image.sysdir.1")
            else:
                errors.append("RESOURCE_REPORT_CONFIG_NORMALIZATION_MISMATCH:image.sysdir.1")
        elif not str(image.get("requested_value", "")).replace("\\", "/").rstrip("/").endswith(
            "system-images/android-36/google_apis/x86_64"
        ):
            errors.append("RESOURCE_REPORT_CONFIG_NORMALIZATION_MISMATCH:image.sysdir.1")
    return errors


def resolve_serial() -> str:
    configured = os.environ.get("ANDROID_SERIAL", "").strip()
    if configured:
        return configured
    output = subprocess.run(
        ["adb", "devices"], check=True, capture_output=True, text=True, timeout=15,
    ).stdout
    devices = [line.split()[0] for line in output.splitlines()[1:]
               if len(line.split()) >= 2 and line.split()[1] == "device"]
    emulators = [serial for serial in devices if serial.startswith("emulator-")]
    if len(emulators) != 1 or len(devices) != 1:
        raise ValueError(f"expected one online emulator, found {devices}")
    return emulators[0]


def adb(serial: str, *args: str, timeout: int = 45) -> str:
    return subprocess.run(
        ["adb", "-s", serial, *args], check=True, capture_output=True,
        text=True, timeout=timeout,
    ).stdout.replace("\r", "").strip()


def _hash_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def _host_release() -> dict[str, str]:
    try:
        return platform.freedesktop_os_release()
    except (AttributeError, OSError):
        result: dict[str, str] = {}
        for line in Path("/etc/os-release").read_text(encoding="utf-8").splitlines():
            key, sep, value = line.partition("=")
            if sep:
                result[key] = value.strip().strip('"')
        return result


def _write_text(path: Path, value: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(value.rstrip() + "\n", encoding="utf-8")


def read_requested_avd_profile(snapshot_path: Path) -> tuple[dict[str, list[str]], str | None]:
    """Read the immutable config captured before launch, never the live AVD file."""
    if not snapshot_path.is_file():
        return {}, None
    text = snapshot_path.read_text(encoding="utf-8")
    return parse_ini_text(text), _hash_file(snapshot_path)


def capture_guest_swaps(serial: str) -> tuple[str, str, str | None]:
    """Collect guest swap diagnostics without blocking the resource contract."""
    try:
        return "READABLE", adb(serial, "shell", "cat", "/proc/swaps"), None
    except subprocess.CalledProcessError as error:
        detail = (error.stderr or error.stdout or str(error)).strip()
        return (
            "UNAVAILABLE",
            f"UNAVAILABLE: guest /proc/swaps could not be read\n{detail}",
            detail[:500],
        )


def capture_host_emulator_processes(
    expected_binary: str | None,
    expected_sha256: str | None,
    avd_name: str,
) -> dict[str, object]:
    """Record the live host Emulator process identity without inferring its version."""
    result = subprocess.run(
        ["ps", "-eo", "pid=,args="], check=False, capture_output=True,
        text=True, timeout=15,
    )
    observed: list[dict[str, object]] = []
    for line in result.stdout.splitlines():
        match = re.match(r"\s*(\d+)\s+(.*)", line)
        if not match:
            continue
        pid, command = int(match.group(1)), match.group(2)
        if "emulator" not in command.lower() or "-port" not in command:
            continue
        proc_exe = Path(f"/proc/{pid}/exe")
        try:
            executable = str(proc_exe.resolve(strict=True))
            binary_sha = _hash_file(proc_exe)
        except OSError:
            executable = "UNAVAILABLE"
            binary_sha = None
        try:
            expected_resolved = str(Path(expected_binary).resolve(strict=True)) if expected_binary else None
        except OSError:
            expected_resolved = None
        args = command.split()
        has_avd = any(
            args[index + 1] == avd_name
            for index, value in enumerate(args[:-1])
            if value in {"-avd", "--avd"}
        ) or f"@{avd_name}" in args
        observed.append({
            "pid": pid,
            "argv_text": command,
            "executable": executable,
            "binary_sha256": binary_sha,
            "has_expected_avd_argument": has_avd,
            "binary_sha256_matches_prelaunch": bool(expected_sha256 and binary_sha == expected_sha256),
            "executable_path_matches_prelaunch": bool(expected_resolved and executable == expected_resolved),
        })
    return {
        "ps_return_code": result.returncode,
        "ps_stderr": result.stderr,
        "avd_name": avd_name,
        "expected_binary": expected_binary,
        "expected_binary_sha256": expected_sha256,
        "processes": observed,
        "status": "OBSERVED" if observed else "NOT_OBSERVED",
        "version_build_id": "NOT_OBSERVED_FROM_RUNTIME_PROCESS",
    }


def _collect() -> tuple[dict[str, object], list[str], list[str]]:
    EVIDENCE_DIR.mkdir(parents=True, exist_ok=True)
    source_sha = os.environ.get("SOURCE_SHA") or os.environ.get("GITHUB_SHA", "")
    report: dict[str, object] = {
        "contract_version": "API36_RESOURCE_CONTRACT_V3_4",
        "source_sha": source_sha,
        "timestamp_utc": datetime.now(timezone.utc).isoformat(),
        "test_stage": "POST_BOOT_RESOURCE_GATE",
        "status": "INFRA_BLOCKED",
        "resource_gate": "FAIL",
        "runner": "unknown",
        "kvm_ready": False,
        "emulator_version": "NOT_OBSERVED",
        "emulator_build_id": "NOT_OBSERVED",
        "emulator_binary": "NOT_OBSERVED",
        "emulator_binary_sha256": None,
        "api_level": None,
        "abi": None,
        "cpu_cores": None,
        "requested_ram_mb": None,
        "effective_ram_mb": None,
        "requested_vm_heap_mb": None,
        "effective_vm_heap_mb": None,
        "effective_vm_heap_observed": False,
        "normalization_reason": None,
        "unsupported_hw_heap_size_present": False,
        "guest_dalvik_vm_heapsize": None,
        "guest_dalvik_vm_heapsize_mb": None,
        "config_sha256": None,
        "postlaunch_config_sha256": None,
        "generated_config_sha256": None,
        "vm_heap_request_action": "NOT_OBSERVED",
        "vm_heap_request_prior_value": None,
        "requested_config_normalizations": None,
        "hardware_qemu_ini_sha256": None,
        "guest_proc_swaps_status": "NOT_CAPTURED",
        "guest_proc_swaps_error": None,
        "evidence_classifications": [],
        "failures": [],
    }
    errors: list[str] = []
    lines: list[str] = []

    try:
        if not EXPECTED_SOURCE.fullmatch(source_sha):
            errors.append("SOURCE_SHA_MISSING_OR_INVALID")

        release = _host_release()
        runner = f"ubuntu-{release.get('VERSION_ID', 'unknown')}" if release.get("ID") == "ubuntu" else "unknown"
        report["runner"] = runner
        if runner != "ubuntu-24.04":
            errors.append(f"RUNNER_MISMATCH:{runner}:expected=ubuntu-24.04")
        report["host_cpu_count"] = os.cpu_count()

        avd_home_value = os.environ.get("ANDROID_AVD_HOME", "").strip()
        if not avd_home_value:
            raise ValueError("ANDROID_AVD_HOME is unset")
        avd_home = Path(avd_home_value)
        avd_name = os.environ.get("YUJIAN_API36_AVD_NAME", "test")
        avd_dir = avd_home / f"{avd_name}.avd"
        config_path = avd_dir / "config.ini"
        hardware_path = avd_dir / "hardware-qemu.ini"
        prelaunch_path = EVIDENCE_DIR / "avd-prelaunch-report.json"
        if not config_path.is_file():
            raise ValueError("AVD config.ini is missing")
        prelaunch: dict[str, object] = {}
        if prelaunch_path.is_file():
            try:
                loaded_prelaunch = json.loads(prelaunch_path.read_text(encoding="utf-8"))
                if isinstance(loaded_prelaunch, dict):
                    prelaunch = loaded_prelaunch
                else:
                    errors.append("PRELAUNCH_REPORT_NOT_OBJECT")
            except json.JSONDecodeError as error:
                errors.append(f"PRELAUNCH_REPORT_INVALID:{error}")
        else:
            errors.append("PRELAUNCH_REPORT_MISSING")
            report["evidence_classifications"].append(
                "NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH_REPORT"
            )
        if prelaunch.get("status") != "PRELAUNCH_CONFIG_PASS":
            errors.append("PRELAUNCH_CONFIG_NOT_PASS")
            phase = prelaunch.get("failure_phase") or "UNKNOWN_PHASE"
            report["evidence_classifications"].append(
                f"UPSTREAM_PRELAUNCH_FAILURE:{phase}"
            )
            if prelaunch.get("failure_reason"):
                errors.append(f"PRELAUNCH_FAILURE_REASON:{prelaunch['failure_reason']}")

        # config.ini can be rewritten by the Emulator during startup (including
        # vm.heapSize normalization). The immutable pre-launch snapshot is the
        # source of truth for requested values; the live config is retained as
        # separate post-launch evidence only.
        before_path = EVIDENCE_DIR / "avd-config-before-launch.txt"
        config_values, requested_config_sha256 = read_requested_avd_profile(before_path)
        effective_values = (
            parse_ini_text(hardware_path.read_text(encoding="utf-8"))
            if hardware_path.is_file() else None
        )
        facts, layer_errors = evaluate_avd_layers(
            config_values,
            effective_values,
            requested_collected=requested_config_sha256 is not None,
            effective_collected=hardware_path.is_file(),
        )
        report.update(facts)
        errors.extend(layer_errors)
        report["evidence_classifications"].extend(
            item for item in layer_errors
            if item.startswith("NOT_COLLECTED_UPSTREAM_FAILURE:")
        )
        if requested_config_sha256 is not None:
            report["config_sha256"] = requested_config_sha256
        else:
            classification = "NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH_CONFIG_SNAPSHOT"
            errors.append(classification)
            report["evidence_classifications"].append(classification)
        report["postlaunch_config_sha256"] = _hash_file(config_path)
        shutil_path = EVIDENCE_DIR / "avd-config-after-launch.ini"
        shutil_path.write_bytes(config_path.read_bytes())
        generated_path = EVIDENCE_DIR / "avd-config-generated.txt"
        if not generated_path.is_file():
            errors.append("GENERATED_AVD_CONFIG_SNAPSHOT_MISSING")
        if hardware_path.is_file():
            report["hardware_qemu_ini_sha256"] = _hash_file(hardware_path)
            (EVIDENCE_DIR / "hardware-qemu-effective.ini").write_bytes(hardware_path.read_bytes())

        if prelaunch:
            report["prelaunch_report_sha256"] = _hash_file(prelaunch_path)
            if prelaunch.get("source_sha") != source_sha:
                errors.append("PRELAUNCH_SOURCE_SHA_MISMATCH")
            report["emulator_version"] = prelaunch.get("emulator_version", "NOT_OBSERVED")
            report["emulator_build_id"] = str(prelaunch.get("emulator_build_id", "NOT_OBSERVED"))
            report["emulator_binary"] = prelaunch.get("emulator_binary", "NOT_OBSERVED")
            report["emulator_binary_sha256"] = prelaunch.get("emulator_binary_sha256")
            report["generated_config_sha256"] = prelaunch.get("generated_config_sha256")
            report["vm_heap_request_action"] = prelaunch.get("vm_heap_request_action", "NOT_OBSERVED")
            report["vm_heap_request_prior_value"] = prelaunch.get("vm_heap_request_prior_value")
            report["requested_config_normalizations"] = prelaunch.get("requested_config_normalizations")
            report["emulator_probe"] = prelaunch.get("emulator_probe")
            prelaunch_config_sha = prelaunch.get("config_sha256")
            if prelaunch_config_sha is None:
                classification = "NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH.config_sha256"
                report["evidence_classifications"].append(classification)
                errors.append(classification)
            elif report.get("config_sha256") is None:
                classification = "NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH_CONFIG_SNAPSHOT"
                report["evidence_classifications"].append(classification)
                errors.append(classification)
            elif prelaunch_config_sha != report["config_sha256"]:
                errors.append("PRELAUNCH_CONFIG_SHA256_MISMATCH")
            probe = prelaunch.get("emulator_probe")
            expected_binary = (
                probe.get("executable") if isinstance(probe, dict) else prelaunch.get("emulator_binary")
            )
            expected_binary_sha = prelaunch.get("emulator_binary_sha256")
            runtime_identity = capture_host_emulator_processes(
                expected_binary if isinstance(expected_binary, str) else None,
                expected_binary_sha if isinstance(expected_binary_sha, str) else None,
                avd_name,
            )
            report["actual_launch"] = runtime_identity
            _write_text(
                EVIDENCE_DIR / "emulator-host-processes.json",
                json.dumps(runtime_identity, indent=2, sort_keys=True),
            )
            if runtime_identity["status"] != "OBSERVED":
                errors.append("ACTUAL_EMULATOR_PROCESS_NOT_OBSERVED")
            elif expected_binary_sha and not any(
                item["binary_sha256_matches_prelaunch"] and item["has_expected_avd_argument"]
                for item in runtime_identity["processes"]
            ):
                errors.append("ACTUAL_EMULATOR_PROCESS_IDENTITY_MISMATCH")
            if not expected_binary_sha:
                classification = "NOT_COLLECTED_UPSTREAM_FAILURE:EMULATOR_BINARY_SHA256"
                report["evidence_classifications"].append(classification)
                errors.append(classification)
        else:
            classification = "NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH_REPORT_CONTENTS"
            report["evidence_classifications"].append(classification)
            errors.append(classification)
        if report["emulator_version"] not in ("NOT_OBSERVED", EXPECTED_EMULATOR_VERSION):
            errors.append("EMULATOR_VERSION_MISMATCH")
        if report["emulator_build_id"] not in ("NOT_OBSERVED", EXPECTED_EMULATOR_BUILD_ID):
            errors.append("EMULATOR_BUILD_ID_MISMATCH")
        if report["emulator_version"] == "NOT_OBSERVED" and not any(
            error.startswith("PRELAUNCH_FAILURE_REASON:") for error in errors
        ):
            errors.append("PRELAUNCH_EMULATOR_VERSION_NOT_OBSERVED")
        if report["emulator_build_id"] == "NOT_OBSERVED" and not any(
            error.startswith("PRELAUNCH_FAILURE_REASON:") for error in errors
        ):
            errors.append("PRELAUNCH_EMULATOR_BUILD_ID_NOT_OBSERVED")
        if generated_path.is_file():
            generated_hash = report.get("generated_config_sha256")
            if generated_hash is None:
                classification = "NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH.generated_config_sha256"
                report["evidence_classifications"].append(classification)
                errors.append(classification)
            elif _hash_file(generated_path) != generated_hash:
                errors.append("GENERATED_AVD_CONFIG_SHA256_MISMATCH")
            try:
                _, expected_normalizations = normalize_generated_config(
                    generated_path.read_text(encoding="utf-8")
                )
                heap_normalization = expected_normalizations["vm.heapSize"]
                expected_heap_action = heap_normalization["action"]
                heap_prior_values = heap_normalization["prior_values"]
                expected_previous_heap = ",".join(heap_prior_values) if heap_prior_values else None
                observed_normalizations = report.get("requested_config_normalizations")
                if observed_normalizations is None:
                    classification = "NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH.requested_config_normalizations"
                    report["evidence_classifications"].append(classification)
                    errors.append(classification)
                elif observed_normalizations != expected_normalizations:
                    errors.append("GENERATED_AVD_CONFIG_NORMALIZATIONS_MISMATCH")
            except AvdPreparationError as error:
                errors.append(f"GENERATED_AVD_CONFIG_NORMALIZATION_INVALID:{error}")
                expected_heap_action = "INVALID"
                expected_previous_heap = "INVALID"
            if report["vm_heap_request_action"] == "NOT_OBSERVED":
                classification = "NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH.vm_heap_request_action"
                report["evidence_classifications"].append(classification)
                errors.append(classification)
            elif report["vm_heap_request_action"] != expected_heap_action:
                errors.append("GENERATED_AVD_VM_HEAP_ACTION_MISMATCH")
            elif report["vm_heap_request_prior_value"] != expected_previous_heap:
                errors.append("GENERATED_AVD_VM_HEAP_PRIOR_VALUE_MISMATCH")

        kvm_path = EVIDENCE_DIR / "kvm-preflight.txt"
        kvm_text = kvm_path.read_text(encoding="utf-8") if kvm_path.is_file() else ""
        report["kvm_preflight_sha256"] = _hash_file(kvm_path) if kvm_path.is_file() else None
        kvm_ready = bool(
            Path("/dev/kvm").exists()
            and os.access("/dev/kvm", os.R_OK)
            and os.access("/dev/kvm", os.W_OK)
            and re.search(r"^classification=KVM_READY\s*$", kvm_text, re.M)
        )
        report["kvm_ready"] = kvm_ready
        if not kvm_ready:
            errors.append("KVM_NOT_READY")

        serial = resolve_serial()
        report["serial"] = serial
        api_level = adb(serial, "shell", "getprop", "ro.build.version.sdk")
        abi = adb(serial, "shell", "getprop", "ro.product.cpu.abi")
        boot_completed = adb(serial, "shell", "getprop", "sys.boot_completed")
        cpuinfo = adb(serial, "shell", "cat", "/proc/cpuinfo")
        meminfo = adb(serial, "shell", "cat", "/proc/meminfo")
        swaps_status, swaps, swaps_error = capture_guest_swaps(serial)
        report["guest_proc_swaps_status"] = swaps_status
        report["guest_proc_swaps_error"] = swaps_error
        dalvik_heap = adb(serial, "shell", "getprop", "dalvik.vm.heapsize")
        properties = adb(serial, "shell", "getprop", timeout=60)
        startup_log = adb(serial, "logcat", "-b", "all", "-d", "-v", "threadtime", timeout=60)
        cpu_count = len(re.findall(r"^processor\s*:\s*\d+\s*$", cpuinfo, re.M))
        mem_total = parse_mem_total_kb(meminfo)
        report.update({
            "api_level": int(api_level) if api_level.isdigit() else None,
            "abi": abi,
            "cpu_cores": cpu_count,
            "guest_mem_total_kb": mem_total,
            "guest_dalvik_vm_heapsize": dalvik_heap,
            "guest_dalvik_vm_heapsize_mb": parse_memory_mb(dalvik_heap) if dalvik_heap else None,
            "boot_completed": boot_completed,
        })
        if report["api_level"] != 36:
            errors.append(f"GUEST_API_MISMATCH:{report['api_level']}:expected=36")
        if abi != "x86_64":
            errors.append(f"GUEST_ABI_MISMATCH:{abi}:expected=x86_64")
        if cpu_count != 4:
            errors.append(f"GUEST_CPU_MISMATCH:{cpu_count}:expected=4")
        if not mem_total or not 3840 * 1024 <= mem_total <= 4096 * 1024:
            errors.append(f"GUEST_RAM_OUT_OF_RANGE:{mem_total}:expected_kb=3932160..4194304")
        if boot_completed != "1":
            errors.append(f"GUEST_BOOT_NOT_COMPLETE:{boot_completed}")
        if report["guest_dalvik_vm_heapsize_mb"] != 576:
            errors.append(
                f"GUEST_DALVIK_HEAP_MISMATCH:{report['guest_dalvik_vm_heapsize']}:expected=576m"
            )

        report["unsupported_hw_heap_size_present"] = bool(
            config_values.get("hw.heapSize") or (effective_values or {}).get("hw.heapSize")
        )
        if report["effective_vm_heap_mb"] == 576 and report["requested_vm_heap_mb"] == 512:
            report["normalization_reason"] = "AOSP_RAM_BASED_MINIMUM"

        _write_text(EVIDENCE_DIR / "device-properties.txt", properties)
        _write_text(EVIDENCE_DIR / "device-readiness.txt", f"adb_state=device\nsys.boot_completed={boot_completed}\napi_level={api_level}\nabi={abi}\nserial={serial}")
        _write_text(EVIDENCE_DIR / "guest-proc-meminfo.txt", meminfo)
        _write_text(EVIDENCE_DIR / "guest-proc-cpuinfo.txt", cpuinfo)
        _write_text(EVIDENCE_DIR / "guest-proc-swaps.txt", swaps)
        _write_text(EVIDENCE_DIR / "emulator-startup.log", startup_log)
        host_parts = []
        for label, path in (
            ("/proc/meminfo", Path("/proc/meminfo")),
            ("/proc/swaps", Path("/proc/swaps")),
            ("/proc/pressure/memory", Path("/proc/pressure/memory")),
        ):
            if path.is_file():
                host_parts.append(f"--- {label} ---\n{path.read_text(encoding='utf-8')}")
        preflight = EVIDENCE_DIR / "host-memory-preflight.txt"
        if preflight.is_file():
            host_parts.insert(0, f"--- host-memory-preflight.txt ---\n{preflight.read_text(encoding='utf-8')}")
        _write_text(EVIDENCE_DIR / "host-memory-snapshots.txt", "\n".join(host_parts))
        _write_text(
            EVIDENCE_DIR / "emulator-memory-snapshots.txt",
            f"--- guest /proc/meminfo ---\n{meminfo}\n--- guest /proc/swaps ---\n{swaps}",
        )
        lines.extend([
            f"serial={serial}",
            f"source_sha={source_sha}",
            f"runner={runner}",
            f"kvm_ready={str(kvm_ready).lower()}",
            f"emulator_version={report['emulator_version']} build_id={report['emulator_build_id']}",
            f"config.ini sha256={report['config_sha256']}",
            f"post-launch config.ini sha256={report['postlaunch_config_sha256']}",
            f"hardware-qemu.ini sha256={report['hardware_qemu_ini_sha256']}",
            f"guest /proc/swaps status={report['guest_proc_swaps_status']}",
            f"requested vm.heapSize={report['requested_vm_heap_mb']} effective vm.heapSize={report['effective_vm_heap_mb']}",
            f"requested RAM={report['requested_ram_mb']} effective RAM={report['effective_ram_mb']}",
            f"guest API={report['api_level']} ABI={report['abi']} CPU={cpu_count} MemTotal_kB={mem_total}",
            f"guest dalvik.vm.heapsize={dalvik_heap}",
        ])
    except (KeyError, OSError, ValueError, json.JSONDecodeError, subprocess.SubprocessError) as error:
        errors.append(f"{type(error).__name__}:{error}")

    report["failures"] = errors
    report["failure_reason"] = ";".join(errors) if errors else None
    report["status"] = "PASS" if not errors else "INFRA_BLOCKED"
    report["resource_gate"] = "PASS" if not errors else "FAIL"
    if not errors:
        lines.append("API36_RESOURCE_CONTRACT_PASS")
    else:
        lines.extend([f"API36_RESOURCE_CONTRACT_FAIL={error}" for error in errors])
    report_path = EVIDENCE_DIR / "emulator-resource-contract.json"
    report_path.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    _write_text(EVIDENCE_DIR / "emulator-resources.txt", "\n".join(lines))
    return report, errors, lines


def main() -> int:
    EVIDENCE_DIR.mkdir(parents=True, exist_ok=True)
    report, errors, lines = _collect()
    for line in lines:
        print(line, flush=True)
    if errors:
        print(f"::error title=API36 resource contract::{report.get('failure_reason')}", flush=True)
        return 1
    print("API36_RESOURCE_CONTRACT_PASS", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
