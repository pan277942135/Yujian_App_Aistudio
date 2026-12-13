#!/usr/bin/env bash

set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUNTIME_DIR="$SCRIPT_DIR/android_runtime"

usage() {
  cat >&2 <<'USAGE'
Usage:
  bash scripts/run_android_runtime_gate.sh \
    --gate recognition-frozen|data-sanitization|empty-home-v2|normal-home-v1|gemini-home-v2|login-v2|fish-guide-v1|runtime-parity|camera-runtime-v1|camera-runtime-smoke \
    --app-apk path/to/app-debug.apk \
    --test-apk path/to/app-debug-androidTest.apk \
    --evidence-dir evidence/runtime/<gate> \
    [--api-level 28] [--build-sha SHA]
USAGE
}

GATE=""
APP_APK=""
TEST_APK=""
EVIDENCE_DIR=""
API_LEVEL="${API_LEVEL:-unknown}"
BUILD_SHA="${BUILD_SHA:-${GITHUB_SHA:-unknown}}"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --gate) GATE="${2:-}"; shift 2 ;;
    --app-apk) APP_APK="${2:-}"; shift 2 ;;
    --test-apk) TEST_APK="${2:-}"; shift 2 ;;
    --evidence-dir) EVIDENCE_DIR="${2:-}"; shift 2 ;;
    --api-level) API_LEVEL="${2:-}"; shift 2 ;;
    --build-sha) BUILD_SHA="${2:-}"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) printf 'Unknown argument: %s\n' "$1" >&2; usage; exit 20 ;;
  esac
done

if [[ -z "$GATE" || -z "$APP_APK" || -z "$TEST_APK" || -z "$EVIDENCE_DIR" ]]; then
  usage
  exit 20
fi

export EVIDENCE_DIR API_LEVEL BUILD_SHA
source "$RUNTIME_DIR/common.sh"
source "$RUNTIME_DIR/result.sh"
source "$RUNTIME_DIR/preflight.sh"
source "$RUNTIME_DIR/install_apks.sh"
source "$RUNTIME_DIR/run_instrumentation.sh"
source "$RUNTIME_DIR/diagnostics.sh"

YUJIAN_GATE="$GATE"
YUJIAN_APP_APK="$APP_APK"
YUJIAN_TEST_APK="$TEST_APK"
YUJIAN_PREFLIGHT_STATUS="NOT_RUN"
YUJIAN_INSTALL_STATUS="NOT_RUN"
YUJIAN_INSTRUMENTATION_STATUS="NOT_RUN"
YUJIAN_EVIDENCE_STATUS="NOT_RUN"
YUJIAN_CLASSIFICATION="BLOCKED_INFRA"

mkdir -p "$YUJIAN_EVIDENCE_DIR" "$YUJIAN_INFRA_DIR"

case "$GATE" in
  recognition-frozen)
    source "$RUNTIME_DIR/gates/recognition_frozen.sh"
    ;;
  data-sanitization)
    source "$RUNTIME_DIR/gates/data_sanitization.sh"
    ;;
  empty-home-v2)
    source "$RUNTIME_DIR/gates/empty_home_v2.sh"
    ;;
  normal-home-v1)
    source "$RUNTIME_DIR/gates/normal_home_v1.sh"
    ;;
  gemini-home-v2)
    source "$RUNTIME_DIR/gates/gemini_home_v2.sh"
    ;;
  login-v2)
    source "$RUNTIME_DIR/gates/login_v2.sh"
    ;;
  fish-guide-v1)
    source "$RUNTIME_DIR/gates/fish_guide_v1.sh"
    ;;
  runtime-parity)
    source "$RUNTIME_DIR/gates/runtime_parity.sh"
    ;;
  camera-runtime-v1)
    source "$RUNTIME_DIR/gates/camera_runtime_v1.sh"
    ;;
  camera-runtime-smoke)
    source "$RUNTIME_DIR/gates/camera_runtime_smoke.sh"
    ;;
  *)
    runtime_set_failure "CONFIG" "UNKNOWN_GATE"
    YUJIAN_CLASSIFICATION="FAIL_ARTIFACT"
    android_runtime_write_result
    exit 20
    ;;
esac

finish_gate() {
  local exit_code="$1"
  local classification="$2"
  YUJIAN_CLASSIFICATION="$classification"
  if (( exit_code != EXIT_PASS )); then
    android_runtime_collect_diagnostics
  fi
  android_runtime_write_result
  if [[ "$YUJIAN_GATE" == "recognition-frozen" ]]; then
    mkdir -p "$YUJIAN_EVIDENCE_DIR/recognition_v1_2"
    cp "$YUJIAN_RESULT_PATH" \
      "$YUJIAN_EVIDENCE_DIR/recognition_v1_2/runtime_gate_result_v1_2.json"
  fi
  if [[ "$YUJIAN_GATE" == "camera-runtime-v1" ]]; then
    mkdir -p "$YUJIAN_EVIDENCE_DIR/camera_runtime_v1"
    cp "$YUJIAN_RESULT_PATH" \
      "$YUJIAN_EVIDENCE_DIR/camera_runtime_v1/runtime_gate_result.json"
  fi
  return "$exit_code"
}

test_classes="$(gate_test_classes)"
if [[ -z "$test_classes" ]]; then
  runtime_set_failure "CONFIG" "TEST_CLASS_LIST_EMPTY"
  finish_gate "$EXIT_FAIL_ARTIFACT" "FAIL_ARTIFACT"
  final_rc=$?
  exit "$final_rc"
fi

android_runtime_preflight
preflight_rc=$?
if (( preflight_rc != EXIT_PASS )); then
  YUJIAN_PREFLIGHT_STATUS="FAIL"
  finish_gate "$EXIT_BLOCKED_INFRA" "BLOCKED_INFRA"
  final_rc=$?
  exit "$final_rc"
fi
YUJIAN_PREFLIGHT_STATUS="PASS"

install_started_epoch="$(date +%s)"
android_runtime_install_apks "$APP_APK" "$TEST_APK"
install_rc=$?
install_elapsed_seconds="$(( $(date +%s) - install_started_epoch ))"
mkdir -p "$YUJIAN_EVIDENCE_DIR/infra"
printf 'apk_install_seconds=%s\n' "$install_elapsed_seconds" | tee -a "$YUJIAN_EVIDENCE_DIR/infra/runtime_timings.log"
if (( install_rc != EXIT_PASS )); then
  YUJIAN_INSTALL_STATUS="FAIL"
  if (( install_rc == EXIT_FAIL_ARTIFACT )); then
    finish_gate "$EXIT_FAIL_ARTIFACT" "FAIL_ARTIFACT"
  else
    finish_gate "$EXIT_BLOCKED_INFRA" "BLOCKED_INFRA"
  fi
  final_rc=$?
  exit "$final_rc"
fi
YUJIAN_INSTALL_STATUS="PASS"

if declare -F gate_before_instrumentation >/dev/null 2>&1; then
  gate_before_instrumentation
  before_instrumentation_rc=$?
  if (( before_instrumentation_rc != EXIT_PASS )) && [[ "$GATE" == "camera-runtime-v1" ]]; then
    YUJIAN_INSTRUMENTATION_STATUS="FAIL"
    finish_gate "$EXIT_BLOCKED_INFRA" "BLOCKED_INFRA"
    final_rc=$?
    exit "$final_rc"
  fi
fi

android_runtime_run_instrumentation "$test_classes"
instrumentation_rc=$?

# Some gates have one expensive, real-time evidence class. Run it as a second
# instrumentation invocation so the required product suite and the measured
# capture each receive their own bounded timeout. The same installed APK pair,
# API-level device, gate classification, and final evidence collection apply.
if (( instrumentation_rc == EXIT_PASS )) && declare -F gate_additional_test_classes >/dev/null 2>&1; then
  if declare -F gate_before_additional_instrumentation >/dev/null 2>&1; then
    gate_before_additional_instrumentation
    before_additional_rc=$?
    if (( before_additional_rc != EXIT_PASS )); then
      instrumentation_rc="$before_additional_rc"
    fi
  fi
  if (( instrumentation_rc == EXIT_PASS )); then
    additional_test_classes="$(gate_additional_test_classes)"
    if [[ -n "$additional_test_classes" ]]; then
      additional_timeout=""
      if declare -F gate_additional_test_timeout_seconds >/dev/null 2>&1; then
        additional_timeout="$(gate_additional_test_timeout_seconds)"
      fi
      additional_test_arguments=""
      if declare -F gate_additional_test_arguments >/dev/null 2>&1; then
        additional_test_arguments="$(gate_additional_test_arguments)"
      fi
      android_runtime_run_instrumentation "$additional_test_classes" "1" "$additional_timeout" "$additional_test_arguments"
      instrumentation_rc=$?
    fi
  fi
fi

if declare -F gate_after_instrumentation >/dev/null 2>&1; then
  gate_after_instrumentation || true
fi

if (( instrumentation_rc != EXIT_PASS )); then
  YUJIAN_INSTRUMENTATION_STATUS="FAIL"
  if (( instrumentation_rc == EXIT_BLOCKED_INFRA )); then
    finish_gate "$EXIT_BLOCKED_INFRA" "BLOCKED_INFRA"
  elif declare -F gate_instrumentation_failure_classification >/dev/null 2>&1; then
    gate_instrumentation_failure_classification
    failure_classification_rc=$?
    if (( failure_classification_rc == EXIT_BLOCKED_INFRA )); then
      finish_gate "$EXIT_BLOCKED_INFRA" "BLOCKED_INFRA"
    else
      finish_gate "$EXIT_FAIL_TEST" "FAIL_TEST"
    fi
  else
    finish_gate "$EXIT_FAIL_TEST" "FAIL_TEST"
  fi
  final_rc=$?
  exit "$final_rc"
fi
YUJIAN_INSTRUMENTATION_STATUS="PASS"

gate_collect_evidence
evidence_rc=$?
if (( evidence_rc != EXIT_PASS )); then
  YUJIAN_EVIDENCE_STATUS="FAIL"
  if (( evidence_rc == EXIT_BLOCKED_INFRA )); then
    finish_gate "$EXIT_BLOCKED_INFRA" "BLOCKED_INFRA"
  else
    finish_gate "$EXIT_FAIL_EVIDENCE" "FAIL_EVIDENCE"
  fi
  final_rc=$?
  exit "$final_rc"
fi
YUJIAN_EVIDENCE_STATUS="PASS"

finish_gate "$EXIT_PASS" "PASS"
final_rc=$?
exit "$final_rc"
