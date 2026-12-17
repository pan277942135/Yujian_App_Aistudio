#!/usr/bin/env bash
set -uo pipefail

if (( $# != 1 )); then
  printf 'usage: %s EVIDENCE_OUTPUT_DIR\n' "$0" >&2
  exit 2
fi

readonly output_root="$1"
readonly sdk_root="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
readonly adb_bin="$sdk_root/platform-tools/adb"
readonly aapt2="$sdk_root/build-tools/35.0.0/aapt2"
if [[ -z "$sdk_root" || ! -x "$adb_bin" || ! -x "$aapt2" ]]; then
  echo 'RECOGNITION_MODULE_TESTS_BLOCKED_ANDROID_SDK_UNAVAILABLE' >&2
  exit 2
fi

serial="${ANDROID_SERIAL:-}"
if [[ -z "$serial" ]]; then
  serial="$("$adb_bin" devices | awk 'NR > 1 && $2 == "device" {print $1; exit}')"
fi
if [[ -z "$serial" ]]; then
  echo 'RECOGNITION_MODULE_TESTS_BLOCKED_DEVICE_UNAVAILABLE' >&2
  exit 2
fi
export ANDROID_SERIAL="$serial"

overall_rc=0

run_module() {
  local module="$1"
  local classes="$2"
  local module_dir="$output_root/$module"
  local log="$module_dir/gradle-connected-debug-android-test.log"
  local report_root="$module/build/outputs/androidTest-results/connected"
  local gradle_rc=0
  mkdir -p "$module_dir"
  printf 'source_sha=%s\nmodule=%s\nclasses=%s\napi_device=%s\n' \
    "${YUJIAN_SOURCE_SHA:-unknown}" "$module" "$classes" "$serial" \
    > "$module_dir/module-test-provenance.txt"

  gradle \
    "-Pandroid.aapt2FromMavenOverride=$aapt2" \
    "-Pandroid.testInstrumentationRunnerArguments.class=$classes" \
    ":$module:connectedDebugAndroidTest" \
    --console=plain --stacktrace --info --no-daemon --max-workers=1 \
    2>&1 | tee "$log"
  gradle_rc="${PIPESTATUS[0]}"

  if (( gradle_rc != 0 )); then
    printf 'MODULE_GRADLE_STATUS=FAIL exit=%s module=%s\n' "$gradle_rc" "$module" \
      | tee "$module_dir/module-test-status.txt" >&2
    overall_rc=1
  fi

  python3 - "$module" "$report_root" "$module_dir" "$classes" "$gradle_rc" <<'PY'
import json
import shutil
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

module, root_text, output_text, classes_text, gradle_rc_text = sys.argv[1:]
report_root = Path(root_text)
output = Path(output_text)
expected = [item for item in classes_text.split(",") if item]
gradle_rc = int(gradle_rc_text)
matched = []
for report in sorted(report_root.rglob("*.xml")) if report_root.exists() else []:
    try:
        root = ET.parse(report).getroot()
    except ET.ParseError:
        continue
    for case in root.iter("testcase"):
        if case.attrib.get("classname") in expected:
            matched.append((report, case))

found = {case.attrib.get("classname") for _, case in matched}
missing = [name for name in expected if name not in found]
failures = [case.attrib for _, case in matched if case.find("failure") is not None or case.find("error") is not None]
skipped = [case.attrib for _, case in matched if case.find("skipped") is not None]
status = "PASS" if gradle_rc == 0 and not missing and not failures and not skipped and matched else "FAIL"
report = {
    "schema": "yujian-recognition-module-test-results/1.0",
    "module": module,
    "expected_classes": expected,
    "source_xml": [str(path) for path, _ in matched],
    "matched_test_case_count": len(matched),
    "missing_classes": missing,
    "failure_cases": failures,
    "skipped_cases": skipped,
    "gradle_exit_code": gradle_rc,
    "status": status,
}
(output / "test-results.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
reports_dir = output / "reports"
reports_dir.mkdir(parents=True, exist_ok=True)
for path, _ in matched:
    target = reports_dir / path.name
    if not target.exists():
        shutil.copy2(path, target)
print(f"OWNING_MODULE_TEST_RESULT module={module} status={status} cases={len(matched)} missing={len(missing)} failures={len(failures)} skipped={len(skipped)}")
if status != "PASS":
    raise SystemExit(1)
PY
  parser_rc=$?
  if (( parser_rc != 0 )); then
    overall_rc=1
  fi
  return 0
}

run_module recognition-ui \
  'com.yujian.ai.RecognitionOpticalSegmentRuntimeTest,com.yujian.ai.RecognitionFishContourRuntimeTest,com.yujian.ai.ui.recognition.MultiContourRevealTest,com.yujian.ai.ui.recognition.SpeciesNameRevealTest'
run_module application-core 'com.yujian.ai.catches.GuestCatchRepositoryRuntimeTest'

exit "$overall_rc"
