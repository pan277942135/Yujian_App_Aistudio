#!/usr/bin/env bash
set -uo pipefail

if [[ $# -ne 1 || -z "$1" ]]; then
  echo "usage: $0 ANDROID_AAPT2_PATH" >&2
  exit 64
fi

aapt2_path="$1"
gradle_bin="${GRADLE_BIN:-gradle}"
diagnostics_dir="${GITHUB_WORKSPACE:-$(pwd)}/build/diagnostics"
mkdir -p "$diagnostics_dir"
results_file="$diagnostics_dir/unit-module-results.txt"
: > "$results_file"

module_tasks=(
  "recognition-domain|:recognition-domain:test"
  "recognition-runtime|:recognition-runtime:test"
  "application-core|:application-core:testDebugUnitTest"
  "waterlight-renderer|:waterlight-renderer:testDebugUnitTest"
  "recognition-ui|:recognition-ui:testDebugUnitTest"
  "recognition-result-components|:recognition-result-components:testDebugUnitTest"
  "recognition-result-ui|:recognition-result-ui:testDebugUnitTest"
  "magictouch-runtime|:magictouch-runtime:testDebugUnitTest"
  "app|:app:testDebugUnitTest"
)

failed=0
for item in "${module_tasks[@]}"; do
  module="${item%%|*}"
  task="${item#*|}"
  label="unit-${module}"
  echo "=== MODULE_UNIT_TEST_START module=${module} task=${task} ==="

  if bash scripts/ci/with-gradle-memory-diagnostics.sh "$label" \
      "$gradle_bin" \
      "-Pandroid.aapt2FromMavenOverride=${aapt2_path}" \
      "$task" \
      --console=plain --stacktrace --info --profile --no-daemon --max-workers=1; then
    result="PASS"
  else
    result="FAIL"
    failed=1
    log_file="$diagnostics_dir/gradle-${label}.log"
    echo "=== MODULE_UNIT_TEST_FAILURE module=${module} log_tail_begin ===" >&2
    if [[ -s "$log_file" ]]; then
      tail -n 100 "$log_file" >&2
    else
      echo "Gradle diagnostics log is missing: $log_file" >&2
    fi
    echo "=== MODULE_UNIT_TEST_FAILURE module=${module} log_tail_end ===" >&2
    if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
      {
        printf '\n### Failed module: `%s`\n\n' "$module"
        printf 'Task: `%s`\n\n' "$task"
        printf 'Gradle log: `build/diagnostics/gradle-%s.log`\n\n' "$label"
        if [[ -s "$log_file" ]]; then
          printf '```text\n'
          tail -n 100 "$log_file"
          printf '\n```\n'
        fi
      } >> "$GITHUB_STEP_SUMMARY"
    fi
    if [[ -n "${GITHUB_ACTIONS:-}" && -s "$log_file" ]]; then
      python3 - "$module" "$log_file" <<'PY'
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

module, filename = sys.argv[1:]
lines = Path(filename).read_text(encoding="utf-8", errors="replace").splitlines()
signal = re.compile(
    r"(?i)(unresolved reference|compilation error|error:|what went wrong|build failed|"
    r"execution failed|caused by:|there were failing tests|no tests found|assertionerror|"
    r"failed tests|tests? failed|expected:.*but was:|> task .* failed|failure:)"
)
selected = set()
for index, line in enumerate(lines):
    if signal.search(line):
        selected.update(range(max(0, index - 1), min(len(lines), index + 3)))
excerpt = [f"LOG_LINES={len(lines)} MODULE={module}"]
excerpt.extend(lines[index] for index in sorted(selected))
result_root = Path(module) / "build" / "test-results"
if result_root.is_dir():
    for report in sorted(result_root.rglob("*.xml")):
        try:
            root = ET.parse(report).getroot()
        except ET.ParseError:
            continue
        for case in root.iter("testcase"):
            failures = [item for item in case if item.tag in {"failure", "error"}]
            for failure in failures:
                excerpt.append(
                    f"TEST_FAILURE {case.attrib.get('classname', 'unknown')}#{case.attrib.get('name', 'unknown')} "
                    f"{failure.attrib.get('message', '')}: {(failure.text or '').strip()[:2000]}"
                )
if len(excerpt) == 1:
    excerpt.extend(lines[-80:])
message = "\n".join(excerpt)[:24000]
message = message.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
print(f"::error file=.github/workflows/android.yml,line=468,title=Gradle unit test failure ({module})::{message}")
PY
    fi
  fi

  printf '%s|%s|%s\n' "$module" "$task" "$result" | tee -a "$results_file"
  echo "=== MODULE_UNIT_TEST_END module=${module} result=${result} ==="
done

if (( failed != 0 )); then
  echo "One or more source module unit-test tasks failed; see $results_file" >&2
  exit 1
fi

echo "All source module unit-test tasks passed; see $results_file"
