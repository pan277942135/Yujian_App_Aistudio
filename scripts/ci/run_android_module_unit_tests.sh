#!/usr/bin/env bash
# Runs every source module's JVM unit tests in ONE Gradle invocation.
#
# Historically each module got its own `gradle --no-daemon --info --profile` call,
# which paid nine cold daemon starts, nine configuration phases and nine dependency
# resolutions for the same 967 tests. This script keeps the exact same task set and
# the exact same assertions, but pays that cost once and reports per-module results
# from the JUnit XML that Gradle already writes.
set -uo pipefail

if [[ $# -ne 1 || -z "$1" ]]; then
  echo "usage: $0 ANDROID_AAPT2_PATH" >&2
  exit 64
fi

aapt2_path="$1"
gradle_bin="${GRADLE_BIN:-gradle}"
max_workers="${UNIT_TEST_MAX_WORKERS:-2}"
diagnostics_dir="${GITHUB_WORKSPACE:-$(pwd)}/build/diagnostics"
mkdir -p "$diagnostics_dir"
results_file="$diagnostics_dir/unit-module-results.txt"
log_file="$diagnostics_dir/gradle-unit-all.log"
: > "$results_file"

# module|gradle task. Every module that owns JVM unit tests must stay listed.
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

gradle_tasks=()
for item in "${module_tasks[@]}"; do
  gradle_tasks+=("${item#*|}")
done

echo "=== MODULE_UNIT_TEST_START modules=${#module_tasks[@]} invocation=single workers=${max_workers} ==="
printf 'gradle tasks: %s\n' "${gradle_tasks[*]}"

started_at="$(date -u +%s)"
bash scripts/ci/with-gradle-memory-diagnostics.sh unit-all \
  "$gradle_bin" \
  "-Pandroid.aapt2FromMavenOverride=${aapt2_path}" \
  "${gradle_tasks[@]}" \
  --console=plain --stacktrace --continue --max-workers="$max_workers"
gradle_status=$?
finished_at="$(date -u +%s)"
echo "=== MODULE_UNIT_TEST_GRADLE_END status=${gradle_status} elapsed_s=$((finished_at - started_at)) ==="

# The wrapper tees Gradle output to build/diagnostics/gradle-unit-all.log; fall back to the
# failure tail when the wrapper could not write it (for example, unwritable diagnostics dir).
if [[ ! -s "$log_file" ]]; then
  log_file=""
fi

summary_rows=()
failed=0
missing=0
total_tests=0
total_failures=0
total_skipped=0

for item in "${module_tasks[@]}"; do
  module="${item%%|*}"
  task="${item#*|}"
  read -r result tests failures errors skipped <<<"$(python3 - "$module" <<'PY'
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

module = sys.argv[1]
root = Path(module) / "build" / "test-results"
tests = failures = errors = skipped = 0
found = 0
if root.is_dir():
    for report in sorted(root.rglob("TEST-*.xml")):
        try:
            suite = ET.parse(report).getroot()
        except ET.ParseError:
            continue
        found += 1
        tests += int(suite.attrib.get("tests", 0) or 0)
        failures += int(suite.attrib.get("failures", 0) or 0)
        errors += int(suite.attrib.get("errors", 0) or 0)
        skipped += int(suite.attrib.get("skipped", 0) or 0)
if not found:
    print("NO_XML 0 0 0 0")
elif failures or errors:
    print(f"FAIL {tests} {failures} {errors} {skipped}")
else:
    print(f"PASS {tests} {failures} {errors} {skipped}")
PY
)"

  case "$result" in
    PASS)
      total_tests=$((total_tests + tests))
      total_skipped=$((total_skipped + skipped))
      ;;
    FAIL)
      total_tests=$((total_tests + tests))
      total_failures=$((total_failures + failures + errors))
      total_skipped=$((total_skipped + skipped))
      failed=1
      ;;
    NO_XML)
      # A module with no test sources legitimately produces no JUnit XML. Anything else
      # (task never reached, compilation aborted) must fail closed.
      if [[ -n "$log_file" ]] && grep -qE "^> Task ${task} (NO-SOURCE|UP-TO-DATE|SKIPPED)$" "$log_file"; then
        result="PASS_NO_SOURCE"
        tests=0
      else
        result="FAIL_NO_RESULT"
        missing=1
      fi
      ;;
  esac

  printf '%s|%s|%s|tests=%s failures=%s skipped=%s\n' \
    "$module" "$task" "$result" "$tests" "${failures:-0}" "${skipped:-0}" | tee -a "$results_file"
  summary_rows+=("| \`$module\` | $result | $tests | ${failures:-0} | ${skipped:-0} |")
done

echo "MODULE_UNIT_TEST_TOTALS tests=${total_tests} failures=${total_failures} skipped=${total_skipped}"

if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
  {
    printf '\n### Source module JVM unit tests\n\n'
    printf 'Single Gradle invocation over %s modules, `--max-workers=%s`, wall time %ss.\n\n' \
      "${#module_tasks[@]}" "$max_workers" "$((finished_at - started_at))"
    printf '| Module | Result | Tests | Failures | Skipped |\n| --- | --- | --- | --- | --- |\n'
    printf '%s\n' "${summary_rows[@]}"
    printf '\n**Totals:** %s tests, %s failures, %s skipped (gradle status %s).\n' \
      "$total_tests" "$total_failures" "$total_skipped" "$gradle_status"
  } >> "$GITHUB_STEP_SUMMARY"
fi

if (( gradle_status != 0 )); then
  if [[ -n "$log_file" ]]; then
    echo "=== GRADLE_FAILURE_LOG_TAIL_BEGIN ===" >&2
    tail -n 200 "$log_file" >&2
    echo "=== GRADLE_FAILURE_LOG_TAIL_END ===" >&2
    python3 - "$log_file" <<'PY' 2>/dev/null || true
import re
import sys
from pathlib import Path

lines = Path(sys.argv[1]).read_text(encoding="utf-8", errors="replace").splitlines()
signal = re.compile(
    r"(?i)(unresolved reference|compilation error|error:|what went wrong|build failed|"
    r"execution failed|caused by:|there were failing tests|no tests found|assertionerror|"
    r"failed tests|tests? failed|expected:.*but was:|> task .* failed|failure:)"
)
selected = set()
for index, line in enumerate(lines):
    if signal.search(line):
        selected.update(range(max(0, index - 1), min(len(lines), index + 3)))
excerpt = [f"LOG_LINES={len(lines)}"]
excerpt.extend(lines[index] for index in sorted(selected))
if len(excerpt) == 1:
    excerpt.extend(lines[-80:])
message = "\n".join(excerpt)[:24000]
message = message.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
print(f"::error file=.github/workflows/android.yml,title=Gradle module unit tests failed::{message}")
PY
  fi
  echo "At least one source module unit-test task failed; see $results_file" >&2
  exit 1
fi

if (( failed != 0 || missing != 0 )); then
  echo "Unit-test results did not match the module contract; see $results_file" >&2
  exit 1
fi

echo "All source module unit-test tasks passed; see $results_file"
