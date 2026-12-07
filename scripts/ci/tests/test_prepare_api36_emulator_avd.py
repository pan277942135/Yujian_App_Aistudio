import json
from contextlib import redirect_stderr
import io
import os
from pathlib import Path
import re
import tempfile
import unittest
from unittest.mock import patch

from scripts.ci.prepare_api36_emulator_avd import (
    AvdPreparationError,
    _emulator_binary_path,
    main as prepare_main,
    prepare_avd,
)


SOURCE_SHA = "a" * 40
VERSION = "Android emulator version 37.3.10.0 (build_id 16970787)\n"
CONFIG = """hw.cpu.ncore=4
hw.ramSize=4096M
hw.cpu.arch=x86_64
image.sysdir.1=system-images/android-36/google_apis/x86_64/
"""


def prepare(root: Path, config: str = CONFIG, **kwargs):
    avd = root / "test.avd"
    evidence = root / "evidence"
    avd.mkdir()
    (avd / "config.ini").write_text(config, encoding="utf-8")
    return avd, evidence, prepare_avd(
        avd,
        evidence,
        source_sha=SOURCE_SHA,
        emulator_version_output=VERSION,
        os_release={"ID": "ubuntu", "VERSION_ID": "24.04"},
        **kwargs,
    )


class Api36AvdPreparationTest(unittest.TestCase):
    def test_emulator_runner_does_not_append_duplicate_cpu_ram_config(self):
        workflow = Path(".github/workflows/android.yml").read_text(encoding="utf-8")
        start = workflow.index("      - name: Run production AUTO smoke on API 36")
        end = workflow.index("      - name: Record early API36 infrastructure failure", start)
        runner = workflow[start:end]
        self.assertIsNone(re.search(r"^\s+cores:\s*4\s*$", runner, re.M))
        self.assertIsNone(re.search(r"^\s+ram-size:\s*4096M\s*$", runner, re.M))
        self.assertIn("-cores 4", runner)
        self.assertIn("-memory 4096", runner)

    def test_version_probe_prefers_the_binary_emulator_runner_launches(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            runner_sdk = root / "runner-sdk"
            stale_sdk = root / "stale-sdk"
            runner_binary = runner_sdk / "emulator" / "emulator"
            stale_binary = stale_sdk / "emulator" / "emulator"
            runner_binary.parent.mkdir(parents=True)
            stale_binary.parent.mkdir(parents=True)
            runner_binary.write_text("runner binary", encoding="utf-8")
            stale_binary.write_text("stale binary", encoding="utf-8")
            runner_binary.chmod(0o755)
            stale_binary.chmod(0o755)
            with patch.dict(os.environ, {
                "ANDROID_HOME": str(runner_sdk),
                "ANDROID_SDK_ROOT": str(stale_sdk),
            }, clear=False):
                self.assertEqual(runner_binary, _emulator_binary_path())

    def test_version_probe_fails_closed_if_runner_sdk_binary_is_missing(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            runner_sdk = root / "runner-sdk"
            stale_binary = root / "stale-sdk" / "emulator" / "emulator"
            stale_binary.parent.mkdir(parents=True)
            stale_binary.write_text("stale binary", encoding="utf-8")
            stale_binary.chmod(0o755)
            with patch.dict(os.environ, {
                "ANDROID_HOME": str(runner_sdk),
                "ANDROID_SDK_ROOT": str(stale_binary.parents[1]),
            }, clear=False):
                with self.assertRaisesRegex(AvdPreparationError, "Emulator Runner binary missing"):
                    _emulator_binary_path()

    def test_nonzero_version_probe_preserves_config_and_raw_process_diagnostics(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd = root / "test.avd"
            evidence = root / "evidence"
            avd.mkdir()
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")
            binary = root / "emulator"
            binary.write_text(
                "#!/bin/sh\nprintf 'probe stdout version text\\n'\n"
                "printf 'probe stderr missing dependency\\n' >&2\nexit 127\n",
                encoding="utf-8",
            )
            binary.chmod(0o755)

            with self.assertRaisesRegex(AvdPreparationError, "return_code=127"):
                prepare_avd(
                    avd,
                    evidence,
                    source_sha=SOURCE_SHA,
                    emulator_binary_path=str(binary),
                    os_release={"ID": "ubuntu", "VERSION_ID": "24.04"},
                )

            report = json.loads((evidence / "avd-prelaunch-report.json").read_text())
            probe = json.loads((evidence / "emulator-version-probe.json").read_text())
            self.assertEqual("PRELAUNCH_PROBE_FAILED", report["status"])
            self.assertEqual("EMULATOR_VERSION_PROBE", report["failure_phase"])
            self.assertTrue(report["config_sha256"])
            self.assertTrue(report["generated_config_sha256"])
            self.assertEqual("ADDED_REQUEST", report["vm_heap_request_action"])
            self.assertIn("requested_config_normalizations", report)
            self.assertEqual(127, probe["version"]["return_code"])
            self.assertIn("probe stdout version text", probe["version"]["stdout"])
            self.assertIn("probe stderr missing dependency", probe["version"]["stderr"])
            self.assertEqual(str(binary.resolve()), probe["executable"])
            self.assertTrue(probe["binary_sha256"])
            self.assertTrue(probe["environment_fingerprint_sha256"])
            self.assertEqual(127, probe["shell_version"]["return_code"])
            self.assertTrue((evidence / "avd-config-before-launch.txt").is_file())

    def test_cli_failure_merges_error_without_discarding_partial_preflight_evidence(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd_home = root / "avd-home"
            avd = avd_home / "test.avd"
            avd.mkdir(parents=True)
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")
            sdk = root / "sdk"
            binary = sdk / "emulator" / "emulator"
            binary.parent.mkdir(parents=True)
            binary.write_text(
                "#!/bin/sh\nprintf 'python probe stdout\\n'\n"
                "printf 'python probe stderr\\n' >&2\nexit 127\n",
                encoding="utf-8",
            )
            binary.chmod(0o755)
            evidence = root / "evidence"
            stderr = io.StringIO()
            with patch("scripts.ci.prepare_api36_emulator_avd.EVIDENCE_DIR", evidence), \
                    patch.dict(os.environ, {
                        "ANDROID_AVD_HOME": str(avd_home),
                        "YUJIAN_API36_AVD_NAME": "test",
                        "SOURCE_SHA": SOURCE_SHA,
                        "ANDROID_HOME": str(sdk),
                    }, clear=False), redirect_stderr(stderr):
                self.assertEqual(1, prepare_main())

            report = json.loads((evidence / "avd-prelaunch-report.json").read_text())
            probe = json.loads((evidence / "emulator-version-probe.json").read_text())
            self.assertEqual("API36_AVD_PRELAUNCH_FAIL", report["status"])
            self.assertEqual("EMULATOR_VERSION_PROBE", report["failure_phase"])
            self.assertTrue(report["config_sha256"])
            self.assertIn("requested_config_normalizations", report)
            self.assertEqual(127, probe["version"]["return_code"])
            self.assertIn("python probe stderr", probe["version"]["stderr"])
            self.assertIn("return_code=127", stderr.getvalue())

    def test_adds_requested_vm_heap_and_records_exact_fresh_avd_inputs(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd, evidence, report = prepare(root)

            config = (avd / "config.ini").read_text(encoding="utf-8")
            self.assertIn("vm.heapSize=512\n", config)
            self.assertNotIn("hw.heapSize", config)
            self.assertFalse((avd / "hardware-qemu.ini").exists())
            self.assertEqual("PRELAUNCH_CONFIG_PASS", report["status"])
            self.assertEqual("API36_RESOURCE_CONTRACT_V3_4", report["contract_version"])
            self.assertEqual(SOURCE_SHA, report["source_sha"])
            self.assertEqual("ubuntu-24.04", report["runner"])
            self.assertEqual("37.3.10.0", report["emulator_version"])
            self.assertEqual("16970787", report["emulator_build_id"])
            self.assertEqual(512, report["requested_vm_heap_mb"])
            self.assertEqual("ADDED_REQUEST", report["vm_heap_request_action"])
            self.assertEqual("NOT_YET_RUN", report["resource_gate"])
            self.assertEqual(CONFIG, (evidence / "avd-config-generated.txt").read_text(encoding="utf-8"))
            self.assertEqual(
                config,
                (evidence / "avd-config-before-launch.txt").read_text(encoding="utf-8"),
            )
            self.assertEqual(
                report,
                json.loads((evidence / "avd-prelaunch-report.json").read_text()),
            )

    def test_accepts_runner_ram_unit_and_existing_matching_vm_request(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd, _, report = prepare(root, CONFIG + "vm.heapSize=512\n")
            self.assertIn("hw.ramSize=4096M", (avd / "config.ini").read_text())
            self.assertEqual(4096, report["config_values"]["hw.ramSize"])

    def test_replaces_only_the_observed_aosp_default_vm_heap_228(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd, evidence, report = prepare(root, CONFIG + "vm.heapSize=228\n")
            generated = (evidence / "avd-config-generated.txt").read_text(encoding="utf-8")
            requested = (avd / "config.ini").read_text(encoding="utf-8")
            self.assertIn("vm.heapSize=228\n", generated)
            self.assertEqual(1, requested.count("vm.heapSize=512\n"))
            self.assertNotIn("vm.heapSize=228", requested)
            self.assertEqual("REPLACED_AOSP_DEFAULT_228_WITH_512", report["vm_heap_request_action"])
            self.assertEqual("228", report["vm_heap_request_prior_value"])

    def test_normalizes_pixel_profile_cpu_ram_and_heap_defaults_with_provenance(self):
        profile = """hw.cpu.ncore=2
hw.ramSize=1536M
vm.heapSize=228
hw.cpu.arch=x86_64
image.sysdir.1=system-images/android-36/google_apis/x86_64/
"""
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd, evidence, report = prepare(root, profile)
            generated = (evidence / "avd-config-generated.txt").read_text(encoding="utf-8")
            normalized = (evidence / "avd-config-before-launch.txt").read_text(encoding="utf-8")
            self.assertEqual(profile, generated)
            self.assertEqual(1, normalized.count("hw.cpu.ncore=4\n"))
            self.assertEqual(1, normalized.count("hw.ramSize=4096M\n"))
            self.assertEqual(1, normalized.count("vm.heapSize=512\n"))
            actions = report["requested_config_normalizations"]
            self.assertEqual(["2"], actions["hw.cpu.ncore"]["prior_values"])
            self.assertEqual("NORMALIZED_PROFILE_DEFAULT_TO_FROZEN_REQUEST", actions["hw.cpu.ncore"]["action"])
            self.assertEqual(["1536M"], actions["hw.ramSize"]["prior_values"])
            self.assertEqual("NORMALIZED_PROFILE_DEFAULT_TO_FROZEN_REQUEST", actions["hw.ramSize"]["action"])
            self.assertEqual(["228"], actions["vm.heapSize"]["prior_values"])
            self.assertEqual(actions["vm.heapSize"]["action"], report["vm_heap_request_action"])

    def test_rejects_conflicting_duplicate_cpu_values(self):
        conflicting = CONFIG.replace("hw.cpu.ncore=4", "hw.cpu.ncore=2") + "hw.cpu.ncore=4\n"
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(AvdPreparationError, "conflicting duplicate config hw.cpu.ncore"):
                prepare(Path(directory), conflicting)

    def test_collapses_only_identical_pixel_profile_duplicates_and_records_them(self):
        profile = """hw.cpu.ncore=2
hw.cpu.ncore=2
hw.ramSize=1536M
hw.ramSize=1536
vm.heapSize=228
vm.heapSize=228M
hw.cpu.arch=x86_64
hw.cpu.arch=X86_64
image.sysdir.1=system-images/android-36/google_apis/x86_64/
image.sysdir.1=system-images/android-36/google_apis/x86_64
"""
        with tempfile.TemporaryDirectory() as directory:
            avd, evidence, report = prepare(Path(directory), profile)
            generated = (evidence / "avd-config-generated.txt").read_text(encoding="utf-8")
            normalized = (avd / "config.ini").read_text(encoding="utf-8")
            self.assertEqual(profile, generated)
            for key in ("hw.cpu.ncore", "hw.ramSize", "vm.heapSize", "hw.cpu.arch", "image.sysdir.1"):
                self.assertEqual(1, len([line for line in normalized.splitlines() if line.startswith(key + "=")]))
                self.assertTrue(report["requested_config_normalizations"][key]["duplicate_values_collapsed"])
            self.assertEqual(4, report["config_values"]["hw.cpu.ncore"])

    def test_never_deletes_or_rewrites_a_preexisting_effective_profile(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd = root / "test.avd"
            evidence = root / "evidence"
            avd.mkdir()
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")
            profile = avd / "hardware-qemu.ini"
            profile.write_text("hw.ramSize=4096\nvm.heapSize=576M\n", encoding="utf-8")

            with self.assertRaisesRegex(AvdPreparationError, "already exists"):
                prepare_avd(
                    avd,
                    evidence,
                    source_sha=SOURCE_SHA,
                    emulator_version_output=VERSION,
                    os_release={"ID": "ubuntu", "VERSION_ID": "24.04"},
                )
            self.assertEqual("hw.ramSize=4096\nvm.heapSize=576M\n", profile.read_text())

    def test_rejects_unsupported_hw_heap_size(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(AvdPreparationError, "unsupported config hw.heapSize"):
                prepare(Path(directory), CONFIG + "hw.heapSize=512\n")

    def test_rejects_duplicate_requested_vm_heap(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(AvdPreparationError, "duplicate config vm.heapSize"):
                prepare(Path(directory), CONFIG + "vm.heapSize=512\nvm.heapSize=576\n")

    def test_rejects_conflicting_requested_heap_and_does_not_normalize_it(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(AvdPreparationError, "conflicting config vm.heapSize"):
                prepare(Path(directory), CONFIG + "vm.heapSize=576\n")

    def test_rejects_non_pinned_emulator_build(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd = root / "test.avd"
            avd.mkdir()
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")
            with self.assertRaisesRegex(AvdPreparationError, "build_id=123 expected=16970787"):
                prepare_avd(
                    avd,
                    root / "evidence",
                    source_sha=SOURCE_SHA,
                    emulator_version_output="Android emulator version 37.3.10.0 (build_id 123)",
                    os_release={"ID": "ubuntu", "VERSION_ID": "24.04"},
                )

    def test_rejects_runner_other_than_ubuntu_24_04(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            avd = root / "test.avd"
            avd.mkdir()
            (avd / "config.ini").write_text(CONFIG, encoding="utf-8")
            with self.assertRaisesRegex(AvdPreparationError, "ubuntu-22.04"):
                prepare_avd(
                    avd,
                    root / "evidence",
                    source_sha=SOURCE_SHA,
                    emulator_version_output=VERSION,
                    os_release={"ID": "ubuntu", "VERSION_ID": "22.04"},
                )

    def test_rejects_non_api36_or_non_x86_64_system_image(self):
        with tempfile.TemporaryDirectory() as directory:
            with self.assertRaisesRegex(AvdPreparationError, "image.sysdir.1"):
                prepare(Path(directory), CONFIG.replace("android-36", "android-35"))


if __name__ == "__main__":
    unittest.main()
