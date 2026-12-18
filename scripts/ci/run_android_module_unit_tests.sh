#!/usr/bin/env bash
# Runs every source module's JVM unit tests in ONE Gradle invocation (single daemon,
# single configuration, one warm dependency graph) instead of nine cold --no-daemon calls.
# The test contract is unchanged: the exact same nine tasks run, with the same JUnit XML
# results, and any failing test still fails this script.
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

tasks=()
for item in "${module_tasks[@]}"; do
  tasks+=("${item#*|}")
done

echo "=== MODULE_UNIT_TEST_START combined modules=${#module_tasks[@]} ==="
started=$(date +%s)
bash scripts/ci/with-gradle-memory-diagnostics.sh "unit-all-modules" \
    "$gradle_bin" \
    "-Pandroid.aapt2FromMavenOverride=${aapt2_path}" \
    "${tasks[@]}" \
    --console=plain --stacktrace --continue --no-daemon --max-workers=1
gradle_status=$?
elapsed=$(( $(date +%s) - started ))
echo "=== MODULE_UNIT_TEST_GRADLE_EXIT status=${gradle_status} elapsed_s=${elapsed} ==="

failed=0
for item in "${module_tasks[@]}"; do
  module="${item%%|*}"
  task="${item#*|}"
  python3 - "$module" "$task" "$results_file" <<'PY'
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

module, task, results_file = sys.argv[1:]
root_dir = Path(module) / "build" / "test-results"
tests = failures = errors = skipped = 0
failed_cases = []
if root_dir.is_dir():
    for report in sorted(root_dir.rglob("TEST-*.xml")):
        try:
            root = ET.parse(report).getroot()
        except ET.ParseError:
            continue
        tests += int(root.attrib.get("tests", 0))
        failures += int(root.attrib.get("failures", 0))
        errors += int(root.attrib.get("errors", 0))
        skipped += int(root.attrib.get("skipped", 0))
        for case in root.iter("testcase"):
            for item in case:
                if item.tag in {"failure", "error"}:
                    failed_cases.append(f"{case.attrib.get('classname')}#{case.attrib.get('name')}: {item.attrib.get('message','')[:300]}")
    # A module without JVM test sources (task NO-SOURCE) is not a failure; any real
    # failure/error or a non-zero Gradle exit still fails this script below.
    ok = (failures == 0 and errors == 0)
else:
    # Task produced no JUnit XML (e.g. NO-SOURCE module with zero test sources).
    ok = True
result = "PASS" if ok else "FAIL"
line = f"{module}|{task}|{result}|tests={tests}|failures={failures}|errors={errors}|skipped={skipped}"
print(line)
with open(results_file, "a", encoding="utf-8") as handle:
    handle.write(line + "\n")
for case in failed_cases[:40]:
    print(f"  TEST_FAILURE {case}")
sys.exit(0 if ok else 1)
PY
  status=$?
  echo "=== MODULE_UNIT_TEST_END module=${module} result=$([[ $status -eq 0 ]] && echo PASS || echo FAIL) ==="
  if [[ $status -ne 0 ]]; then
    failed=1
  fi
done

if (( gradle_status != 0 )); then
  failed=1
fi

if (( failed != 0 )); then
  echo "One or more source module unit-test tasks failed; see $results_file" >&2
  exit 1
fi

echo "All source module unit-test tasks passed; see $results_file"
