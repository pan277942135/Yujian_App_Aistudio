import json
import hashlib
from pathlib import Path
import tempfile
import unittest

from scripts.ci.prepare_api36_emulator_avd import normalize_generated_config
from scripts.ci.verify_api36_resource_contract import verify_report


SOURCE_SHA = "a" * 40
GENERATED_CONFIG = """hw.cpu.ncore=4
hw.ramSize=4096M
vm.heapSize=228
hw.cpu.arch=x86_64
image.sysdir.1=system-images/android-36/google_apis/x86_64/
"""
CONFIG, CONFIG_NORMALIZATIONS = normalize_generated_config(GENERATED_CONFIG)
EFFECTIVE = """hw.ramSize=4096
vm.heapSize=576M
"""
POSTLAUNCH_CONFIG = CONFIG.replace("vm.heapSize=512", "vm.heapSize=228")
EMULATOR_SHA = "b" * 64
EMULATOR_PROBE = {
    "executable": "/opt/android-sdk/emulator/emulator",
    "binary_sha256": EMULATOR_SHA,
    "version": {"argv": ["/opt/android-sdk/emulator/emulator", "-version"], "return_code": 0},
}
ACTUAL_LAUNCH = {
    "status": "OBSERVED",
    "avd_name": "test",
    "processes": [{
        "pid": 123,
        "binary_sha256_matches_prelaunch": True,
        "has_expected_avd_argument": True,
    }],
}


def passing_report():
    return {
        "contract_version": "API36_RESOURCE_CONTRACT_V3_4",
        "source_sha": SOURCE_SHA,
        "timestamp_utc": "2026-11-29T00:00:00+00:00",
        "test_stage": "POST_BOOT_RESOURCE_GATE",
        "status": "PASS",
        "resource_gate": "PASS",
        "runner": "ubuntu-24.04",
        "kvm_ready": True,
        "emulator_version": "37.3.10.0",
        "emulator_build_id": "16970787",
        "emulator_binary": "/opt/android-sdk/emulator/emulator",
        "emulator_binary_sha256": EMULATOR_SHA,
        "emulator_probe": EMULATOR_PROBE,
        "actual_launch": ACTUAL_LAUNCH,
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
        "guest_mem_total_kb": 4_000_000,
        "boot_completed": "1",
        "generated_config_sha256": hashlib.sha256(GENERATED_CONFIG.encode()).hexdigest(),
        "vm_heap_request_action": "REPLACED_AOSP_DEFAULT_228_WITH_512",
        "vm_heap_request_prior_value": "228",
        "requested_config_normalizations": CONFIG_NORMALIZATIONS,
        "config_sha256": hashlib.sha256(CONFIG.encode()).hexdigest(),
        "postlaunch_config_sha256": hashlib.sha256(POSTLAUNCH_CONFIG.encode()).hexdigest(),
        "hardware_qemu_ini_sha256": hashlib.sha256(EFFECTIVE.encode()).hexdigest(),
        "guest_proc_swaps_status": "UNAVAILABLE",
    }


def write_passing_evidence(directory: Path, report=None):
    directory.mkdir(parents=True, exist_ok=True)
    report = report or passing_report()
    (directory / "avd-config-generated.txt").write_text(GENERATED_CONFIG, encoding="utf-8")
    (directory / "avd-config-before-launch.txt").write_text(CONFIG, encoding="utf-8")
    (directory / "avd-config-after-launch.ini").write_text(POSTLAUNCH_CONFIG, encoding="utf-8")
    (directory / "hardware-qemu-effective.ini").write_text(EFFECTIVE, encoding="utf-8")
    (directory / "emulator-version.txt").write_text(
        "Android emulator version 37.3.10.0 (build_id 16970787)\n", encoding="utf-8"
    )
    (directory / "emulator-version-probe.json").write_text(
        json.dumps(EMULATOR_PROBE), encoding="utf-8"
    )
    (directory / "emulator-host-processes.json").write_text(
        json.dumps(ACTUAL_LAUNCH), encoding="utf-8"
    )
    (directory / "device-properties.txt").write_text(
        "[dalvik.vm.heapsize]: [576m]\n[ro.build.version.sdk]: [36]\n"
        "[ro.product.cpu.abi]: [x86_64]\n", encoding="utf-8"
    )
    (directory / "device-readiness.txt").write_text(
        "sys.boot_completed=1\napi_level=36\nabi=x86_64\n", encoding="utf-8"
    )
    (directory / "guest-proc-meminfo.txt").write_text("MemTotal: 4000000 kB\n", encoding="utf-8")
    (directory / "guest-proc-cpuinfo.txt").write_text(
        "processor : 0\nprocessor : 1\nprocessor : 2\nprocessor : 3\n", encoding="utf-8"
    )
    (directory / "guest-proc-swaps.txt").write_text(
        "UNAVAILABLE: guest /proc/swaps could not be read\nPermission denied\n", encoding="utf-8"
    )
    (directory / "kvm-preflight.txt").write_text("classification=KVM_READY\n", encoding="utf-8")
    (directory / "avd-prelaunch-report.json").write_text(json.dumps({
        "source_sha": SOURCE_SHA,
        "status": "PRELAUNCH_CONFIG_PASS",
        "generated_config_sha256": report["generated_config_sha256"],
        "vm_heap_request_action": report["vm_heap_request_action"],
        "vm_heap_request_prior_value": report["vm_heap_request_prior_value"],
        "requested_config_normalizations": report["requested_config_normalizations"],
        "config_sha256": report["config_sha256"],
        "emulator_version": "37.3.10.0",
        "emulator_build_id": "16970787",
        "emulator_binary": report["emulator_binary"],
        "emulator_binary_sha256": report["emulator_binary_sha256"],
        "emulator_probe": EMULATOR_PROBE,
        "hardware_qemu_ini_exists_before_launch": False,
    }), encoding="utf-8")
    (directory / "emulator-resource-contract.json").write_text(json.dumps(report), encoding="utf-8")


class VerifyApi36ResourceContractTest(unittest.TestCase):
    def test_exact_v34_report_passes(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "emulator-resource-contract.json"
            write_passing_evidence(path.parent)
            self.assertEqual([], verify_report(path, SOURCE_SHA))

    def test_postlaunch_heap_normalization_does_not_replace_requested_heap_evidence(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_passing_evidence(root)
            report = json.loads((root / "emulator-resource-contract.json").read_text())
            self.assertEqual(512, report["requested_vm_heap_mb"])
            self.assertEqual(576, report["effective_vm_heap_mb"])
            self.assertIn("vm.heapSize=228", (root / "avd-config-after-launch.ini").read_text())
            self.assertEqual([], verify_report(root / "emulator-resource-contract.json", SOURCE_SHA))

    def test_unavailable_guest_swap_capture_is_explicit_and_non_blocking(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_passing_evidence(root)
            self.assertEqual([], verify_report(root / "emulator-resource-contract.json", SOURCE_SHA))
            self.assertTrue((root / "guest-proc-swaps.txt").read_text().startswith("UNAVAILABLE:"))

    def test_missing_report_fails(self):
        with tempfile.TemporaryDirectory() as directory:
            self.assertEqual(
                ["RESOURCE_REPORT_MISSING_OR_EMPTY"],
                verify_report(Path(directory) / "missing.json", SOURCE_SHA),
            )

    def test_wrong_source_sha_fails(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "emulator-resource-contract.json"
            write_passing_evidence(path.parent)
            self.assertIn("RESOURCE_REPORT_SOURCE_SHA_MISMATCH", verify_report(path, "d" * 40))

    def test_wrong_effective_heap_or_guest_api_fails(self):
        for key, value in (("effective_vm_heap_mb", 512), ("api_level", 35), ("kvm_ready", False)):
            with self.subTest(key=key), tempfile.TemporaryDirectory() as directory:
                report = passing_report()
                report[key] = value
                path = Path(directory) / "emulator-resource-contract.json"
                write_passing_evidence(path.parent, report)
                failures = verify_report(path, SOURCE_SHA)
                self.assertTrue(any(f"{key}:" in item for item in failures), failures)

    def test_missing_effective_value_or_resource_pass_fails(self):
        report = passing_report()
        report["effective_vm_heap_observed"] = False
        report["resource_gate"] = "FAIL"
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "emulator-resource-contract.json"
            write_passing_evidence(path.parent, report)
            failures = verify_report(path, SOURCE_SHA)
            self.assertIn("EFFECTIVE_VM_HEAP_NOT_OBSERVED", failures)
            self.assertIn("RESOURCE_GATE_NOT_PASS", failures)

    def test_missing_or_changed_generated_hardware_profile_fails(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_passing_evidence(root)
            (root / "hardware-qemu-effective.ini").unlink()
            failures = verify_report(root / "emulator-resource-contract.json", SOURCE_SHA)
            self.assertIn("RESOURCE_EVIDENCE_FILE_MISSING:hardware-qemu-effective.ini", failures)
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            write_passing_evidence(root)
            (root / "hardware-qemu-effective.ini").write_text("hw.ramSize=4096\nvm.heapSize=512\n")
            failures = verify_report(root / "emulator-resource-contract.json", SOURCE_SHA)
            self.assertIn("RESOURCE_EFFECTIVE_HARDWARE_SHA256_MISMATCH", failures)


if __name__ == "__main__":
    unittest.main()
