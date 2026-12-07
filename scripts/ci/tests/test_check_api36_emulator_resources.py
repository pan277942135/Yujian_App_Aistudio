from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from scripts.ci.check_api36_emulator_resources import (
    capture_guest_swaps,
    evaluate_avd_layers,
    parse_mem_total_kb,
    parse_memory_mb,
    read_requested_avd_profile,
    validate_resource_contract,
)


def ini(text):
    from scripts.ci.check_api36_emulator_resources import parse_ini_text
    return parse_ini_text(text)


CONFIG = ini("""hw.cpu.ncore=4
hw.ramSize=4096M
vm.heapSize=512
hw.cpu.arch=x86_64
image.sysdir.1=system-images/android-36/google_apis/x86_64/
""")
EFFECTIVE_576 = ini("""hw.ramSize=4096
vm.heapSize=576M
""")


class Api36ResourceLayerValidationTest(unittest.TestCase):
    def test_requested_profile_uses_prelaunch_snapshot_after_live_config_changes(self):
        postlaunch = """hw.cpu.ncore=4
hw.ramSize=4096M
vm.heapSize=228
hw.cpu.arch=x86_64
image.sysdir.1=system-images/android-36/google_apis/x86_64/
"""
        with tempfile.TemporaryDirectory() as directory:
            snapshot = Path(directory) / "avd-config-before-launch.txt"
            snapshot.write_text(
                "hw.cpu.ncore=4\nhw.ramSize=4096M\nvm.heapSize=512\n"
                "hw.cpu.arch=x86_64\nimage.sysdir.1=system-images/android-36/google_apis/x86_64/\n",
                encoding="utf-8",
            )
            (Path(directory) / "avd-config-after-launch.ini").write_text(postlaunch, encoding="utf-8")
            requested, digest = read_requested_avd_profile(snapshot)
            facts, failures = evaluate_avd_layers(requested, EFFECTIVE_576)
            self.assertEqual([], failures)
            self.assertEqual(512, facts["requested_vm_heap_mb"])
            self.assertEqual(64, len(digest or ""))

    def test_unreadable_guest_swaps_are_recorded_without_failing_resource_collection(self):
        error = subprocess.CalledProcessError(1, ["adb", "shell", "cat", "/proc/swaps"], stderr="Permission denied")
        with patch("scripts.ci.check_api36_emulator_resources.adb", side_effect=error):
            status, content, detail = capture_guest_swaps("emulator-5554")
        self.assertEqual("UNAVAILABLE", status)
        self.assertTrue(content.startswith("UNAVAILABLE:"))
        self.assertEqual("Permission denied", detail)

    def test_requested_512_and_effective_aosp_normalized_576_pass(self):
        facts, failures = evaluate_avd_layers(CONFIG, EFFECTIVE_576)
        self.assertEqual([], failures)
        self.assertEqual(512, facts["requested_vm_heap_mb"])
        self.assertEqual(576, facts["effective_vm_heap_mb"])
        self.assertTrue(facts["effective_vm_heap_observed"])
        self.assertFalse(facts["unsupported_hw_heap_size_present"])

    def test_effective_heap_512_fails_when_contract_requires_normalized_576(self):
        _, failures = evaluate_avd_layers(CONFIG, ini("hw.ramSize=4096\nvm.heapSize=512\n"))
        self.assertIn("EFFECTIVE_VM.HEAPSIZE_MISMATCH:512:expected=576", failures)

    def test_other_effective_heap_fails(self):
        _, failures = evaluate_avd_layers(CONFIG, ini("hw.ramSize=4096\nvm.heapSize=640\n"))
        self.assertIn("EFFECTIVE_VM.HEAPSIZE_MISMATCH:640:expected=576", failures)

    def test_missing_effective_heap_fails_without_config_fallback(self):
        facts, failures = evaluate_avd_layers(CONFIG, ini("hw.ramSize=4096\n"))
        self.assertTrue(facts["effective_vm_heap_observed"] is False)
        self.assertIsNone(facts["effective_vm_heap_mb"])
        self.assertIn("EFFECTIVE_VM_HEAP_NOT_OBSERVED", failures)

    def test_missing_effective_file_fails_without_config_fallback(self):
        facts, failures = evaluate_avd_layers(CONFIG, None)
        self.assertIsNone(facts["effective_vm_heap_mb"])
        self.assertIn("EFFECTIVE_HARDWARE_QEMU_INI_NOT_FOUND", failures)

    def test_uncollected_upstream_profiles_are_classified_without_fake_mismatch(self):
        _, failures = evaluate_avd_layers(
            {}, None, requested_collected=False, effective_collected=False
        )
        self.assertIn("NOT_COLLECTED_UPSTREAM_FAILURE:PRELAUNCH_CONFIG", failures)
        self.assertIn("NOT_COLLECTED_UPSTREAM_FAILURE:EFFECTIVE_HARDWARE_QEMU_INI", failures)
        self.assertFalse(any("REQUESTED_" in item or "MISMATCH" in item for item in failures))

    def test_incomplete_failed_report_classifies_missing_fields_but_stays_fail_closed(self):
        errors = validate_resource_contract({
            "contract_version": "API36_RESOURCE_CONTRACT_V3_4",
            "source_sha": "a" * 40,
            "timestamp_utc": "now",
            "test_stage": "POST_BOOT_RESOURCE_GATE",
            "status": "INFRA_BLOCKED",
            "resource_gate": "FAIL",
            "failures": ["VERSION_PROBE_FAILED"],
            "requested_config_normalizations": None,
            "guest_proc_swaps_status": "NOT_CAPTURED",
            "actual_launch": {"status": "NOT_OBSERVED"},
        }, "a" * 40)
        self.assertIn("RESOURCE_GATE_NOT_PASS", errors)
        self.assertIn("RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:requested_config_normalizations", errors)
        self.assertIn("RESOURCE_NOT_COLLECTED_UPSTREAM_FAILURE:actual_launch.processes", errors)
        self.assertFalse(any("FIELD_MISMATCH:api_level" in item for item in errors))

    def test_duplicate_config_values_fail(self):
        duplicated = ini("""hw.cpu.ncore=4
hw.ramSize=4096
hw.ramSize=4096
vm.heapSize=512
hw.cpu.arch=x86_64
image.sysdir.1=system-images/android-36/google_apis/x86_64/
""")
        _, failures = evaluate_avd_layers(duplicated, EFFECTIVE_576)
        self.assertIn("PRELAUNCH_CONFIG_DUPLICATE:hw.ramSize", failures)

    def test_unexpected_hw_heap_size_fails_in_requested_or_effective_layer(self):
        requested = dict(CONFIG, **{"hw.heapSize": ["512"]})
        _, failures = evaluate_avd_layers(requested, EFFECTIVE_576)
        self.assertIn("UNSUPPORTED_HW_HEAP_SIZE_PRESENT", failures)
        _, failures = evaluate_avd_layers(CONFIG, ini("hw.ramSize=4096\nvm.heapSize=576\nhw.heapSize=512\n"))
        self.assertIn("UNSUPPORTED_HW_HEAP_SIZE_PRESENT_IN_EFFECTIVE_CONFIG", failures)

    def test_requested_ram_cpu_arch_and_image_must_match(self):
        bad = ini("""hw.cpu.ncore=2
hw.ramSize=2048
vm.heapSize=512
hw.cpu.arch=arm64
image.sysdir.1=system-images/android-36/google_apis/arm64-v8a/
""")
        _, failures = evaluate_avd_layers(bad, EFFECTIVE_576)
        self.assertTrue(any(value.startswith("REQUESTED_CPU_MISMATCH") for value in failures))
        self.assertTrue(any(value.startswith("REQUESTED_RAM_MISMATCH") for value in failures))
        self.assertTrue(any(value.startswith("REQUESTED_ABI_MISMATCH") for value in failures))
        self.assertTrue(any(value.startswith("REQUESTED_SYSTEM_IMAGE_MISMATCH") for value in failures))

    def test_memory_parsers_use_mib_and_guest_mem_total_kib(self):
        self.assertEqual(4096, parse_memory_mb("4096M"))
        self.assertEqual(576, parse_memory_mb("576"))
        self.assertEqual(4_000_000, parse_mem_total_kb("MemTotal: 4000000 kB\n"))
        self.assertIsNone(parse_mem_total_kb("MemFree: 100 kB\n"))


if __name__ == "__main__":
    unittest.main()
