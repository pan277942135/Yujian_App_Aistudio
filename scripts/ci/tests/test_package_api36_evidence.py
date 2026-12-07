import hashlib
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from package_api36_evidence import package_evidence  # noqa: E402


class PackageApi36EvidenceTest(unittest.TestCase):
    def test_refreshes_stale_manifest_and_creates_verified_zip_and_sidecar(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "evidence" / "recognition-result-api36"
            (root / "runtime_trace").mkdir(parents=True)
            (root / "runtime_trace" / "events.jsonl").write_text('{"event":"TEST_STARTED"}\n')
            (root / "runtime-result.json").write_text('{"source_sha":"exact-head"}\n')
            (root / "evidence-sha256sums.txt").write_text("0" * 64 + "  missing-old-file.txt\n")
            archive_path = Path(directory) / "evidence" / "YuJian-evidence.zip"

            size, digest = package_evidence(root, archive_path)

            self.assertGreater(size, 0)
            self.assertEqual(digest, hashlib.sha256(archive_path.read_bytes()).hexdigest())
            self.assertEqual(
                f"{digest}  {archive_path.name}\n",
                archive_path.with_suffix(".zip.sha256").read_text(),
            )
            with zipfile.ZipFile(archive_path) as zipped:
                self.assertIsNone(zipped.testzip())
                self.assertEqual(
                    {
                        "runtime-result.json",
                        "runtime_trace/events.jsonl",
                        "evidence-sha256sums.txt",
                    },
                    set(zipped.namelist()),
                )
            checksum_rows = (root / "evidence-sha256sums.txt").read_text().splitlines()
            self.assertEqual(2, len(checksum_rows))
            for row in checksum_rows:
                expected, relative = row.split("  ", 1)
                self.assertEqual(expected, hashlib.sha256((root / relative).read_bytes()).hexdigest())

    def test_rejects_archive_inside_source_tree(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "evidence"
            with self.assertRaisesRegex(ValueError, "outside its source directory"):
                package_evidence(root, root / "archive.zip")

    def test_v34_package_materializes_complete_schema_with_explicit_missing_evidence(self):
        with tempfile.TemporaryDirectory() as directory:
            base = Path(directory)
            root = base / "evidence"
            root.mkdir()
            (root / "runtime-result.json").write_text(
                '{"source_sha":"' + "a" * 40 + '","classification":"YUJIAN_API36_V3_4_PARTIAL_PASS"}\n',
                encoding="utf-8",
            )
            diff = base / "source.patch"
            diff.write_text("diff --git a/file b/file\n", encoding="utf-8")
            apk_dir = base / "apks"
            apk_dir.mkdir()
            (apk_dir / "app-debug.apk").write_bytes(b"debug-apk")
            (apk_dir / "signature_report.txt").write_text("Verified\n", encoding="utf-8")
            model_contract = apk_dir / "model_release_contract.json"
            model_contract.write_text('{"model_sha256":"' + "b" * 64 + '"}\n', encoding="utf-8")
            archive_path = base / "YUJIAN_API36_FULL_RUNTIME_V3_4_EVIDENCE.zip"

            package_evidence(
                root,
                archive_path,
                v34=True,
                source_sha="a" * 40,
                source_diff=diff,
                apk_dir=apk_dir,
                model_contract=model_contract,
            )

            required = {
                "manifest.json", "source_head.txt", "source_diff.patch", "SHA256SUMS",
                "runtime/runtime_initialization_timeline.json", "runtime/runtime_ready_report.json",
                "native/native_session_state_trace.json", "native/native_run_lease_trace.json",
                "native/termination_trace.json", "native/poison_state_trace.json", "native/recovery_report.json",
                "performance/encoder_real_photo_metrics.json", "performance/encoder_median_p95.json",
                "performance/decoder_metrics.json", "performance/memory_profile.json",
                "performance/native_memory_redline.json", "photos/five_photo_manifest.json",
                "photos/five_photo_results.json", "result/stage05_snapshot.json",
                "result/stage10_13_5_timeline.json", "result/return_render_receipt.json",
                "result/glyph_draw_receipt.json", "result/result_handoff_trace.json",
                "result/result_geometry.json", "result/result_stable_receipt.json",
                "instrumentation/instrumentation.log", "instrumentation/instrumentation_results.xml",
                "instrumentation/thread_dump.txt", "memory/host_memory.json", "memory/emulator_memory.json",
                "memory/rss_pss_native_heap.json", "memory/swap.json", "memory/lowmemorykiller.json",
                "ci/kvm_preflight.txt", "ci/emulator_boot.txt", "ci/adb_devices.txt",
                "source-lock.json", "avd-prelaunch-report.json", "avd-config-generated.txt",
                "avd-config-before-launch.txt",
                "avd-config-after-launch.ini", "hardware-qemu-effective.ini", "emulator-version.txt",
                "emulator-version-probe.json", "emulator-host-processes.json",
                "emulator-resource-contract.json", "emulator-resources.txt", "guest-proc-swaps.txt",
                "device-readiness.txt",
                "device-properties.txt", "host-memory-preflight.txt", "host-memory-snapshots.txt",
                "emulator-memory-snapshots.txt",
                "ci/api36_full_acceptance.json", "ci/junit_results.xml", "apk/YuJian_Debug.apk",
                "apk/apk_sha256.txt", "apk/signature_report.txt", "apk/model_sha256.txt",
                "reports/root_cause_report.md", "reports/fix_summary.md",
                "reports/performance_comparison.md", "reports/final_acceptance_report.md",
                "evidence-sha256sums.txt",
            }
            with zipfile.ZipFile(archive_path) as zipped:
                self.assertIsNone(zipped.testzip())
                members = set(zipped.namelist())
                self.assertTrue(required <= members, required - members)
                manifest = __import__("json").loads(zipped.read("manifest.json"))
                self.assertEqual("a" * 40, manifest["source_sha"])
                missing_resource = __import__("json").loads(zipped.read("emulator-resource-contract.json"))
                self.assertEqual("NOT_CAPTURED", missing_resource["status"])
                self.assertEqual("a" * 40, missing_resource["source_sha"])
                self.assertTrue(missing_resource["timestamp_utc"])
                self.assertTrue(missing_resource["test_stage"])
                self.assertTrue(missing_resource["failure_reason"])
                source_lock = __import__("json").loads(zipped.read("source-lock.json"))
                self.assertEqual("NOT_CAPTURED", source_lock["status"])
                self.assertEqual("NOT_CAPTURED", __import__("json").loads(
                    zipped.read("runtime/runtime_ready_report.json")
                )["status"])
                self.assertEqual(b"diff --git a/file b/file\n", zipped.read("source_diff.patch"))
                self.assertEqual(b"debug-apk", zipped.read("apk/YuJian_Debug.apk"))


if __name__ == "__main__":
    unittest.main()
