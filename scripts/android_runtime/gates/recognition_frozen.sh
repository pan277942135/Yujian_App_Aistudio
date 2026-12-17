#!/usr/bin/env bash

# The frozen Recognition gate includes deterministic visual fixtures and an
# API28 run through the current MagicTouch production pipeline.
gate_instrumentation_timeout_seconds() {
  printf '%s\n' '600'
}

gate_test_classes() {
  printf '%s\n' 'com.yujian.ai.ui.identify.RecognitionFirstCaptureGuideRuntimeTest,com.yujian.ai.RecognitionFrozenFlowEmulatorTest,com.yujian.ai.RecognitionOpticalSegmentRuntimeTest,com.yujian.ai.RecognitionFishContourRuntimeTest,com.yujian.ai.RecognitionImageStoreTest,com.yujian.ai.catches.GuestCatchRepositoryRuntimeTest,com.yujian.ai.FishDetectionQualityGateTest,com.yujian.ai.PipelineTraceTest,com.yujian.ai.DetectorOrientationRetryRuntimeTest,com.yujian.ai.ai.subject.MaskGeometryMetadataTest,com.yujian.ai.media.RecognitionExifOrientationTest,com.yujian.ai.ui.recognition.MultiContourRevealTest,com.yujian.ai.ui.recognition.SpeciesNameRevealTest,com.yujian.ai.DetectorGoldenParityTest'
}

gate_additional_test_classes() {
  printf '%s\n' 'com.yujian.ai.RecognitionOpticalFidelityRuntimeTest,com.yujian.ai.RecognitionResultHandoffGuardrailRuntimeTest'
}

gate_additional_test_timeout_seconds() {
  printf '%s\n' '600'
}

# ADB can disappear after installation during production model inference.
# Preserve that as an infrastructure blocker.
gate_instrumentation_failure_classification() {
  local state
  state="$("${YUJIAN_ADB_BIN}" get-state 2>/dev/null || true)"
  if [[ "$state" != "device" ]]; then
    runtime_set_failure "ADB" "DEVICE_LOST_DURING_RECOGNITION_INSTRUMENTATION"
    return "$EXIT_BLOCKED_INFRA"
  fi
  return "$EXIT_FAIL_TEST"
}
# Record the production flow separately so the recording does not perturb the
# deterministic visual fixture suite.
YUJIAN_RECOGNITION_DEVICE_RECORDING="/sdcard/recognition_processing_runtime_host.mp4"

gate_before_instrumentation() {
  if [[ "${YUJIAN_CAPTURE_RECOGNITION_VIDEO:-1}" != "1" ]]; then
    printf 'PRETEST_STATUS=SKIPPED_RECORDING_DISABLED\n' > "$YUJIAN_EVIDENCE_DIR/recognition_v21_pretest_status.txt"
    return 0
  fi
  "${YUJIAN_ADB_BIN}" shell "rm -f '${YUJIAN_RECOGNITION_DEVICE_RECORDING}'" >/dev/null 2>&1 || true
  "${YUJIAN_ADB_BIN}" shell 'cut -d" " -f1 /proc/uptime' 2>/dev/null | tr -d '\r' \
    > "$YUJIAN_EVIDENCE_DIR/recording_start_uptime_seconds.txt" || true
  "${YUJIAN_ADB_BIN}" shell \
    "screenrecord --bit-rate 4000000 --time-limit 180 '${YUJIAN_RECOGNITION_DEVICE_RECORDING}' >/dev/null 2>&1 &" \
    >/dev/null 2>&1 || true
  sleep 0.5

  local pretest_log="$YUJIAN_EVIDENCE_DIR/recognition_v21_production_pretest.log"
  local pretest_status="$YUJIAN_EVIDENCE_DIR/recognition_v21_pretest_status.txt"
  local pretest_rc=0
  timeout 300s "${YUJIAN_ADB_BIN}" shell am instrument -w -r \
    -e class com.yujian.ai.RecognitionResultHandoffProductionNavigationTest#api28EmulatorHomePickerAutoRecognitionCompletesResultHandoff \
    "$YUJIAN_INSTRUMENTATION_TARGET" > "$pretest_log" 2>&1 || pretest_rc=$?

  local pids pid
  pids="$("${YUJIAN_ADB_BIN}" shell "pidof screenrecord 2>/dev/null || true" 2>/dev/null | tr -d '\r')"
  for pid in $pids; do "${YUJIAN_ADB_BIN}" shell kill -2 "$pid" >/dev/null 2>&1 || true; done
  local recording_bytes=0 attempt
  for attempt in $(seq 1 24); do
    recording_bytes="$("${YUJIAN_ADB_BIN}" shell \
      "wc -c < '${YUJIAN_RECOGNITION_DEVICE_RECORDING}' 2>/dev/null || echo 0" \
      2>/dev/null | tr -d '\r' | tail -n 1)"
    if [[ "$recording_bytes" =~ ^[0-9]+$ ]] && (( recording_bytes > 1024 )); then break; fi
    sleep 0.25
  done
  if (( pretest_rc == 0 )) && ! grep -Eiq 'FAILURES!!!|INSTRUMENTATION_FAILED|Assertion(Error|FailedError)|Process (crashed|has died)' "$pretest_log" && \
    grep -Eq 'INSTRUMENTATION_CODE:[[:space:]]*0|OK \([0-9]+ test' "$pretest_log"; then
    printf 'PRETEST_STATUS=PASS\nRECORDING_BYTES=%s\n' "$recording_bytes" > "$pretest_status"
  else
    printf 'PRETEST_STATUS=FAIL\nPRETEST_EXIT_CODE=%s\nRECORDING_BYTES=%s\n' "$pretest_rc" "$recording_bytes" > "$pretest_status"
    runtime_set_failure "INSTRUMENTATION" "V21_MAGIC_TOUCH_PRODUCTION_FLOW_FAILED"
  fi
}

gate_after_instrumentation() {
  if [[ "${YUJIAN_CAPTURE_RECOGNITION_VIDEO:-1}" != "1" ]]; then
    return 0
  fi
  local pids pid
  pids="$("${YUJIAN_ADB_BIN}" shell "pidof screenrecord 2>/dev/null || true" 2>/dev/null | tr -d '\r')"
  for pid in $pids; do
    "${YUJIAN_ADB_BIN}" shell kill -2 "$pid" >/dev/null 2>&1 || true
  done

  # SIGINT lets screenrecord finalize MP4 metadata. Wait for a non-trivial,
  # stable file before evidence collection pulls it to the host.
  local previous=0 stable=0 size=0 attempt
  for attempt in $(seq 1 24); do
    size="$("${YUJIAN_ADB_BIN}" shell \
      "wc -c < '${YUJIAN_RECOGNITION_DEVICE_RECORDING}' 2>/dev/null || echo 0" \
      2>/dev/null | tr -d '\r' | tail -n 1)"
    if [[ "$size" =~ ^[0-9]+$ ]] && (( size > 1024 )); then
      if [[ "$size" == "$previous" ]]; then
        stable=$((stable + 1))
        if (( stable >= 2 )); then
          break
        fi
      else
        stable=0
      fi
      previous="$size"
    fi
    sleep 0.25
  done
  return 0
}

gate_collect_evidence() {
  local output_dir="$YUJIAN_EVIDENCE_DIR/recognition_v21"
  local app_runtime_dir="$output_dir/app-runtime"
  local flow_dir="$output_dir/production-flow"
  local test_runtime_dir="$output_dir/test-runtime"
  mkdir -p "$app_runtime_dir" "$flow_dir" "$test_runtime_dir"

  if ! grep -Fxq 'PRETEST_STATUS=PASS' "$YUJIAN_EVIDENCE_DIR/recognition_v21_pretest_status.txt" 2>/dev/null; then
    local pretest_failure
    pretest_failure="$(android_runtime_instrumentation_failure_summary \
      "$YUJIAN_EVIDENCE_DIR/recognition_v21_production_pretest.log")"
    runtime_set_failure "EVIDENCE" \
      "V21_MAGIC_TOUCH_PRODUCTION_FLOW_NOT_QUALIFIED${pretest_failure:+:$pretest_failure}"
    return "$EXIT_FAIL_EVIDENCE"
  fi

  local name
  for name in runtime_provenance.json model_release_contract.json runtime_matrix.json \
    path_identity_trace.json return_event_trace.json result_handoff_trace.json \
    result_navigation_trace.json result_stability_report.json stage_timeline.json \
    qualification_report.json; do
    if ! "$YUJIAN_ADB_BIN" exec-out run-as "$YUJIAN_APP_PACKAGE" cat \
      "cache/recognition-runtime-result-handoff/$name" > "$app_runtime_dir/$name" 2>/dev/null ||
      [[ ! -s "$app_runtime_dir/$name" ]]; then
      printf 'MISSING_EVIDENCE=%s\n' "$app_runtime_dir/$name" >> "$YUJIAN_EVIDENCE_DIR/evidence_missing.log"
      runtime_set_failure "EVIDENCE" "V21_APP_RUNTIME_EVIDENCE_MISSING:$name"
      return "$EXIT_FAIL_EVIDENCE"
    fi
  done

  for name in production_e2e_test_report.json processing_page.png result_page.png; do
    if ! "$YUJIAN_ADB_BIN" exec-out run-as "$YUJIAN_APP_PACKAGE" cat \
      "cache/recognition-result-handoff/$name" > "$flow_dir/$name" 2>/dev/null ||
      [[ ! -s "$flow_dir/$name" ]]; then
      printf 'MISSING_EVIDENCE=%s\n' "$flow_dir/$name" >> "$YUJIAN_EVIDENCE_DIR/evidence_missing.log"
      runtime_set_failure "EVIDENCE" "V21_PRODUCTION_FLOW_EVIDENCE_MISSING:$name"
      return "$EXIT_FAIL_EVIDENCE"
    fi
  done
  for name in stage_timing.json events.jsonl recognition_events_before_activity_close.jsonl production_attempt_events.jsonl; do
    "$YUJIAN_ADB_BIN" exec-out run-as "$YUJIAN_APP_PACKAGE" cat \
      "cache/recognition-result-handoff/runtime_trace/$name" > "$test_runtime_dir/$name" 2>/dev/null || true
    [[ -s "$test_runtime_dir/$name" ]] || rm -f "$test_runtime_dir/$name"
  done

  if ! "$YUJIAN_ADB_BIN" exec-out run-as "$YUJIAN_TEST_PACKAGE" cat \
    cache/recognition-result-handoff/guardrail_test_report.json \
    > "$flow_dir/guardrail_test_report.json" 2>/dev/null ||
    [[ ! -s "$flow_dir/guardrail_test_report.json" ]]; then
    runtime_set_failure "EVIDENCE" "V21_GUARDRAIL_EVIDENCE_MISSING"
    return "$EXIT_FAIL_EVIDENCE"
  fi

  if [[ "${YUJIAN_CAPTURE_RECOGNITION_VIDEO:-1}" == "1" ]]; then
    "$YUJIAN_ADB_BIN" pull "$YUJIAN_RECOGNITION_DEVICE_RECORDING" \
      "$flow_dir/recognition_v21_api28_production_flow.mp4" >/dev/null 2>&1 || true
  fi
  if [[ ! -s "$flow_dir/recognition_v21_api28_production_flow.mp4" ]]; then
    runtime_set_failure "EVIDENCE" "V21_API28_PRODUCTION_RECORDING_MISSING"
    return "$EXIT_FAIL_EVIDENCE"
  fi

  cp "$YUJIAN_EVIDENCE_DIR/recognition_v21_pretest_status.txt" "$flow_dir/"
  cp "$YUJIAN_EVIDENCE_DIR/recognition_v21_production_pretest.log" "$flow_dir/" 2>/dev/null || true
  cp "$YUJIAN_EVIDENCE_DIR/recording_start_uptime_seconds.txt" "$flow_dir/" 2>/dev/null || true
  cp "$YUJIAN_EVIDENCE_DIR/instrumentation.log" "$output_dir/" 2>/dev/null || true
  "$YUJIAN_ADB_BIN" logcat -d -v threadtime -s \
    RecognitionProcessingScene:I RecognitionResultHandoff:I RecognitionResultEvidence:I \
    RecognitionRevealHandoff:I MainActivity:I > "$output_dir/recognition_runtime_logcat.txt" 2>&1 || true

  local model_trace_log="$output_dir/apk_model_trace_failure.log"
  if ! python3 "$YUJIAN_REPO_ROOT/scripts/export_apk_model_trace.py" \
    --apk "$YUJIAN_APP_APK" --output-dir "$output_dir/apk-model" --build-sha "$YUJIAN_BUILD_SHA" \
    > "$model_trace_log" 2>&1; then
    cat "$model_trace_log" >&2
    local model_trace_error
    model_trace_error="$(grep -m 1 'APK_MODEL_TRACE_FAILED:' "$model_trace_log" | cut -c 1-240 || true)"
    runtime_set_failure "EVIDENCE" "V21_APK_MODEL_TRACE_FAILED${model_trace_error:+:$model_trace_error}"
    return "$EXIT_FAIL_EVIDENCE"
  fi
  rm -f "$model_trace_log"
  local runtime_evidence_log="$output_dir/v21_production_evidence_failure.log"
  local runtime_evidence_stdout="$output_dir/runtime_evidence_verification.log"
  if ! python3 "$YUJIAN_REPO_ROOT/scripts/android_runtime/verify_v21_production_runtime_evidence.py" \
    --evidence-dir "$output_dir" --app-apk "$YUJIAN_APP_APK" \
    --build-sha "$YUJIAN_BUILD_SHA" --expected-api-level "$YUJIAN_API_LEVEL" \
    > "$runtime_evidence_stdout" 2> "$runtime_evidence_log"; then
    cat "$runtime_evidence_log" >&2
    local runtime_evidence_error
    runtime_evidence_error="$(grep -m 1 'V21_PRODUCTION_EVIDENCE_FAILED:' "$runtime_evidence_log" | cut -c 1-240 || true)"
    runtime_set_failure "EVIDENCE" "V21_PRODUCTION_EVIDENCE_CONTRACT_FAILED${runtime_evidence_error:+:$runtime_evidence_error}"
    return "$EXIT_FAIL_EVIDENCE"
  fi
  rm -f "$runtime_evidence_log"
  rm -f "$runtime_evidence_stdout"
  return "$EXIT_PASS"
}
