import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


SCRIPT = Path(__file__).resolve().parents[1] / "api36_instrumentation_case.py"
SPEC = importlib.util.spec_from_file_location("api36_instrumentation_case", SCRIPT)
CASE = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
SPEC.loader.exec_module(CASE)


CLASS_NAME = "com.yujian.ai.ClassifierRealTfliteTensorBindingTest"
METHOD_NAME = "packagedClassifierRunsWithFrozenTensorBinding"


def passing_log(class_name=CLASS_NAME, method_name=METHOD_NAME):
    return "\n".join(
        (
            f"INSTRUMENTATION_STATUS: class={class_name}",
            "INSTRUMENTATION_STATUS: current=1",
            "INSTRUMENTATION_STATUS: numtests=1",
            f"INSTRUMENTATION_STATUS: test={method_name}",
            "INSTRUMENTATION_STATUS_CODE: 1",
            f"INSTRUMENTATION_STATUS: class={class_name}",
            f"INSTRUMENTATION_STATUS: test={method_name}",
            "INSTRUMENTATION_STATUS_CODE: 0",
            "INSTRUMENTATION_RESULT: stream=\n",
            "OK (1 test)",
            "INSTRUMENTATION_CODE: -1",
        )
    )


class Api36InstrumentationCaseTests(unittest.TestCase):
    def evaluate(self, raw=None, **kwargs):
        return CASE.evaluate_case(
            class_name=CLASS_NAME,
            method_name=METHOD_NAME,
            raw_log=passing_log() if raw is None else raw,
            command_exit_code=0,
            **kwargs,
        )

    def test_exact_single_test_passes(self):
        result = self.evaluate()
        self.assertTrue(result["passed"])
        self.assertEqual([-1], result["instrumentation_codes"])
        self.assertEqual([1, 0], result["instrumentation_status_codes"])

    def test_shell_zero_with_instrumentation_code_zero_fails(self):
        raw = passing_log().replace("INSTRUMENTATION_CODE: -1", "INSTRUMENTATION_RESULT: shortMsg=Process crashed\nINSTRUMENTATION_CODE: 0")
        result = self.evaluate(raw)
        self.assertFalse(result["passed"])
        self.assertEqual("APP_PROCESS_CRASH", result["failure_classification"])

    def test_lmk_event_fails_even_when_instrumentation_claims_success(self):
        result = self.evaluate(auxiliary_log="lowmemorykiller: Kill 'com.yujian.ai.uiv2' (pid 124) rss=670552kB")
        self.assertFalse(result["passed"])
        self.assertTrue(result["lmk_or_process_death_observed"])
        self.assertEqual("LMK_KILLED", result["failure_classification"])

    def test_finished_instrumentation_cleanup_is_not_lmk(self):
        result = self.evaluate(auxiliary_log="am_kill: stop com.yujian.ai.uiv2 due to finished inst")
        self.assertTrue(result["passed"])
        self.assertTrue(result["normal_process_cleanup"])
        self.assertFalse(result["lmk_confirmed"])

    def test_unexplained_process_death_is_distinct_from_lmk(self):
        result = self.evaluate(auxiliary_log="am_proc_died: com.yujian.ai.uiv2 pid=1234")
        self.assertFalse(result["passed"])
        self.assertEqual("APP_PROCESS_CRASH", result["failure_classification"])

    def test_assertion_failure_is_instrumentation_failure(self):
        result = self.evaluate(passing_log().replace("INSTRUMENTATION_CODE: -1", "FAILURES!!!\nINSTRUMENTATION_CODE: 0"))
        self.assertFalse(result["passed"])
        self.assertEqual("TEST_ASSERTION_FAILURE", result["reason"])

    def test_cause_and_exception_are_reported_for_a_completed_failure(self):
        raw = passing_log().replace(
            "INSTRUMENTATION_STATUS_CODE: 0",
            "INSTRUMENTATION_STATUS: stack=java.lang.AssertionError: invalid receipt\n"
            "Caused by: java.io.FileNotFoundException: asset.jpg\n"
            "INSTRUMENTATION_STATUS_CODE: -2",
        )
        result = self.evaluate(raw, failure_phase="CLASSIFIER_TFLITE_RUNTIME")
        self.assertTrue(result["completed"])
        self.assertFalse(result["passed"])
        self.assertEqual("CLASSIFIER_TFLITE_RUNTIME", result["failure_phase"])
        self.assertEqual("TEST_ASSERTION_FAILURE", result["failure_reason"])
        self.assertEqual("java.lang.AssertionError: invalid receipt", result["exception"])
        self.assertEqual("java.io.FileNotFoundException: asset.jpg", result["root_cause"])

    def test_test_package_lmk_is_not_a_main_process_kill(self):
        result = self.evaluate(auxiliary_log="lmkd: Kill 'com.yujian.ai.uiv2.test' (pid 123)")
        self.assertFalse(result["lmk_confirmed"])

    def test_cleanup_does_not_hide_prior_assertion_failure(self):
        raw = passing_log().replace("INSTRUMENTATION_CODE: -1", "FAILURES!!!\nINSTRUMENTATION_CODE: 0")
        result = self.evaluate(raw, auxiliary_log="am_kill: stop com.yujian.ai.uiv2 due to finished inst")
        self.assertFalse(result["passed"])
        self.assertEqual("TEST_ASSERTION_FAILURE", result["reason"])

    def test_java_fatal_exception_is_distinct_from_native_crash(self):
        result = self.evaluate(auxiliary_log="FATAL EXCEPTION: main Process: com.yujian.ai.uiv2")
        self.assertFalse(result["passed"])
        self.assertEqual("APP_PROCESS_CRASH", result["failure_classification"])

    def test_native_tombstone_is_distinct_from_java_crash(self):
        result = self.evaluate(auxiliary_log="Fatal signal 11 (SIGSEGV) in com.yujian.ai.uiv2 tombstone")
        self.assertFalse(result["passed"])
        self.assertEqual("NATIVE_CRASH", result["failure_classification"])

    def test_finished_inst_after_test_end_is_recorded_as_cleanup(self):
        result = self.evaluate(
            auxiliary_log="11-26 09:01:10.000  100  100 I ActivityManager: am_kill: stop com.yujian.ai.uiv2 (pid 333) due to finished inst",
            app_pids=("333",), start_time_utc="2026-11-26T09:00:00Z", end_time_utc="2026-11-26T09:01:00Z",
        )
        self.assertTrue(result["passed"])
        self.assertEqual("NORMAL_TEST_CLEANUP", result["failure_classification"])

    def test_other_pid_native_crash_does_not_contaminate_case(self):
        result = self.evaluate(
            auxiliary_log="11-26 09:00:20.000  444  444 F DEBUG: Fatal signal 11 in com.yujian.ai.uiv2",
            app_pids=("333",), start_time_utc="2026-11-26T09:00:00Z", end_time_utc="2026-11-26T09:01:00Z",
        )
        self.assertTrue(result["passed"])

    def test_matching_pid_and_time_confirm_lmk(self):
        result = self.evaluate(
            auxiliary_log="11-26 09:00:20.000  100  100 I lmkd: Kill com.yujian.ai.uiv2 (pid 333)",
            app_pids=("333",), start_time_utc="2026-11-26T09:00:00Z", end_time_utc="2026-11-26T09:01:00Z",
        )
        self.assertEqual("LMK_KILLED", result["failure_classification"])

    def test_other_process_lmk_does_not_contaminate_case(self):
        result = self.evaluate(
            auxiliary_log="11-26 09:00:20.000  100  100 I lmkd: Kill com.yujian.ai.uiv2 (pid 444)",
            app_pids=("333",), start_time_utc="2026-11-26T09:00:00Z", end_time_utc="2026-11-26T09:01:00Z",
        )
        self.assertTrue(result["passed"])
        self.assertFalse(result["lmk_confirmed"])

    def test_event_outside_case_window_does_not_contaminate_case(self):
        result = self.evaluate(
            auxiliary_log="11-26 09:02:20.000  100  100 I lmkd: Kill com.yujian.ai.uiv2 (pid 333)",
            app_pids=("333",), start_time_utc="2026-11-26T09:00:00Z", end_time_utc="2026-11-26T09:01:00Z",
        )
        self.assertTrue(result["passed"])

    def test_wrong_test_name_fails(self):
        result = self.evaluate(passing_log(method_name="someOtherTest"))
        self.assertFalse(result["passed"])
        self.assertFalse(result["started"])
        self.assertFalse(result["completed"])
        self.assertEqual("TEST_NOT_STARTED", result["event_classification"])

    def test_sdk_or_avd_start_failure_is_infrastructure_blocked(self):
        result = self.evaluate("No devices/emulators found; AVD boot failed")
        self.assertFalse(result["passed"])
        self.assertEqual("INFRA_BLOCKED", result["event_classification"])

    def test_started_without_completion_is_not_completed(self):
        result = self.evaluate(passing_log().replace("INSTRUMENTATION_STATUS_CODE: 0", ""))
        self.assertFalse(result["passed"])
        self.assertEqual("TEST_NOT_COMPLETED", result["event_classification"])

    def test_extra_completed_test_fails(self):
        raw = passing_log().replace("INSTRUMENTATION_STATUS_CODE: 0", "INSTRUMENTATION_STATUS_CODE: 0\nINSTRUMENTATION_STATUS_CODE: 0")
        result = self.evaluate(raw)
        self.assertFalse(result["passed"])
        self.assertEqual("EXPECTED_ONE_COMPLETED_TEST", result["reason"])

    def test_other_method_cannot_supply_the_only_completion(self):
        raw = passing_log().replace(
            "INSTRUMENTATION_STATUS: test=packagedClassifierRunsWithFrozenTensorBinding\nINSTRUMENTATION_STATUS_CODE: 0",
            "INSTRUMENTATION_STATUS: test=someOtherTest\nINSTRUMENTATION_STATUS_CODE: 0",
        )
        result = self.evaluate(raw)
        self.assertFalse(result["passed"])

    def test_another_test_event_in_same_command_fails(self):
        raw = passing_log().replace(
            "INSTRUMENTATION_RESULT: stream=",
            "INSTRUMENTATION_STATUS: class=com.yujian.ai.OtherTest\n"
            "INSTRUMENTATION_STATUS: test=other\n"
            "INSTRUMENTATION_STATUS_CODE: 1\n"
            "INSTRUMENTATION_STATUS: class=com.yujian.ai.OtherTest\n"
            "INSTRUMENTATION_STATUS: test=other\n"
            "INSTRUMENTATION_STATUS_CODE: 0\n"
            "INSTRUMENTATION_RESULT: stream=",
        )
        result = self.evaluate(raw)
        self.assertFalse(result["passed"])

    def test_nonzero_shell_exit_fails(self):
        result = CASE.evaluate_case(
            class_name=CLASS_NAME,
            method_name=METHOD_NAME,
            raw_log=passing_log(),
            command_exit_code=1,
        )
        self.assertFalse(result["passed"])
        self.assertEqual("INSTRUMENTATION_COMMAND_EXIT_1", result["reason"])

    def test_timeout_fails(self):
        result = CASE.evaluate_case(
            class_name=CLASS_NAME,
            method_name=METHOD_NAME,
            raw_log=passing_log(),
            command_exit_code=0,
            timed_out=True,
        )
        self.assertFalse(result["passed"])
        self.assertEqual("INSTRUMENTATION_TIMEOUT", result["reason"])
        self.assertEqual("INSTRUMENTATION_TIMEOUT", result["event_classification"])

    def test_slim_sam_timeout_is_not_mislabeled_as_instrumentation_timeout(self):
        result = CASE.evaluate_case(
            class_name=CLASS_NAME,
            method_name=METHOD_NAME,
            raw_log=passing_log(),
            auxiliary_log="I SlimSamTiming: RECOGNITION_ATTEMPT_DEADLINE_EXCEEDED_SLIMSAM_TIMEOUT stage=SLIMSAM",
            command_exit_code=124,
            timed_out=True,
        )
        self.assertEqual("SLIMSAM_TIMEOUT", result["failure_classification"])
        self.assertEqual("SLIMSAM_TIMEOUT", result["reason"])

    def test_attempt_failure_without_crash_preserves_slim_sam_timeout(self):
        result = CASE.evaluate_case(
            class_name=CLASS_NAME,
            method_name=METHOD_NAME,
            raw_log=passing_log(),
            command_exit_code=124,
            timed_out=True,
            app_alive_at_timeout=True,
            attempt_failure={"failureCode": "SLIMSAM_TIMEOUT"},
        )
        self.assertFalse(result["native_crash"])
        self.assertTrue(result["app_alive_at_timeout"])
        self.assertEqual("SLIMSAM_TIMEOUT", result["failure_classification"])

    def test_instrumentation_stuck_while_app_alive_is_not_native_crash(self):
        result = CASE.evaluate_case(
            class_name=CLASS_NAME,
            method_name=METHOD_NAME,
            raw_log=passing_log(),
            command_exit_code=124,
            timed_out=True,
            app_alive_at_timeout=True,
        )
        self.assertFalse(result["native_crash"])
        self.assertEqual("INSTRUMENTATION_TIMEOUT", result["failure_classification"])

    def test_fatal_signal_takes_priority_over_runner_timeout(self):
        result = CASE.evaluate_case(
            class_name=CLASS_NAME,
            method_name=METHOD_NAME,
            raw_log=passing_log(),
            auxiliary_log="Fatal signal 11 in com.yujian.ai.uiv2 tombstone",
            command_exit_code=124,
            timed_out=True,
        )
        self.assertEqual("NATIVE_CRASH", result["failure_classification"])

    def test_background_lmk_is_memory_pressure_not_app_lmk(self):
        result = self.evaluate(auxiliary_log="lowmemorykiller: Kill 'com.android.systemui' (pid 124) rss=670552kB")
        self.assertTrue(result["passed"])
        self.assertFalse(result["lmk_confirmed"])
        self.assertTrue(result["background_lmk_observed"])
        self.assertEqual("MEMORY_PRESSURE", result["failure_classification"])

    def test_normal_test_force_stop_is_reported_as_cleanup(self):
        result = self.evaluate(auxiliary_log="am_kill: stop com.yujian.ai.uiv2 due to finished inst")
        self.assertTrue(result["passed"])
        self.assertEqual("NORMAL_TEST_CLEANUP", result["failure_classification"])

    def test_no_normal_summary_fails(self):
        result = self.evaluate(passing_log().replace("OK (1 test)", ""))
        self.assertFalse(result["passed"])
        self.assertEqual("NORMAL_ONE_TEST_SUMMARY_MISSING", result["reason"])

    def test_empty_optional_attempt_failure_file_does_not_abort_case_parser(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            log = root / "instrumentation.log"
            log.write_text(passing_log(), encoding="utf-8")
            attempt_failure = root / "attempt_failure.json"
            attempt_failure.write_text("", encoding="utf-8")
            output = root / "result.json"
            junit = root / "result.xml"
            process = subprocess.run([
                sys.executable, str(SCRIPT),
                "--class-name", CLASS_NAME,
                "--method-name", METHOD_NAME,
                "--log", str(log),
                "--command-exit-code", "0",
                "--attempt-failure-json", str(attempt_failure),
                "--json-out", str(output),
                "--xml-out", str(junit),
            ], capture_output=True, text=True, check=False)
            self.assertEqual(0, process.returncode, process.stderr)
            result = json.loads(output.read_text(encoding="utf-8"))
            self.assertTrue(result["passed"], result)
            self.assertIn("JSONDecodeError", result["attempt_failure_parse_error"])
            self.assertTrue(junit.is_file())


if __name__ == "__main__":
    unittest.main()
