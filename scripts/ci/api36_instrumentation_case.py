#!/usr/bin/env python3
"""Fail-closed single-test result parser for the API36 hosted emulator smoke."""

from __future__ import annotations

import argparse
from datetime import datetime, timedelta, timezone
import json
from pathlib import Path
import re
import xml.etree.ElementTree as ET


def lmk_victim(line: str) -> str | None:
    match = re.search(
        r"\b(?:lmkd|lowmemorykiller)\s*:\s*(?:Kill(?:ed|ing)?(?: process)?)\s+"
        r"['\"]?([\w.:-]+)['\"]?\s+\((?:pid\s+)?\d+\)", line, re.I,
    )
    return match[1] if match else None


def _case_log_lines(log: str, pids: tuple[str, ...], start: str, end: str) -> list[str]:
    """Keep only logcat events tied to this test's process and UTC interval."""
    if not start or not end:
        return log.splitlines()  # Unit fixtures without runtime metadata.
    begin = datetime.fromisoformat(start.replace("Z", "+00:00"))
    finish = datetime.fromisoformat(end.replace("Z", "+00:00"))
    known_pids = {pid for row in pids for pid in row.split() if pid.isdigit()}
    selected: list[str] = []
    for line in log.splitlines():
        threadtime = re.match(r"^(\d\d)-(\d\d)\s+(\d\d):(\d\d):(\d\d)\.(\d+)\s+(\d+)\s+\d+\s+", line)
        epoch = re.match(r"^(\d{10})\.(\d+)\s+(\d+)\s+\d+\s+", line)
        if threadtime:
            month, day, hour, minute, second, fraction, source_pid = threadtime.groups()
            event_time = datetime(begin.year, int(month), int(day), int(hour), int(minute), int(second),
                                  int(fraction[:6].ljust(6, "0")), tzinfo=timezone.utc)
        elif epoch:
            seconds, fraction, source_pid = epoch.groups()
            event_time = datetime.fromtimestamp(int(seconds) + int(fraction[:6].ljust(6, "0")) / 1e6, timezone.utc)
        else:
            continue  # An undated global log line cannot prove an in-window death.
        if not begin <= event_time <= finish:
            continue
        target = re.search(r"\bpid\s*[=: ]\s*(\d+)\b|\(pid\s+(\d+)\)|\((\d+)\)", line, re.I)
        target_pid = next((group for group in target.groups() if group), None) if target else source_pid
        if known_pids and target_pid not in known_pids:
            continue
        if not known_pids:
            continue  # A package name without a sampled PID is insufficient for attribution.
        selected.append(line)
    return selected


def evaluate_case(
    *,
    class_name: str,
    method_name: str,
    raw_log: str,
    auxiliary_log: str = "",
    command_exit_code: int,
    failure_phase: str = "INSTRUMENTATION",
    timed_out: bool = False,
    app_pids: tuple[str, ...] = (),
    instrumentation_pids: tuple[str, ...] = (),
    start_time_utc: str = "",
    end_time_utc: str = "",
    attempt_failure: dict[str, object] | None = None,
    app_alive_at_timeout: bool = False,
) -> dict[str, object]:
    status_events: list[dict[str, object]] = []
    pending_status: dict[str, str] = {}
    for line in raw_log.splitlines():
        match = re.match(r"^INSTRUMENTATION_STATUS: ([^=]+)=(.*)$", line)
        if match:
            pending_status[match.group(1)] = match.group(2)
            continue
        match = re.match(r"^INSTRUMENTATION_STATUS_CODE:\s*(-?\d+)\s*$", line)
        if match:
            status_events.append({
                "class": pending_status.get("class"),
                "test": pending_status.get("test"),
                "code": int(match.group(1)),
            })
            pending_status = {}
    status_codes = [int(event["code"]) for event in status_events]
    started = any(
        event["class"] == class_name and event["test"] == method_name and event["code"] == 1
        for event in status_events
    )
    final_codes = [int(value) for value in re.findall(r"^INSTRUMENTATION_CODE:\s*(-?\d+)\s*$", raw_log, re.M)]
    case_pids = app_pids + instrumentation_pids
    event_lines = raw_log.splitlines() + _case_log_lines(auxiliary_log, case_pids,
                                                        start_time_utc, end_time_utc)
    app = re.compile(r"com\.yujian\.ai\.uiv2(?:\.test)?\b", re.I)
    cleanup_end = (datetime.fromisoformat(end_time_utc.replace("Z", "+00:00")) +
                   timedelta(seconds=60)).isoformat() if end_time_utc else ""
    cleanup_lines = raw_log.splitlines() + _case_log_lines(auxiliary_log, case_pids,
                                                           start_time_utc, cleanup_end)
    lmk_confirmed = any(lmk_victim(line) == "com.yujian.ai.uiv2" for line in event_lines)
    target_pids = {pid for row in case_pids for pid in row.split() if pid.isdigit()}
    def belongs_to_test_process(line: str) -> bool:
        if app.search(line):
            return True
        return any(re.search(rf"(?<!\d){re.escape(pid)}(?!\d)", line) for pid in target_pids)

    native_crash = any(
        re.search(r"fatal signal\s+\d+|tombstone|crash_dump|debuggerd.*(?:crash|dump)", line, re.I)
        and belongs_to_test_process(line)
        for line in event_lines
    )
    java_crash = any(
        re.search(r"fatal exception", line, re.I)
        for line in event_lines
    )
    generic_crash = any(
        re.search(r"fatal exception|process crashed", line, re.I)
        and (app.search(line) or "fatal exception" in line.lower()
             or "INSTRUMENTATION_RESULT: shortMsg=Process crashed" in line)
        for line in event_lines
    )
    process_crash = native_crash or java_crash or generic_crash
    normal_cleanup = any(
        app.search(line) and re.search(r"\bam_kill\b.*\bfinished inst\b", line, re.I)
        for line in cleanup_lines
    )
    assertion_failure = any(re.search(r"AssertionError|FAILURES!!!", line, re.I) for line in raw_log.splitlines())
    unknown_death = any(
        app.search(line) and re.search(r"\b(?:am_proc_died|SIGKILL|am_kill)\b", line, re.I)
        and not re.search(r"\bfinished inst\b", line, re.I)
        for line in event_lines
    )
    lmk_or_process_death = lmk_confirmed or process_crash or unknown_death
    failed_status = any(code < 0 and code != -1 for code in status_codes)
    failed_marker = bool(
        re.search(r"(?i)FAILURES!!!|INSTRUMENTATION_RESULT: shortMsg=|test run failed|instrumentation aborted", raw_log)
    )
    normal_summary = bool(re.search(r"^OK \(1 test\)\s*$", raw_log, re.M))
    passed = (
        command_exit_code == 0
        and not timed_out
        and started
        and status_events == [
            {"class": class_name, "test": method_name, "code": 1},
            {"class": class_name, "test": method_name, "code": 0},
        ]
        and final_codes == [-1]
        and not failed_status
        and not failed_marker
        and not lmk_or_process_death
        and normal_summary
    )
    unique_lines = list(dict.fromkeys(line.strip() for line in event_lines))
    deadline = re.compile(
        r"\b(?:RECOGNITION_ATTEMPT_DEADLINE_EXCEEDED_SLIMSAM_TIMEOUT\w*|SLIMSAM_TIMEOUT)\b"
        r"|\bATTEMPT_DEADLINE_EXCEEDED\s+stage=SLIMSAM\b", re.I,
    )
    deadline_lines = [line for line in unique_lines if deadline.search(line)]
    failure_codes: list[str] = []
    if isinstance(attempt_failure, dict):
        for key in ("failureCode", "failure_code", "code", "reason"):
            value = attempt_failure.get(key)
            if isinstance(value, str):
                failure_codes.append(value.upper())
        serialized_failure = json.dumps(attempt_failure, ensure_ascii=False).upper()
        for code in (
            "SLIMSAM_TIMEOUT", "NATIVE_SESSION_POISONED", "NATIVE_TERMINATION_UNCONFIRMED",
            "MEMORY_REDLINE", "MASK_UNTRUSTED", "FISH_PATH_FAILURE", "RESULT_HANDOFF_FAILURE",
            "RESULT_RENDER_FAILURE",
        ):
            if code in serialized_failure:
                failure_codes.append(code)
    known_failure_codes = (
        "SLIMSAM_TIMEOUT", "NATIVE_SESSION_POISONED", "NATIVE_TERMINATION_UNCONFIRMED",
        "MEMORY_REDLINE", "MASK_UNTRUSTED", "FISH_PATH_FAILURE", "RESULT_HANDOFF_FAILURE",
        "RESULT_RENDER_FAILURE",
    )
    failure_code = next((
        known for candidate in failure_codes for known in known_failure_codes
        if known in candidate
    ), None)
    if passed:
        reason = "NONE"
    elif native_crash:
        reason = "NATIVE_CRASH"
    elif lmk_confirmed:
        reason = "LMK_KILLED"
    elif failure_code:
        reason = failure_code
    elif deadline_lines:
        reason = "SLIMSAM_TIMEOUT"
    elif timed_out:
        reason = "INSTRUMENTATION_TIMEOUT"
    elif java_crash or generic_crash or unknown_death:
        reason = "APP_PROCESS_CRASH"
    elif assertion_failure:
        reason = "TEST_ASSERTION_FAILURE"
    elif failed_status or failed_marker:
        reason = "INSTRUMENTATION_FAILURE"
    elif command_exit_code != 0:
        reason = f"INSTRUMENTATION_COMMAND_EXIT_{command_exit_code}"
    elif not started:
        reason = "EXPECTED_TEST_NOT_STARTED"
    elif final_codes != [-1]:
        reason = "INSTRUMENTATION_CODE_NOT_EXACTLY_MINUS_ONE"
    elif status_codes.count(0) != 1:
        reason = "EXPECTED_ONE_COMPLETED_TEST"
    else:
        reason = "NORMAL_ONE_TEST_SUMMARY_MISSING"
    infra_failure = bool(re.search(
        r"no devices/emulators|device offline|emulator.*(?:boot|launch).*fail|"
        r"AVD.*(?:not found|fail)|SDK.*(?:not found|missing)", raw_log, re.I,
    ))
    if passed:
        event_classification = "EXPECTED_CLEANUP" if normal_cleanup else "NORMAL_COMPLETION"
    elif infra_failure:
        event_classification = "INFRA_BLOCKED"
    elif native_crash:
        event_classification = "NATIVE_CRASH"
    elif lmk_confirmed:
        event_classification = "LMK_KILLED"
    elif failure_code:
        event_classification = failure_code
    elif deadline_lines:
        event_classification = "SLIMSAM_TIMEOUT"
    elif timed_out:
        event_classification = "INSTRUMENTATION_TIMEOUT"
    elif not started:
        event_classification = "TEST_NOT_STARTED"
    elif status_codes.count(0) != 1:
        event_classification = "TEST_NOT_COMPLETED"
    else:
        event_classification = reason
    completed = started and any(
        event["class"] == class_name and event["test"] == method_name
        and event["code"] in (0, -1, -2, -3, -4)
        for event in status_events
    )
    failure_lines = []
    exception = None
    root_cause = None
    if not passed:
        relevant = re.compile(
            r"INSTRUMENTATION_STATUS: stack=|INSTRUMENTATION_RESULT: shortMsg=|"
            r"Exception|Error|Caused by:|FAILURES!!!|fatal signal|lmkd|lowmemorykiller|SLIMSAM_RESULT_FAILED",
            re.I,
        )
        failure_lines = (deadline_lines[:6] + [
            line for line in unique_lines if not deadline.search(line) and relevant.search(line)
        ][:14]) or [line.strip() for line in raw_log.splitlines() if line.strip()][-8:]
        stack = "\n".join(line.removeprefix("INSTRUMENTATION_STATUS: stack=")
                          for line in raw_log.splitlines())
        exception_match = re.search(r"^([\w.$]+(?:Exception|Error|Throwable)(?::[^\n]*)?)$", stack, re.M)
        if exception_match:
            exception = exception_match[1]
        causes = re.findall(r"^\s*Caused by:\s*(.+)$", stack, re.M)
        root_cause = causes[-1] if causes else reason
        if deadline_lines and started and not lmk_or_process_death:
            root_cause = "SLIMSAM_TIMEOUT"
        if len(failure_lines) > 20:
            failure_lines = failure_lines[:20]
    background_lmk = any(
        (victim := lmk_victim(line)) is not None and victim != "com.yujian.ai.uiv2"
        for line in event_lines
    )
    if infra_failure:
        failure_classification = "INFRA_BLOCKED"
    elif native_crash:
        failure_classification = "NATIVE_CRASH"
    elif lmk_confirmed:
        failure_classification = "LMK_KILLED"
    elif failure_code:
        failure_classification = failure_code
    elif deadline_lines:
        failure_classification = "SLIMSAM_TIMEOUT"
    elif timed_out:
        failure_classification = "INSTRUMENTATION_TIMEOUT"
    elif java_crash or generic_crash or unknown_death:
        failure_classification = "APP_PROCESS_CRASH"
    elif background_lmk:
        failure_classification = "MEMORY_PRESSURE"
    elif passed and normal_cleanup:
        failure_classification = "NORMAL_TEST_CLEANUP"
    elif passed:
        failure_classification = "NONE"
    else:
        failure_classification = reason
    return {
        "class": class_name,
        "test": f"{class_name}#{method_name}",
        "test_method": method_name,
        "started": started,
        "completed": completed,
        "instrumentation_status_codes": status_codes,
        "instrumentation_events": status_events,
        "instrumentation_codes": final_codes,
        "command_exit_code": command_exit_code,
        "timed_out": timed_out,
        "lmk_or_process_death_observed": lmk_or_process_death,
        "lmk_confirmed": lmk_confirmed,
        "process_crash": process_crash,
        "java_crash": java_crash,
        "native_crash": native_crash,
        "assertion_failure": assertion_failure,
        "normal_process_cleanup": normal_cleanup,
        "app_alive_at_timeout": app_alive_at_timeout,
        "attempt_failure": attempt_failure,
        "background_lmk_observed": background_lmk,
        "process_death_unknown": unknown_death,
        "normal_summary": normal_summary,
        "passed": passed,
        "reason": reason,
        "failure_classification": failure_classification,
        "failure_phase": "NONE" if passed else failure_phase,
        "failure_reason": reason,
        "exception": exception,
        "root_cause": root_cause,
        "relevant_log_excerpt": "\n".join(line[:500] for line in failure_lines),
        "event_classification": event_classification,
        "app_pids": list(app_pids),
        "instrumentation_pids": list(instrumentation_pids),
        "start_time_utc": start_time_utc,
        "end_time_utc": end_time_utc,
    }


def write_junit(result: dict[str, object], path: Path) -> None:
    passed = result["passed"] is True
    suite = ET.Element(
        "testsuite",
        {
            "name": str(result["class"]),
            "tests": "1",
            "failures": "0" if passed else "1",
            "errors": "0",
            "skipped": "0",
        },
    )
    case = ET.SubElement(
        suite,
        "testcase",
        {"classname": str(result["class"]), "name": str(result["test_method"])},
    )
    if not passed:
        failure = ET.SubElement(case, "failure", {"message": str(result["reason"])})
        failure.text = f"API36 instrumentation case failed: {result['reason']}"
    root = ET.Element("testsuites", tests="1", failures="0" if passed else "1", errors="0")
    root.append(suite)
    path.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(root).write(path, encoding="utf-8", xml_declaration=True)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--class-name", required=True)
    parser.add_argument("--method-name", required=True)
    parser.add_argument("--log", required=True, type=Path)
    parser.add_argument("--auxiliary-log", type=Path)
    parser.add_argument("--command-exit-code", required=True, type=int)
    parser.add_argument("--failure-phase", default="INSTRUMENTATION")
    parser.add_argument("--timed-out", action="store_true")
    parser.add_argument("--app-pids", type=Path)
    parser.add_argument("--instrumentation-pids", type=Path)
    parser.add_argument("--start-time-utc", default="")
    parser.add_argument("--end-time-utc", default="")
    parser.add_argument("--attempt-failure-json", type=Path)
    parser.add_argument("--app-alive-at-timeout", action="store_true")
    parser.add_argument("--json-out", required=True, type=Path)
    parser.add_argument("--xml-out", required=True, type=Path)
    args = parser.parse_args()

    raw_log = args.log.read_text(encoding="utf-8", errors="replace") if args.log.is_file() else ""
    auxiliary_log = (
        args.auxiliary_log.read_text(encoding="utf-8", errors="replace")
        if args.auxiliary_log and args.auxiliary_log.is_file()
        else ""
    )

    def pid_rows(path: Path | None) -> tuple[str, ...]:
        if path is None or not path.is_file():
            return ()
        return tuple(line.strip() for line in path.read_text(encoding="utf-8", errors="replace").splitlines() if line.strip())

    attempt_failure = None
    attempt_failure_parse_error = None
    if args.attempt_failure_json and args.attempt_failure_json.is_file():
        try:
            parsed_failure = json.loads(args.attempt_failure_json.read_text(encoding="utf-8", errors="replace"))
            if not isinstance(parsed_failure, dict):
                raise ValueError("attempt failure evidence must be a JSON object")
            attempt_failure = parsed_failure
        except (OSError, json.JSONDecodeError, ValueError) as error:
            attempt_failure_parse_error = f"{type(error).__name__}:{str(error)[:300]}"

    result = evaluate_case(
        class_name=args.class_name,
        method_name=args.method_name,
        raw_log=raw_log,
        auxiliary_log=auxiliary_log,
        command_exit_code=args.command_exit_code,
        timed_out=args.timed_out,
        failure_phase=args.failure_phase,
        app_pids=pid_rows(args.app_pids),
        instrumentation_pids=pid_rows(args.instrumentation_pids),
        start_time_utc=args.start_time_utc,
        end_time_utc=args.end_time_utc,
        attempt_failure=attempt_failure,
        app_alive_at_timeout=args.app_alive_at_timeout,
    )
    if attempt_failure_parse_error:
        result["attempt_failure_parse_error"] = attempt_failure_parse_error
    args.json_out.parent.mkdir(parents=True, exist_ok=True)
    args.json_out.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    write_junit(result, args.xml_out)
    print(json.dumps(result, sort_keys=True))
    return 0 if result["passed"] is True else 1


if __name__ == "__main__":
    raise SystemExit(main())
