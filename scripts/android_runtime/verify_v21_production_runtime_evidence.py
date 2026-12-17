#!/usr/bin/env python3
"""Verify API28 production-flow evidence against one exact source and APK."""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import re
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

STAGES = [
    ("PHOTO_STABLE", 0), ("ORB_WAKE", 350), ("ORB_RELEASE", 600),
    ("PERIMETER_ARRIVAL", 125), ("PATH_TO_FISH", 125), ("CONTOUR_A", 450),
    ("CONTOUR_B", 450), ("CONTOUR_C", 450), ("FISH_GOLD_PEAK", 1_000),
    ("ORB_RETURN", 350), ("ORB_TO_NAME", 850), ("SPECIES_NAME_REVEAL", 800),
    ("RESIDUE_SETTLE", 450),
]
HANDOFF = ["NAME_STABLE", "PHOTO_SETTLE", "RESULT_SCENE_HANDOFF", "RESULT_INFO_ARRIVAL", "RESULT_SCENE_STABLE"]
NAVIGATION = ["CREATED", "PROCESSING_COMPLETE", "HANDOFF_READY", "NAVIGATION_REQUESTED", "RESULT_ATTACHED", "HANDOFF_COMPLETED"]
HOST_ONLY_CHECKS = {"T02_ATTEMPT_ISOLATION", "T13_60S_DEADLINE", "T28_EVIDENCE_INTEGRITY"}
PERCENTILE_MINIMUM_SAMPLES = 20


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def read_json(path: Path) -> dict[str, Any]:
    if not path.is_file() or path.stat().st_size == 0:
        raise ValueError(f"required evidence is missing: {path}")
    value = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(value, dict):
        raise ValueError(f"expected JSON object: {path}")
    return value


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def percentile_summary(samples_ms: list[int]) -> dict[str, Any]:
    """Report percentiles only when there are enough independent flow samples."""
    if any(type(value) is not int or value < 0 for value in samples_ms):
        raise ValueError("performance samples must be nonnegative integer milliseconds")
    ordered = sorted(samples_ms)
    result: dict[str, Any] = {
        "sampleCount": len(ordered),
        "minimumSampleCount": PERCENTILE_MINIMUM_SAMPLES,
        "status": "INSUFFICIENT_SAMPLE_COUNT",
        "p50Ms": None,
        "p90Ms": None,
        "p95Ms": None,
    }
    if len(ordered) < PERCENTILE_MINIMUM_SAMPLES:
        return result

    def nearest_rank(percentile: int) -> int:
        rank = math.ceil((percentile / 100.0) * len(ordered))
        return ordered[max(0, rank - 1)]

    result.update({
        "status": "QUALIFIED",
        "p50Ms": nearest_rank(50),
        "p90Ms": nearest_rank(90),
        "p95Ms": nearest_rank(95),
    })
    return result


def log_events(path: Path, name: str, identity: dict[str, Any]) -> list[dict[str, str]]:
    field = re.compile(r"([A-Za-z_][A-Za-z0-9_]*)=([^\s]+)")
    found = []
    for line in path.read_text(encoding="utf-8", errors="replace").splitlines():
        if name not in line:
            continue
        values = dict(field.findall(line))
        if values.get("session") == identity.get("recognitionSessionId") and values.get("attempt") == identity.get("recognitionAttemptId"):
            found.append(values)
    return found


def verify(args: argparse.Namespace) -> dict[str, Any]:
    root = args.evidence_dir.resolve()
    app_apk = args.app_apk.resolve()
    require(app_apk.is_file() and app_apk.stat().st_size > 0, f"app APK missing: {app_apk}")
    apk_sha = sha256(app_apk)

    runtime = read_json(root / "app-runtime/runtime_provenance.json")
    require(runtime.get("sourceCommitSha") == args.build_sha, "app runtime source SHA mismatch")
    require(runtime.get("apkSha256") == apk_sha, "installed APK SHA mismatch")
    require(int(runtime.get("apkBytes", 0)) == app_apk.stat().st_size, "installed APK byte count mismatch")
    device = runtime.get("device") or {}
    require(device.get("sdkInt") == args.expected_api_level, "runtime API level mismatch")
    require(runtime.get("clockSource") == "android.os.SystemClock.uptimeMillis", "unexpected runtime clock source")
    if args.expected_api_level == 28:
        fingerprint = str(device.get("fingerprint", ""))
        require(
            "generic" in fingerprint.lower() or "ranchu" in fingerprint.lower() or "goldfish" in fingerprint.lower(),
            f"API28 target does not identify as an Android emulator: {device}",
        )

    flow = read_json(root / "production-flow/production_e2e_test_report.json")
    guardrail = read_json(root / "production-flow/guardrail_test_report.json")
    require(flow.get("status") == "PASS", "production Home → picker → Result E2E failed")
    require(flow.get("sourceCommitSha") == args.build_sha, "E2E report source SHA mismatch")
    require(flow.get("test") == "Api28EmulatorHomePickerAutoRecognitionAndResultHandoff", "wrong API28 test case")
    require(
        flow.get("sourceFixtureSha256") == "a7ed3bb0410c191364f6d853b4078aebdc2f3b9baa4da34b7b3f6e8e0e93a56b",
        "production E2E did not use the frozen test photo",
    )
    require(flow.get("selectedPhotoSha256") == read_json(root / "app-runtime/runtime_matrix.json").get("identity", {}).get("photoSha256"),
            "picker-selected photo identity differs from the production runtime identity")
    require(guardrail.get("status") == "PASS" and guardrail.get("sourceCommitSha") == args.build_sha,
            "attempt-isolation/deadline guardrail test did not pass")
    require(guardrail.get("attemptIsolation") == "PASS" and guardrail.get("deadlineExpiryBoundary") == "PASS",
            "attempt-isolation/deadline guardrail assertions are incomplete")
    require(guardrail.get("deadlineMs") == 60_000, "guardrail did not use the production 60-second deadline")

    model_trace = read_json(root / "apk-model/apk_model_trace.json")
    require(model_trace.get("build_sha") == args.build_sha and model_trace.get("apk_sha256") == apk_sha,
            "APK model trace does not bind to this source and APK")
    magic = model_trace.get("magic_touch") or {}
    require(magic.get("production_engine") == "MAGIC_TOUCH_V2", "APK does not identify MagicTouch V2 as the production segmenter")
    require(magic.get("fallback_engine") == "NONE", "APK retains a production segmentation fallback")
    require(re.fullmatch(r"[0-9a-f]{64}", str(magic.get("sha256", ""))) is not None and int(magic.get("bytes", 0)) > 0,
            "packaged MagicTouch INT8 asset identity is missing")
    classifier = model_trace.get("MODEL_SHA256")
    detector = model_trace.get("detector") or {}
    require(classifier == "29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18",
            "APK Classifier release SHA does not match the frozen production release")
    require(detector.get("model_id") == "DET_FISH_v0.3" and re.fullmatch(r"[0-9a-f]{64}", str(detector.get("sha256", ""))) is not None,
            "APK Detector release identity is missing")

    model_contract = read_json(root / "app-runtime/model_release_contract.json")
    require(model_contract.get("sha256") == classifier, "runtime Classifier identity differs from the APK")
    matrix = read_json(root / "app-runtime/runtime_matrix.json")
    identity = matrix.get("identity") or {}
    for key in ("recognitionSessionId", "recognitionAttemptId", "imageId", "photoSha256"):
        require(bool(identity.get(key)), f"runtime identity missing {key}")
    require(identity.get("photoIdentityValid") is True, "production PhotoIdentity did not validate")
    require(matrix.get("stageCount") == 13 and matrix.get("requiredAnimationBudgetMs") == 6_000,
            "runtime does not match the 13-stage / 6000ms animation contract")
    require(matrix.get("stageSequencePass") is True and matrix.get("stageDurationContractPass") is True,
            "production state machine did not pass stage ordering/duration checks")
    require(matrix.get("resultDeliveryOutcome") == "FULL_REVEAL_PASS", "production result did not complete a full reveal")

    timeline = read_json(root / "app-runtime/stage_timeline.json").get("stages") or []
    expected_ids = [name for name, _ in STAGES]
    expected_durations = {name: duration for name, duration in STAGES}
    require([row.get("stageId") for row in timeline] == expected_ids, "stage timeline is not the exact ordered 13-stage sequence")
    previous_end: int | None = None
    active_total = 0
    for row in timeline:
        stage = str(row.get("stageId"))
        start, end = int(row.get("stageStartTimestampMs", -1)), int(row.get("stageEndTimestampMs", -1))
        elapsed, active = int(row.get("stageDurationMs", -1)), int(row.get("activeDurationMs", -1))
        required, gate_wait = int(row.get("requiredDurationMs", -1)), int(row.get("gateWaitDurationMs", 0))
        require(start >= 0 and end >= start and elapsed == end - start, f"invalid stage timing for {stage}")
        require(required == expected_durations[stage], f"frozen minimum duration changed for {stage}")
        require(active >= required and 0 <= gate_wait <= elapsed and active == elapsed - gate_wait,
                f"stage did not accrue its real active duration for {stage}")
        require(row.get("sessionId") == identity["recognitionSessionId"] and row.get("attemptId") == identity["recognitionAttemptId"],
                f"session/attempt identity changed at {stage}")
        require(previous_end is None or start >= previous_end, f"stage clock regressed at {stage}")
        previous_end = end
        active_total += active
    require(active_total >= 6_000, "measured active stage time is below 6000ms")

    path = read_json(root / "app-runtime/path_identity_trace.json")
    require(path.get("status") == "PASS" and path.get("fullReveal") is True, "real MagicTouch FishPath did not qualify")
    require(path.get("fishPathId") and path.get("fishPathId") == path.get("returnPathId"), "FishPath / automatic RETURN identities differ")
    require(path.get("maskSha256") and re.fullmatch(r"[0-9a-f]{64}", str(path.get("maskSha256"))) is not None,
            "runtime Mask SHA-256 is missing")
    returned = path.get("acceptedAutomaticReturn") or {}
    require(returned.get("source") == "FISH_CONTOUR" and returned.get("target") == "ORB_CORE" and returned.get("feedback") == "RETURN",
            "accepted automatic RETURN event has incorrect endpoints")
    require(returned.get("pathId") == path.get("fishPathId"), "accepted RETURN does not carry the produced FishPath")

    attempt_events_path = root / "test-runtime/production_attempt_events.jsonl"
    require(attempt_events_path.is_file() and attempt_events_path.stat().st_size > 0,
            "exact-attempt production runtime event log is missing")
    attempt_events = []
    for line in attempt_events_path.read_text(encoding="utf-8").splitlines():
        if line.strip():
            event = json.loads(line)
            if event.get("attemptId") == identity["recognitionAttemptId"]:
                attempt_events.append(event)
    require(bool(attempt_events), "production runtime event log has no rows for the accepted attempt")
    magic_events = [event for event in attempt_events if event.get("eventType") == "MAGICTOUCH_PRODUCTION_INFERENCE_ACCEPTED"]
    require(bool(magic_events), "production event log has no accepted MagicTouch V2 inference event")
    magic_event = magic_events[-1]
    require(magic_event.get("selectedEngine") == "MAGIC_TOUCH_V2" and magic_event.get("fallbackEngine") == "NONE",
            "accepted segmentation event used an unexpected engine or fallback")
    require(magic_event.get("productionInferenceAccepted") is True and magic_event.get("fishPathStatus") == "READY",
            "accepted MagicTouch inference did not produce a ready FishPath")
    require(int(magic_event.get("totalInferenceMs", 0)) > 0 and int(magic_event.get("photoToFishPathMs", 0)) > 0,
            "real MagicTouch / Mask / FishPath timing is missing")

    prewarm_started = [event for event in attempt_events if event.get("eventType") == "TAB3_GLYPH_PREWARM_STARTED"]
    prewarm_ready = [event for event in attempt_events if event.get("eventType") == "TAB3_GLYPH_PREWARM_STATUS" and event.get("state") == "READY"]
    glyph_path_ready = [event for event in attempt_events if event.get("eventType") == "TAB3_GLYPH_PATH_READY"]
    glyph_dissolve = [event for event in attempt_events if event.get("eventType") == "TAB3_GLYPH_ORB_DISSOLVE_SURFACE_PROOF"]
    glyph_name = [event for event in attempt_events if event.get("eventType") == "TAB3_GLYPH_NAME_STABLE_SURFACE_PROOF"]
    require(prewarm_started and prewarm_ready, "production Glyph prewarm did not emit started and ready receipts")
    require(glyph_path_ready and glyph_dissolve and glyph_name, "production Glyph path/dissolve/name render receipts are incomplete")
    prewarm_start_ms = int(prewarm_started[0].get("timestampUptimeMs", 0))
    prewarm_ready_ms = int(prewarm_ready[-1].get("timestampUptimeMs", 0))
    glyph_path_ready_ms = int(glyph_path_ready[-1].get("timestampUptimeMs", 0))
    glyph_dissolve_ms = int(glyph_dissolve[-1].get("timestampUptimeMs", 0))
    glyph_name_ms = int(glyph_name[-1].get("timestampUptimeMs", 0))
    glyph_stage_start_ms = next(row["stageStartTimestampMs"] for row in timeline if row["stageId"] == "ORB_TO_NAME")
    require(prewarm_start_ms > 0 and prewarm_ready_ms >= prewarm_start_ms,
            "Glyph prewarm timestamps are invalid")
    require(prewarm_ready_ms <= int(glyph_stage_start_ms), "Glyph prewarm completed after the dissolve stage began")
    require(glyph_path_ready_ms <= glyph_dissolve_ms <= glyph_name_ms,
            "Glyph path, Orb dissolve and stable-name render receipts are out of order")

    result_handoff = read_json(root / "app-runtime/result_handoff_trace.json")
    events = result_handoff.get("events") or []
    require(result_handoff.get("resultSceneStable") is True, "Result scene did not reach a stable render state")
    require([event.get("substage") for event in events] == HANDOFF, "Result handoff stages are missing, reordered, or duplicated")
    for sequence, event in enumerate(events, 1):
        require(event.get("accepted") is True and event.get("eventSequence") == sequence, "Result handoff event was rejected or duplicated")
        require(event.get("sessionId") == identity["recognitionSessionId"] and event.get("attemptId") == identity["recognitionAttemptId"],
                "Result handoff changed attempt identity")
        require(event.get("glyphPathReady") is True and event.get("glyphRevealRendered") is True,
                "Result handoff did not wait for a prepared and rendered Glyph path")
    timestamps = [int(event.get("timestamp", 0)) for event in events]
    require(all(later > earlier for earlier, later in zip(timestamps, timestamps[1:])),
            "Result handoff event timestamps are not strictly increasing")

    navigation = read_json(root / "app-runtime/result_navigation_trace.json")
    transitions = navigation.get("transitions") or []
    require(navigation.get("status") == "PASS" and [item.get("status") for item in transitions] == NAVIGATION,
            "Result navigation did not finish exactly once in the production order")
    stability = read_json(root / "app-runtime/result_stability_report.json")
    require(stability.get("status") == "PASS" and stability.get("gates", {}).get("animationGeometryReleasedAfterStable") is True,
            "Result stability or post-stable geometry release failed")

    qualification = read_json(root / "app-runtime/qualification_report.json")
    require(qualification.get("sourceCommitSha") == args.build_sha and qualification.get("apkSha256") == apk_sha,
            "runtime qualification report source/APK provenance mismatch")
    checks = qualification.get("checks") or []
    by_id = {row.get("id"): row for row in checks}
    require(len(by_id) == 28, "runtime qualification did not emit T01–T28")
    for check_id, row in by_id.items():
        if check_id not in HOST_ONLY_CHECKS:
            require(row.get("status") == "PASS", f"production qualification {check_id} failed")
    for check_id in HOST_ONLY_CHECKS:
        require(check_id in by_id, f"production qualification is missing {check_id}")

    for name in ("processing_page.png", "result_page.png"):
        path_to_image = root / "production-flow" / name
        require(path_to_image.is_file() and path_to_image.stat().st_size > 1_024, f"real UI screenshot missing: {name}")
        require(path_to_image.read_bytes()[:8] == b"\x89PNG\r\n\x1a\n", f"invalid PNG screenshot: {name}")

    video_path = root / "production-flow/recognition_v21_api28_production_flow.mp4"
    require(video_path.is_file() and video_path.stat().st_size > 1_024, "API28 production screen recording is missing")
    probe = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration:stream=width,height", "-of", "json", str(video_path)],
        check=True, capture_output=True, text=True,
    )
    video = json.loads(probe.stdout)
    duration = float((video.get("format") or {}).get("duration", 0))
    stream = next((row for row in video.get("streams", []) if row.get("width") and row.get("height")), {})
    require(duration >= 6.0, f"screen recording is too short to contain the full animation: {duration:.3f}s")
    require(int(stream.get("width", 0)) >= 320 and int(stream.get("height", 0)) >= 640, "screen recording dimensions are invalid")

    log_path = root / "recognition_runtime_logcat.txt"
    model_times = {}
    for label, start_name, end_name in (
        ("detector", "DETECTOR_START", "DETECTOR_END"),
        ("classifier", "CLASSIFIER_START", "CLASSIFIER_END"),
    ):
        starts = log_events(log_path, start_name, identity)
        ends = log_events(log_path, end_name, identity)
        require(starts and ends, f"runtime logcat is missing actual {label} start/end timestamps")
        start_ms = int(starts[-1].get("uptime_ms", 0))
        end_ms = int(ends[-1].get("uptime_ms", 0))
        duration_ms = int(ends[-1].get("duration_ms", -1))
        require(start_ms > 0 and end_ms >= start_ms and duration_ms == end_ms - start_ms,
                f"actual {label} timing is invalid")
        model_times[label] = {"startedAtUptimeMs": start_ms, "endedAtUptimeMs": end_ms, "durationMs": duration_ms}
    magic_phase_events = [event for event in attempt_events if event.get("eventType") == "MAGICTOUCH_PHASE_TIMING"]
    require(bool(magic_phase_events), "runtime event log is missing measured MagicTouch phases")
    magic_phases = [{
        "stage": event.get("stage"), "event": event.get("event"),
        "durationMs": event.get("durationMs"), "result": event.get("result"),
        "timestampUptimeMs": event.get("timestampUptimeMs"),
    } for event in magic_phase_events]
    result_ready_ms = int(matrix.get("resultStableTimestampMs") or 0)
    first_frame_ms = int(matrix.get("firstFrameCommittedTimestampMs") or 0)
    require(result_ready_ms > first_frame_ms > 0, "Result-ready timestamp does not follow the first presented frame")
    flow_elapsed_ms = flow.get("observedFlowElapsedMs")
    require(type(flow_elapsed_ms) is int and flow_elapsed_ms > 0,
            "production E2E report is missing its measured full-flow elapsed time")
    photo_to_result_ms = result_ready_ms - first_frame_ms
    simulator_samples_ms = [photo_to_result_ms]
    performance = {
        "status": "PASS",
        "schemaVersion": 1,
        "sourceCommitSha": args.build_sha,
        "appApkSha256": apk_sha,
        "runtimeApiLevel": args.expected_api_level,
        "runtimeTarget": "API28_ANDROID_EMULATOR",
        "clockSource": "android.os.SystemClock.uptimeMillis",
        "detector": model_times["detector"],
        "classifier": model_times["classifier"],
        "magicTouch": {
            "totalInferenceMs": magic_event.get("totalInferenceMs"),
            "photoToFishPathMs": magic_event.get("photoToFishPathMs"),
            "maskPostProcessMs": magic_event.get("maskPostProcessMs"),
            "qualityGateMs": magic_event.get("qualityGateMs"),
            "phases": magic_phases,
        },
        "glyph": {
            "prewarmStartedAtUptimeMs": prewarm_start_ms,
            "prewarmReadyAtUptimeMs": prewarm_ready_ms,
            "prewarmDurationMs": prewarm_ready_ms - prewarm_start_ms,
            "pathReadyAtUptimeMs": glyph_path_ready_ms,
            "orbDissolvePresentedAtUptimeMs": glyph_dissolve_ms,
            "stableNamePresentedAtUptimeMs": glyph_name_ms,
            "renderStages": [
                row for row in timeline
                if row.get("stageId") in {"ORB_TO_NAME", "SPECIES_NAME_REVEAL"}
            ],
        },
        "resultReady": {
            "firstFrameAtUptimeMs": first_frame_ms,
            "resultSceneStableAtUptimeMs": result_ready_ms,
            "photoToResultStableMs": photo_to_result_ms,
            "navigationRequestedAtUptimeMs": matrix.get("resultNavigationTimestampMs"),
        },
        "completeRecognitionPerformance": {
            "simulator": {
                "runtimeTarget": "API28_ANDROID_EMULATOR",
                "t0Definition": "firstFrameCommittedTimestampMs",
                "resultDefinition": "resultStableTimestampMs",
                "targetMs": 6_000,
                "sampleCount": len(simulator_samples_ms),
                "sampleMs": simulator_samples_ms,
                "sampleComparison": "AT_OR_BELOW_6000_MS" if photo_to_result_ms <= 6_000 else "ABOVE_6000_MS",
                "targetDeltaMs": photo_to_result_ms - 6_000,
                "percentiles": percentile_summary(simulator_samples_ms),
            },
            "arm64Device": {
                "runtimeTarget": "HUAWEI_CMS_AL20_ANDROID_16",
                "status": "PENDING_DEVICE_VALIDATION",
                "targetMs": 6_000,
                "sampleCount": 0,
                "percentiles": percentile_summary([]),
            },
        },
        "fullUserFlowElapsedMs": flow_elapsed_ms,
        "animationBudgetMs": matrix.get("requiredAnimationBudgetMs"),
        "measuredActiveAnimationMs": active_total,
        "generatedAtUtc": datetime.now(timezone.utc).isoformat(),
        "deviceClassNote": "Simulator measurement; does not represent ARM64 Huawei performance.",
    }
    (root / "performance_timing_report.json").write_text(json.dumps(performance, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    files = []
    for path in sorted(root.rglob("*")):
        if path.is_file() and path.name != "evidence_manifest.json":
            require(path.stat().st_size > 0, f"empty evidence file: {path.relative_to(root)}")
            files.append({
                "path": path.relative_to(root).as_posix(),
                "bytes": path.stat().st_size,
                "sha256": sha256(path),
                "sourceCommitSha": args.build_sha,
                "appApkSha256": apk_sha,
            })
    manifest = {
        "status": "PASS",
        "schemaVersion": 1,
        "sourceCommitSha": args.build_sha,
        "appApkSha256": apk_sha,
        "runtimeDevice": device,
        "generatedAtUtc": datetime.now(timezone.utc).isoformat(),
        "files": files,
        "manifestSelfHash": "OMITTED_TO_AVOID_SELF_REFERENCE",
    }
    (root / "evidence_manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    report = {
        "status": "PASS",
        "schemaVersion": 1,
        "sourceCommitSha": args.build_sha,
        "appApkSha256": apk_sha,
        "appApkBytes": app_apk.stat().st_size,
        "runtimeDevice": device,
        "stageCount": len(timeline),
        "requiredAnimationBudgetMs": matrix.get("requiredAnimationBudgetMs"),
        "measuredActiveStageTimeMs": active_total,
        "recognitionAttemptId": identity["recognitionAttemptId"],
        "magicTouchEngine": "MAGIC_TOUCH_V2",
        "fishPathId": path.get("fishPathId"),
        "resultHandoffEventCount": len(events),
        "resultNavigationTransitions": [item.get("status") for item in transitions],
        "screenRecordingDurationSeconds": round(duration, 3),
        "visualParity": "REVIEW_REQUIRED_FROM_SCREEN_RECORDING_AND_SCREENSHOTS",
        "arm64DevicePerformance": "PENDING_HUAWEI_CMS_AL20_ANDROID_16",
        "generatedAtUtc": datetime.now(timezone.utc).isoformat(),
    }
    (root / "runtime_evidence_verification.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return report


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--evidence-dir", required=True, type=Path)
    parser.add_argument("--app-apk", required=True, type=Path)
    parser.add_argument("--build-sha", required=True)
    parser.add_argument("--expected-api-level", required=True, type=int)
    args = parser.parse_args()
    try:
        verify(args)
    except (OSError, ValueError, KeyError, TypeError, json.JSONDecodeError, subprocess.CalledProcessError, StopIteration) as error:
        print(f"V21_PRODUCTION_EVIDENCE_FAILED: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
