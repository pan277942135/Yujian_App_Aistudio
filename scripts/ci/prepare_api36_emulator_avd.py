#!/usr/bin/env python3
"""Prepare and record the frozen API 36 AVD request before emulator launch.

The Emulator Runner creates a fresh AVD. This hook only verifies its source
image, CPU/RAM settings and the requested ``vm.heapSize``. It never edits or
deletes ``hardware-qemu.ini``; effective values are observed after boot by the
independent resource gate.
"""

from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
from datetime import datetime, timezone


EVIDENCE_DIR = Path("evidence/runtime/recognition-result-api36")
EXPECTED_CONFIG = {
    "hw.cpu.ncore": "4",
    "hw.ramSize": "4096M",
    "vm.heapSize": "512",
}
AOSP_DEFAULT_VM_HEAP_MB = 228
FORBIDDEN_CONFIG = "hw.heapSize"
EXPECTED_EMULATOR_VERSION = "37.3.10.0"
EXPECTED_EMULATOR_BUILD_ID = "16970787"
EXPECTED_IMAGE_SUFFIX = "system-images/android-36/google_apis/x86_64"


class AvdPreparationError(ValueError):
    pass


def _parse_ini_text(text: str) -> dict[str, list[str]]:
    values: dict[str, list[str]] = {}
    for line in text.splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith(("#", ";")):
            continue
        key, sep, value = stripped.partition("=")
        if sep:
            values.setdefault(key.strip(), []).append(value.strip())
    return values


def _read_ini(path: Path) -> dict[str, list[str]]:
    return _parse_ini_text(path.read_text(encoding="utf-8"))


def _mb(value: str) -> int:
    match = re.fullmatch(r"(?i)\s*(\d+)\s*(?:m|mb)?\s*", value)
    if not match:
        raise AvdPreparationError(f"invalid memory value: {value!r}")
    return int(match.group(1))


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def _os_release() -> dict[str, str]:
    try:
        return platform.freedesktop_os_release()
    except (AttributeError, OSError):
        values: dict[str, str] = {}
        path = Path("/etc/os-release")
        if path.is_file():
            for line in path.read_text(encoding="utf-8").splitlines():
                key, sep, value = line.partition("=")
                if sep:
                    values[key] = value.strip().strip('"')
        return values


def _validate_emulator_version(output: str) -> dict[str, str]:
    version = re.search(r"Android emulator version\s+([0-9.]+)", output)
    build_id = re.search(r"build_id\s+(\d+)", output)
    if version is None or build_id is None:
        raise AvdPreparationError("could not parse emulator version and build_id")
    actual = {"version": version.group(1), "build_id": build_id.group(1)}
    if actual["version"] != EXPECTED_EMULATOR_VERSION:
        raise AvdPreparationError(
            f"emulator version={actual['version']} expected={EXPECTED_EMULATOR_VERSION}"
        )
    if actual["build_id"] != EXPECTED_EMULATOR_BUILD_ID:
        raise AvdPreparationError(
            f"emulator build_id={actual['build_id']} expected={EXPECTED_EMULATOR_BUILD_ID}"
        )
    return actual


def _emulator_binary_path() -> Path:
    # android-emulator-runner launches $ANDROID_HOME/emulator/emulator. Probe
    # that exact binary first so a stale ANDROID_SDK_ROOT cannot validate a
    # different Emulator build than the one that will actually start.
    android_home = os.environ.get("ANDROID_HOME", "").strip()
    if android_home:
        binary = Path(android_home) / "emulator" / "emulator"
        if not binary.is_file() or not os.access(binary, os.X_OK):
            raise AvdPreparationError(
                f"Emulator Runner binary missing or not executable: {binary}"
            )
        return binary

    sdk_root = os.environ.get("ANDROID_SDK_ROOT", "").strip()
    if sdk_root:
        binary = Path(sdk_root) / "emulator" / "emulator"
        if binary.is_file() and os.access(binary, os.X_OK):
            return binary
    located = shutil.which("emulator")
    if located:
        binary = Path(located)
        if binary.is_file() and os.access(binary, os.X_OK):
            return binary
    raise AvdPreparationError("Android Emulator binary not found")


def _emulator_version_output(binary: Path | None = None) -> str:
    binary = binary or _emulator_binary_path()
    result = subprocess.run(
        [str(binary), "-version"], check=False, capture_output=True,
        text=True, timeout=20,
    )
    output = result.stdout + result.stderr
    if result.returncode != 0:
        raise AvdPreparationError(
            f"emulator version probe exited {result.returncode}; "
            f"stdout={result.stdout.strip()!r}; stderr={result.stderr.strip()!r}"
        )
    return output


def _completed_probe(argv: list[str], *, timeout: int = 20) -> dict[str, object]:
    try:
        result = subprocess.run(
            argv, check=False, capture_output=True, text=True, timeout=timeout,
        )
        return {
            "argv": argv,
            "return_code": result.returncode,
            "stdout": result.stdout,
            "stderr": result.stderr,
            "timed_out": False,
            "timeout_seconds": timeout,
        }
    except subprocess.TimeoutExpired as error:
        stdout = error.stdout or ""
        stderr = error.stderr or ""
        if isinstance(stdout, bytes):
            stdout = stdout.decode("utf-8", errors="replace")
        if isinstance(stderr, bytes):
            stderr = stderr.decode("utf-8", errors="replace")
        return {
            "argv": argv,
            "return_code": None,
            "stdout": stdout,
            "stderr": stderr,
            "timed_out": True,
            "timeout_seconds": timeout,
        }
    except OSError as error:
        return {
            "argv": argv,
            "return_code": None,
            "stdout": "",
            "stderr": f"{type(error).__name__}: {error}",
            "timed_out": False,
            "timeout_seconds": timeout,
            "launch_error": f"{type(error).__name__}: {error}",
        }


def _emulator_probe(binary: Path) -> dict[str, object]:
    binary = Path(binary)
    resolved = binary.resolve(strict=True)
    env_names = ("PATH", "LD_LIBRARY_PATH", "ANDROID_HOME", "ANDROID_SDK_ROOT")
    environment = {name: os.environ.get(name) for name in env_names}
    env_json = json.dumps(environment, sort_keys=True, separators=(",", ":"))
    probe: dict[str, object] = {
        "executable": str(resolved),
        "is_file": resolved.is_file(),
        "is_executable": os.access(resolved, os.X_OK),
        "binary_sha256": _sha256(resolved),
        "environment": environment,
        "environment_fingerprint_sha256": hashlib.sha256(env_json.encode()).hexdigest(),
        "version": _completed_probe([str(resolved), "-version"]),
        "shell_version": _completed_probe([
            "bash", "-c", 'exec "$@"', "emulator-version-shell", str(resolved), "-version",
        ]),
        "file": _completed_probe(["file", "-L", str(resolved)]),
        "ldd": _completed_probe(["ldd", str(resolved)]),
        "actual_launch": {"status": "NOT_YET_OBSERVED"},
    }
    return probe


def _write_json(path: Path, payload: dict[str, object]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(path.suffix + ".tmp")
    temporary.write_text(json.dumps(payload, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    temporary.replace(path)


def normalize_generated_config(text: str) -> tuple[str, dict[str, dict[str, object]]]:
    """Apply frozen settings to a fresh AVD while retaining its raw input separately.

    android-emulator-runner appends its ``cores`` and ``ram-size`` inputs to
    config.ini. The workflow intentionally leaves those inputs unset and passes
    runtime flags instead. Identical profile duplicates are collapsed with
    their original values recorded; conflicting entries remain a hard error.
    """
    lines = text.splitlines()
    values = _parse_ini_text(text)
    if values.get(FORBIDDEN_CONFIG):
        raise AvdPreparationError(
            f"unsupported config {FORBIDDEN_CONFIG} is present: {values[FORBIDDEN_CONFIG]}"
        )

    actions: dict[str, dict[str, object]] = {}
    for key, expected in EXPECTED_CONFIG.items():
        found = values.get(key, [])
        prior = found[0] if found else None
        duplicate_values_collapsed = len(found) > 1
        if key == "hw.cpu.ncore":
            parsed = []
            for value in found:
                if not re.fullmatch(r"\d+", value) or int(value) < 1 or int(value) > 64:
                    raise AvdPreparationError(f"invalid config {key}={value!r}")
                parsed.append(int(value))
            if parsed and len(set(parsed)) != 1:
                raise AvdPreparationError(f"conflicting duplicate config {key}: {found}")
            if prior is None:
                action = "ADDED_FROZEN_REQUEST"
            else:
                action = "RETAINED_FROZEN_REQUEST" if prior == expected else "NORMALIZED_PROFILE_DEFAULT_TO_FROZEN_REQUEST"
        elif key == "hw.ramSize":
            parsed = [_mb(value) for value in found]
            if parsed and (min(parsed) <= 0 or len(set(parsed)) != 1):
                raise AvdPreparationError(f"conflicting duplicate config {key}: {found}")
            if prior is None:
                action = "ADDED_FROZEN_REQUEST"
            else:
                action = "RETAINED_FROZEN_REQUEST" if parsed[0] == _mb(expected) else "NORMALIZED_PROFILE_DEFAULT_TO_FROZEN_REQUEST"
        else:
            parsed = [_mb(value) for value in found]
            if parsed and len(set(parsed)) != 1:
                raise AvdPreparationError(f"conflicting duplicate config {key}: {found}")
            if prior is None:
                action = "ADDED_REQUEST"
            else:
                prior_mb = parsed[0]
                if prior_mb == 512:
                    action = "RETAINED_512_REQUEST"
                elif prior_mb == AOSP_DEFAULT_VM_HEAP_MB:
                    action = "REPLACED_AOSP_DEFAULT_228_WITH_512"
                else:
                    raise AvdPreparationError(
                        f"conflicting config {key}={prior} expected=512 or AOSP default 228"
                    )
        actions[key] = {
            "action": action,
            "prior_values": found,
            "requested_value": expected,
            "duplicate_values_collapsed": duplicate_values_collapsed,
        }

    for key, expected in {
        "hw.cpu.arch": "x86_64",
    }.items():
        found = values.get(key, [])
        if not found or any(value.lower() != expected for value in found):
            raise AvdPreparationError(
                f"config {key}={found or 'MISSING'} expected {expected}"
            )
        actions[key] = {
            "action": "DEDUPLICATED_IDENTICAL_VALUES" if len(found) > 1 else "VALIDATED_SINGLE_MATCHING_VALUE",
            "prior_values": found,
            "requested_value": expected,
            "duplicate_values_collapsed": len(found) > 1,
        }

    image_values = values.get("image.sysdir.1", [])
    normalized_images = [value.replace("\\", "/").rstrip("/") for value in image_values]
    if (
        not image_values
        or len(set(normalized_images)) != 1
        or not normalized_images[0].endswith(EXPECTED_IMAGE_SUFFIX)
    ):
        raise AvdPreparationError(
            f"config image.sysdir.1={image_values or 'MISSING'} expected one API36/google_apis/x86_64 image path"
        )
    actions["image.sysdir.1"] = {
        "action": "DEDUPLICATED_IDENTICAL_VALUES" if len(image_values) > 1 else "VALIDATED_SINGLE_MATCHING_VALUE",
        "prior_values": image_values,
        "requested_value": image_values[0],
        "duplicate_values_collapsed": len(image_values) > 1,
    }

    mutable_keys = set(EXPECTED_CONFIG) | {"hw.cpu.arch", "image.sysdir.1"}
    preserved = []
    for line in lines:
        key, separator, _ = line.partition("=")
        if separator and key.strip() in mutable_keys:
            continue
        preserved.append(line)
    normalized_config_entries = [
        "hw.cpu.arch=x86_64",
        f"image.sysdir.1={image_values[0]}",
        *(f"{key}={value}" for key, value in EXPECTED_CONFIG.items()),
    ]
    updated = "\n".join([*preserved, *normalized_config_entries]) + "\n"
    return updated, actions


def _validate_and_update_config(
    config_path: Path,
) -> tuple[dict[str, list[str]], dict[str, dict[str, object]]]:
    original = config_path.read_text(encoding="utf-8")
    updated, actions = normalize_generated_config(original)
    if updated != original:
        config_path.write_text(updated, encoding="utf-8")
    final = _read_ini(config_path)
    if final.get(FORBIDDEN_CONFIG):
        raise AvdPreparationError(f"unsupported config {FORBIDDEN_CONFIG} is present")
    for key, expected in EXPECTED_CONFIG.items():
        if len(final.get(key, [])) != 1:
            raise AvdPreparationError(f"config {key} is not unique after preparation")
        expected_value = int(expected) if key == "hw.cpu.ncore" else _mb(expected)
        actual_value = int(final[key][0]) if key == "hw.cpu.ncore" else _mb(final[key][0])
        if actual_value != expected_value:
            raise AvdPreparationError(f"config {key} changed during preparation")
    return final, actions


def prepare_avd(
    avd_dir: Path,
    evidence_dir: Path,
    *,
    source_sha: str | None = None,
    emulator_version_output: str | None = None,
    emulator_binary_path: str | None = None,
    os_release: dict[str, str] | None = None,
) -> dict[str, object]:
    avd_dir = Path(avd_dir)
    evidence_dir = Path(evidence_dir)
    source_sha = source_sha or os.environ.get("SOURCE_SHA") or os.environ.get("GITHUB_SHA")
    config_path = avd_dir / "config.ini"
    hardware_path = avd_dir / "hardware-qemu.ini"
    if not source_sha or not re.fullmatch(r"[0-9a-f]{40}", source_sha):
        raise AvdPreparationError("SOURCE_SHA must be a full 40-character commit SHA")
    if not config_path.is_file():
        raise AvdPreparationError(f"AVD config missing: {config_path}")

    evidence_dir.mkdir(parents=True, exist_ok=True)
    report_path = evidence_dir / "avd-prelaunch-report.json"
    report: dict[str, object] = {
        "contract_version": "API36_RESOURCE_CONTRACT_V3_4",
        "source_sha": source_sha,
        "timestamp_utc": datetime.now(timezone.utc).isoformat(),
        "test_stage": "AVD_PRELAUNCH",
        "status": "PRELAUNCH_IN_PROGRESS",
        "failure_phase": "AVD_CONFIG_CAPTURE",
        "resource_gate": "NOT_YET_RUN",
        "runner": "NOT_COLLECTED",
        "emulator_version": "NOT_OBSERVED",
        "emulator_build_id": "NOT_OBSERVED",
        "emulator_binary": "NOT_OBSERVED",
        "api_level": 36,
        "abi": "x86_64",
        "cpu_cores": 4,
        "requested_ram_mb": 4096,
        "requested_vm_heap_mb": 512,
        "avd_dir": str(avd_dir),
        "hardware_qemu_ini_exists_before_launch": False,
        "effective_vm_heap_mb": None,
    }
    _write_json(report_path, report)

    generated_config_snapshot = evidence_dir / "avd-config-generated.txt"
    generated_config_snapshot.write_bytes(config_path.read_bytes())
    report["generated_config_sha256"] = _sha256(generated_config_snapshot)

    # A forced fresh AVD must not arrive with a generated post-launch profile.
    # Preserve the bytes and fail closed; never delete it to manufacture a pass.
    if hardware_path.exists():
        report["failure_phase"] = "FRESH_AVD_PROFILE_VALIDATION"
        _write_json(report_path, report)
        if hardware_path.is_symlink() or not hardware_path.is_file():
            raise AvdPreparationError(
                f"unexpected non-regular hardware-qemu.ini before launch: {hardware_path}"
            )
        raise AvdPreparationError(
            "hardware-qemu.ini already exists before fresh AVD launch; preserved in place"
        )

    report["failure_phase"] = "REQUESTED_CONFIG_NORMALIZATION"
    _write_json(report_path, report)
    config_values, requested_config_normalizations = _validate_and_update_config(config_path)
    vm_heap_normalization = requested_config_normalizations["vm.heapSize"]
    vm_heap_request_action = str(vm_heap_normalization["action"])
    vm_heap_prior_values = vm_heap_normalization["prior_values"]
    vm_heap_request_prior_value = ",".join(vm_heap_prior_values) if vm_heap_prior_values else None
    config_snapshot = evidence_dir / "avd-config-before-launch.txt"
    config_snapshot.write_bytes(config_path.read_bytes())
    normalized_values: dict[str, object] = {}
    for key, values in config_values.items():
        if key in EXPECTED_CONFIG:
            normalized_values[key] = _mb(values[0])
        elif key in {"hw.cpu.arch", "image.sysdir.1"}:
            normalized_values[key] = values[0]
    report.update({
        "requested_config_normalizations": requested_config_normalizations,
        "vm_heap_request_action": vm_heap_request_action,
        "vm_heap_request_prior_value": vm_heap_request_prior_value,
        "unsupported_hw_heap_size_present": False,
        "config_sha256": _sha256(config_path),
        "config_snapshot": config_snapshot.name,
        "config_values": normalized_values,
    })
    report["failure_phase"] = "EMULATOR_BINARY_DISCOVERY"
    _write_json(report_path, report)

    emulator_binary = (
        Path(emulator_binary_path)
        if emulator_binary_path is not None
        else (_emulator_binary_path() if emulator_version_output is None else None)
    )
    probe: dict[str, object] | None = None
    if emulator_version_output is not None:
        version_text = emulator_version_output
        version_probe = {
            "argv": [str(emulator_binary) if emulator_binary else "INJECTED_TEST_VALUE", "-version"],
            "return_code": 0,
            "stdout": version_text,
            "stderr": "",
            "timed_out": False,
            "timeout_seconds": 0,
            "injected_test_value": True,
        }
    else:
        assert emulator_binary is not None
        probe = _emulator_probe(emulator_binary)
        version_probe = probe["version"]
        assert isinstance(version_probe, dict)
        _write_json(evidence_dir / "emulator-version-probe.json", probe)
        report["emulator_probe"] = probe
        report["emulator_binary"] = str(probe["executable"])
        report["emulator_binary_sha256"] = probe["binary_sha256"]
        report["failure_phase"] = "EMULATOR_VERSION_PROBE"
        _write_json(report_path, report)
        version_text = str(version_probe.get("stdout", "")) + str(version_probe.get("stderr", ""))
        if version_probe.get("return_code") != 0 or version_probe.get("timed_out"):
            report["failure_reason"] = (
                "emulator -version probe did not exit successfully; "
                f"return_code={version_probe.get('return_code')} "
                f"timed_out={version_probe.get('timed_out')} "
                f"stderr={str(version_probe.get('stderr', '')).strip()}"
            )
            report["status"] = "PRELAUNCH_PROBE_FAILED"
            report["resource_gate"] = "INFRA_BLOCKED"
            _write_json(report_path, report)
            raise AvdPreparationError(str(report["failure_reason"]))

    version_path = evidence_dir / "emulator-version.txt"
    version_path.write_text(version_text.rstrip() + "\n", encoding="utf-8")
    emulator = _validate_emulator_version(version_text)
    os_info = os_release if os_release is not None else _os_release()
    runner = f"ubuntu-{os_info.get('VERSION_ID', 'unknown')}" if os_info.get("ID") == "ubuntu" else "unknown"
    if runner != "ubuntu-24.04":
        report["failure_phase"] = "RUNNER_VERSION_VALIDATION"
        _write_json(report_path, report)
        raise AvdPreparationError(f"runner={runner} expected ubuntu-24.04")

    report.update({
        "status": "PRELAUNCH_CONFIG_PASS",
        "failure_phase": None,
        "failure_reason": None,
        "runner": runner,
        "emulator_version": emulator["version"],
        "emulator_build_id": emulator["build_id"],
        "emulator_binary": str(emulator_binary) if emulator_binary else "INJECTED_TEST_VALUE",
        "emulator_version_log": version_path.name,
        "hardware_qemu_ini_exists_before_launch": False,
    })
    _write_json(report_path, report)
    return report


def main() -> int:
    avd_home = os.environ.get("ANDROID_AVD_HOME", "").strip()
    avd_name = os.environ.get("YUJIAN_API36_AVD_NAME", "test").strip()
    source_sha = os.environ.get("SOURCE_SHA") or os.environ.get("GITHUB_SHA")
    try:
        if not avd_home:
            raise AvdPreparationError("ANDROID_AVD_HOME is unset")
        report = prepare_avd(
            Path(avd_home) / f"{avd_name}.avd",
            EVIDENCE_DIR,
            source_sha=source_sha,
        )
        print("API36_AVD_PRELAUNCH_PASS")
        print(json.dumps(report, ensure_ascii=False, sort_keys=True))
        return 0
    except (AvdPreparationError, OSError, subprocess.SubprocessError) as error:
        EVIDENCE_DIR.mkdir(parents=True, exist_ok=True)
        report_path = EVIDENCE_DIR / "avd-prelaunch-report.json"
        try:
            failure = json.loads(report_path.read_text(encoding="utf-8"))
            if not isinstance(failure, dict):
                failure = {}
        except (OSError, json.JSONDecodeError):
            failure = {}
        failure.update({
            "contract_version": "API36_RESOURCE_CONTRACT_V3_4",
            "source_sha": source_sha,
            "timestamp_utc": failure.get("timestamp_utc") or datetime.now(timezone.utc).isoformat(),
            "test_stage": "AVD_PRELAUNCH",
            "status": "API36_AVD_PRELAUNCH_FAIL",
            "resource_gate": "INFRA_BLOCKED",
            "failure_phase": failure.get("failure_phase") or "AVD_PRELAUNCH",
            "failure_reason": f"{type(error).__name__}: {error}",
        })
        _write_json(report_path, failure)
        print(f"API36_AVD_PRELAUNCH_FAIL={failure['failure_reason']}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
