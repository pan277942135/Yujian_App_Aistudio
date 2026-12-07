#!/usr/bin/env bash
set -euo pipefail

script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd "$script_dir/../../.." && pwd)"
runner="$repo_root/scripts/ci/run_recognition_result_api36_smoke.sh"
test_root="$(mktemp -d "${TMPDIR:-/tmp}/api36-smoke-runner-test.XXXXXX")"
trap 'if [[ "${KEEP_API36_SMOKE_TEST_ROOT:-false}" == true ]]; then printf "test_root=%s\n" "$test_root" >&2; else rm -rf "$test_root"; fi' EXIT

mkdir -p "$test_root/bin" "$test_root/home/.android/avd/Fake_API_36.avd" \
  "$test_root/apks" "$test_root/evidence"
printf 'hw.cpu.arch=x86_64\nimage.sysdir.1=system-images/android-36/google_apis/x86_64/\nhw.cpu.ncore=4\nhw.ramSize=4096M\nvm.heapSize=512\n' \
  > "$test_root/home/.android/avd/Fake_API_36.avd/config.ini"
printf 'fake app apk\n' > "$test_root/apks/app-debug.apk"
printf 'fake test apk\n' > "$test_root/apks/app-debug-androidTest.apk"
python3 - "$test_root/evidence" <<'PY'
import hashlib, json, pathlib, sys
from scripts.ci.prepare_api36_emulator_avd import normalize_generated_config
root = pathlib.Path(sys.argv[1])
source = "a" * 40
config = (root.parent / "home/.android/avd/Fake_API_36.avd/config.ini").read_text()
config, config_normalizations = normalize_generated_config(config)
effective = "hw.ramSize=4096\nvm.heapSize=576M\n"
config_sha = hashlib.sha256(config.encode()).hexdigest()
hardware_sha = hashlib.sha256(effective.encode()).hexdigest()
binary = "/opt/android-sdk/emulator/emulator"
binary_sha = "b" * 64
probe = {
    "executable": binary,
    "binary_sha256": binary_sha,
    "version": {"argv": [binary, "-version"], "return_code": 0},
}
actual_launch = {
    "status": "OBSERVED",
    "avd_name": "Fake_API_36",
    "processes": [{
        "binary_sha256_matches_prelaunch": True,
        "has_expected_avd_argument": True,
    }],
}
(root / "avd-config-generated.txt").write_text(config)
(root / "avd-config-before-launch.txt").write_text(config)
(root / "avd-config-after-launch.ini").write_text(config)
(root / "hardware-qemu-effective.ini").write_text(effective)
(root / "avd-prelaunch-report.json").write_text(json.dumps({
    "source_sha": source, "status": "PRELAUNCH_CONFIG_PASS",
    "generated_config_sha256": config_sha,
    "vm_heap_request_action": "RETAINED_512_REQUEST", "vm_heap_request_prior_value": "512",
    "requested_config_normalizations": config_normalizations,
    "config_sha256": config_sha, "hardware_qemu_ini_exists_before_launch": False,
    "emulator_version": "37.3.10.0", "emulator_build_id": "16970787",
    "emulator_binary": binary, "emulator_binary_sha256": binary_sha,
    "emulator_probe": probe,
}))
(root / "emulator-version.txt").write_text("Android emulator version 37.3.10.0 (build_id 16970787)\n")
(root / "emulator-version-probe.json").write_text(json.dumps(probe))
(root / "emulator-host-processes.json").write_text(json.dumps(actual_launch))
(root / "device-properties.txt").write_text(
    "[dalvik.vm.heapsize]: [576m]\n[ro.build.version.sdk]: [36]\n"
    "[ro.product.cpu.abi]: [x86_64]\n"
)
(root / "device-readiness.txt").write_text("sys.boot_completed=1\napi_level=36\nabi=x86_64\n")
(root / "guest-proc-meminfo.txt").write_text("MemTotal: 4000000 kB\n")
(root / "guest-proc-cpuinfo.txt").write_text(
    "processor : 0\nprocessor : 1\nprocessor : 2\nprocessor : 3\n"
)
(root / "guest-proc-swaps.txt").write_text("Filename Type Size Used Priority\n")
(root / "kvm-preflight.txt").write_text("classification=KVM_READY\n")
(root / "emulator-resource-contract.json").write_text(json.dumps({
    "contract_version": "API36_RESOURCE_CONTRACT_V3_4", "source_sha": source,
    "timestamp_utc": "2026-11-29T00:00:00+00:00", "test_stage": "POST_BOOT_RESOURCE_GATE",
    "status": "PASS", "resource_gate": "PASS", "failures": [],
    "runner": "ubuntu-24.04", "kvm_ready": True, "emulator_version": "37.3.10.0",
    "emulator_build_id": "16970787", "emulator_binary": binary,
    "emulator_binary_sha256": binary_sha, "emulator_probe": probe,
    "actual_launch": actual_launch,
    "api_level": 36, "abi": "x86_64", "cpu_cores": 4,
    "requested_ram_mb": 4096, "effective_ram_mb": 4096,
    "requested_vm_heap_mb": 512, "effective_vm_heap_mb": 576,
    "effective_vm_heap_observed": True, "normalization_reason": "AOSP_RAM_BASED_MINIMUM",
    "unsupported_hw_heap_size_present": False, "guest_dalvik_vm_heapsize": "576m",
    "guest_dalvik_vm_heapsize_mb": 576, "guest_mem_total_kb": 4000000,
    "boot_completed": "1", "config_sha256": config_sha,
    "generated_config_sha256": config_sha,
    "vm_heap_request_action": "RETAINED_512_REQUEST", "vm_heap_request_prior_value": "512",
    "requested_config_normalizations": config_normalizations,
    "postlaunch_config_sha256": config_sha, "guest_proc_swaps_status": "READABLE",
    "hardware_qemu_ini_sha256": hardware_sha,
}))
PY

cat > "$test_root/bin/adb" <<'FAKE_ADB'
#!/usr/bin/env bash
set -u
printf '%s\n' "$*" >> "$FAKE_ADB_CALLS"

if [[ "${1:-}" == exec-out ]]; then
  if [[ "${FAKE_EXEC_OUT_EXIT:-0}" != 0 ]]; then
    printf 'controlled fake exec-out failure: %s\n' "$FAKE_EXEC_OUT_EXIT" >&2
    exit "$FAKE_EXEC_OUT_EXIT"
  fi
  exit 0
fi
if [[ "${1:-}" == pull ]]; then
  destination="${3:?missing adb pull destination}"
  mkdir -p "$(dirname "$destination")"
  printf 'fake pulled evidence\n' > "$destination"
  exit 0
fi
if [[ "${1:-}" == install ]]; then
  printf 'Success\n'
  exit 0
fi
if [[ "${1:-}" == devices ]]; then
  printf 'List of devices attached\nfake-api36 device\n'
  exit 0
fi
if [[ "${1:-}" == get-serialno ]]; then
  printf 'fake-api36\n'
  exit 0
fi
if [[ "${1:-}" == get-state ]]; then
  printf 'device\n'
  exit 0
fi
if [[ "${1:-}" == wait-for-device ]]; then
  exit 0
fi
if [[ "${1:-}" == logcat ]]; then
  args="$*"
  if [[ "$args" == *"-c"* ]]; then
    exit 0
  fi
  if [[ "$args" == *"-d"* && "$args" == *"SlimSamTiming:I"* ]]; then
    if [[ -f "$FAKE_APP_STARTED" ]]; then
      printf 'I/SlimSamTiming: event=APP_FIRST_FRAME\n'
    fi
    exit 0
  fi
  if [[ "$args" == *"-d"* ]]; then
    if [[ -f "$FAKE_APP_STARTED" ]]; then
      printf '11-24 00:00:01.000 100 100 I SlimSamTiming: event=APP_FIRST_FRAME\n'
      printf '11-24 00:00:02.000 100 100 I lmkd: Kill com.yujian.ai.uiv2 (pid 999)\n'
    fi
    exit 0
  fi
  for attempt in $(seq 1 40); do
    if [[ -f "$FAKE_APP_STARTED" ]]; then
      printf '11-24 00:00:01.000 100 100 I SlimSamTiming: event=APP_FIRST_FRAME\n'
      exec sleep 60
    fi
    sleep 0.1
  done
  exit 0
fi

if [[ "${1:-}" == shell ]]; then
  shift
  shell_args="$*"
  case "$shell_args" in
    "getprop sys.boot_completed") printf '1\n'; exit 0 ;;
    "getprop ro.build.version.sdk") printf '36\n'; exit 0 ;;
    "getprop ro.product.cpu.abi") printf 'x86_64\n'; exit 0 ;;
    "getprop ro.boot.qemu.avd_name") printf 'Fake_API_36\n'; exit 0 ;;
    "getprop")
      printf '[dalvik.vm.heapgrowthlimit]: [512m]\n[dalvik.vm.heapsize]: [576m]\n[ro.build.version.sdk]: [36]\n[ro.product.cpu.abi]: [x86_64]\n[ro.config.low_ram]: [false]\n'
      exit 0
      ;;
    "cat /proc/swaps") printf 'cat: /proc/swaps: Permission denied\n' >&2; exit 1 ;;
    "cat /proc/pressure/memory") printf 'cat: /proc/pressure/memory: Permission denied\n' >&2; exit 1 ;;
    "cat /proc/meminfo") printf 'MemTotal: 4194304 kB\nMemAvailable: 3145728 kB\nSwapTotal: 0 kB\nSwapFree: 0 kB\n'; exit 0 ;;
    "cat /proc/uptime") printf '1000.00 2000.00\n'; exit 0 ;;
    *"/proc/vmstat"*) printf 'oom_kill 0\npgmajfault 0\npswpin 0\npswpout 0\n'; exit 0 ;;
    *"dumpsys meminfo"*) printf 'Native Heap 12000 13000 14000\n TOTAL PSS: 42000\n'; exit 0 ;;
    *"dumpsys activity processes"*) printf 'ProcessRecord{42 com.yujian.ai.uiv2/u0a123}\n'; exit 0 ;;
    *"pidof com.yujian.ai.uiv2.test"*)
      if [[ -f "$FAKE_APP_STARTED" && ! -f "$FAKE_APP_STOPPED" ]]; then printf '42\n'; exit 0; fi
      exit 1
      ;;
    *"pidof com.yujian.ai.uiv2"*)
      if [[ -f "$FAKE_APP_STARTED" && ! -f "$FAKE_APP_STOPPED" ]]; then printf '42\n'; exit 0; fi
      exit 1
      ;;
    *"/proc/42/status"*) printf 'Name: com.yujian.ai.uiv2\nVmRSS: 43000 kB\nVmHWM: 44000 kB\nVmSwap: 0 kB\n'; exit 0 ;;
    *"dumpsys activity lmk"*) printf 'No low memory events\n'; exit 0 ;;
    *"am start"*)
      rm -f "$FAKE_APP_STOPPED"
      : > "$FAKE_APP_STARTED"
      printf 'Starting: Intent { cmp=com.yujian.ai.uiv2/.MainActivity }\nStatus: ok\nLaunchState: COLD\nTotalTime: 3362\n'
      exit 0
      ;;
    "am force-stop com.yujian.ai.uiv2")
      : > "$FAKE_APP_STOPPED"
      exit 0
      ;;
    "am force-stop com.yujian.ai.uiv2.test") exit 0 ;;
    *"am instrument"*)
      rm -f "$FAKE_APP_STOPPED"
      : > "$FAKE_APP_STARTED"
      : > "$FAKE_INSTRUMENTATION_INVOKED"
      if [[ "$shell_args" == *"com.yujian.ai.ClassifierRealTfliteTensorBindingTest#packagedClassifierRunsWithFrozenTensorBinding"* ]]; then
        printf 'INSTRUMENTATION_STATUS: class=com.yujian.ai.ClassifierRealTfliteTensorBindingTest\n'
        printf 'INSTRUMENTATION_STATUS: test=packagedClassifierRunsWithFrozenTensorBinding\n'
        printf 'INSTRUMENTATION_STATUS_CODE: 1\n'
        printf 'INSTRUMENTATION_STATUS: class=com.yujian.ai.ClassifierRealTfliteTensorBindingTest\n'
        printf 'INSTRUMENTATION_STATUS: test=packagedClassifierRunsWithFrozenTensorBinding\n'
        printf 'INSTRUMENTATION_STATUS_CODE: 0\n'
        printf 'INSTRUMENTATION_RESULT: stream=\n'
        printf 'OK (1 test)\n'
        printf 'INSTRUMENTATION_CODE: -1\n'
      elif [[ "$shell_args" == *"RecognitionResultHandoffProductionNavigationTest#"* ]]; then
        for code in 1 -2; do
          printf 'INSTRUMENTATION_STATUS: class=com.yujian.ai.RecognitionResultHandoffProductionNavigationTest\n'
          printf 'INSTRUMENTATION_STATUS: test=hostedApi36HomePickerAutoRecognitionCompletesResultHandoff\n'
          if [[ "$code" == -2 ]]; then
            printf 'INSTRUMENTATION_STATUS: stack=java.lang.AssertionError: terminalFailure=SLIMSAM_TIMEOUT\n'
          fi
          printf 'INSTRUMENTATION_STATUS_CODE: %s\n' "$code"
        done
        printf 'FAILURES!!!\nINSTRUMENTATION_CODE: -1\n'
      elif [[ "$shell_args" == *"FishMaskApi36PerformanceBaselineTest#coldStartWaitsForRealVisionAndDecoderSessions"* ]]; then
        printf 'INSTRUMENTATION_STATUS: class=com.yujian.ai.FishMaskApi36PerformanceBaselineTest\n'
        printf 'INSTRUMENTATION_STATUS: test=coldStartWaitsForRealVisionAndDecoderSessions\n'
        printf 'INSTRUMENTATION_STATUS_CODE: 1\n'
        printf 'INSTRUMENTATION_STATUS: class=com.yujian.ai.FishMaskApi36PerformanceBaselineTest\n'
        printf 'INSTRUMENTATION_STATUS: test=coldStartWaitsForRealVisionAndDecoderSessions\n'
        printf 'INSTRUMENTATION_STATUS_CODE: 0\n'
        printf 'INSTRUMENTATION_RESULT: stream=\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n'
      elif [[ "$shell_args" == *"FishMaskApi36PerformanceBaselineTest#tenPresetFishCacheMissesRunProductionRecognitionAndMask"* ]]; then
        printf 'INSTRUMENTATION_STATUS: class=com.yujian.ai.FishMaskApi36PerformanceBaselineTest\n'
        printf 'INSTRUMENTATION_STATUS: test=tenPresetFishCacheMissesRunProductionRecognitionAndMask\n'
        printf 'INSTRUMENTATION_STATUS_CODE: 1\n'
        printf 'INSTRUMENTATION_STATUS: class=com.yujian.ai.FishMaskApi36PerformanceBaselineTest\n'
        printf 'INSTRUMENTATION_STATUS: test=tenPresetFishCacheMissesRunProductionRecognitionAndMask\n'
        printf 'INSTRUMENTATION_STATUS_CODE: 0\n'
        printf 'INSTRUMENTATION_RESULT: stream=\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n'
      else
        printf 'INSTRUMENTATION_STATUS: class=com.yujian.ai.RecognitionRevealProductionRuntimeTest\n'
        printf 'INSTRUMENTATION_STATUS: test=realNightCatchHandoffDrivesTheNativeResultReveal\n'
        printf 'INSTRUMENTATION_STATUS_CODE: 1\n'
        printf 'INSTRUMENTATION_RESULT: stream=\n'
        printf 'INSTRUMENTATION_RESULT: shortMsg=Process crashed.\n'
        printf 'INSTRUMENTATION_CODE: 0\n'
      fi
      exit 0
      ;;
    *"screencap"*|*"rm -f /sdcard/Download"*|*"screenrecord"*) exit 0 ;;
  esac
  printf 'unexpected fake adb shell command: %s\n' "$shell_args" >&2
  exit 2
fi

printf 'unexpected fake adb command: %s\n' "$*" >&2
exit 2
FAKE_ADB
chmod +x "$test_root/bin/adb"

set +e
(cd "$repo_root" && env \
  PATH="$test_root/bin:$PATH" \
  HOME="$test_root/home" \
  ANDROID_AVD_HOME="$test_root/home/.android/avd" \
  EVIDENCE_DIR="$test_root/evidence" \
  APK_DIR="$test_root/apks" \
  SOURCE_SHA=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa \
  API36_FULL_ACCEPTANCE_MODE=true \
  FAKE_ADB_CALLS="$test_root/adb-calls.log" \
  FAKE_APP_STARTED="$test_root/app-started" \
  FAKE_APP_STOPPED="$test_root/app-stopped" \
  FAKE_INSTRUMENTATION_INVOKED="$test_root/instrumentation-invoked" \
  FAKE_EXEC_OUT_EXIT=2 \
  bash "$runner") > "$test_root/runner.stdout" 2>&1
runner_status=$?
set -e

runtime_result="$test_root/evidence/runtime-result.json"
emulator_snapshots="$test_root/evidence/emulator-memory-snapshots.txt"

assert_permission_diagnostic_recorded() {
  local diagnostic_label="$1"
  awk -v label="$diagnostic_label" '
    index($0, "phase=POST_FIRST_FRAME_DIAGNOSTICS label=" label " ") {
      in_record = 1
      denied = 0
      next
    }
    in_record && /^--- OPTIONAL_DIAGNOSTIC / { in_record = 0 }
    in_record && /Permission denied/ { denied = 1 }
    in_record && /^diagnostic_exit_code=1$/ {
      if (denied) found = 1
      in_record = 0
    }
    END { exit(found ? 0 : 1) }
  ' "$emulator_snapshots"
}

assert_permission_diagnostic_recorded 'emulator /proc/swaps'
assert_permission_diagnostic_recorded 'emulator /proc/pressure/memory'
grep -Fq 'action=adb_exec_out status=2' "$test_root/evidence/private-evidence-pull-status.txt"
if [[ -s "$test_root/evidence/unhandled-command-failure.log" ]]; then
  cat "$test_root/evidence/unhandled-command-failure.log" >&2
  exit 1
fi
grep -Fq 'Status: ok' "$test_root/evidence/app-startup.txt"
grep -Fq 'event=APP_FIRST_FRAME' "$test_root/evidence/logcat-live.txt"
grep -Fq 'am instrument' "$test_root/adb-calls.log"
[[ -f "$test_root/instrumentation-invoked" ]]

python3 - "$runtime_result" "$runner_status" <<'PY'
import json, pathlib, sys
result = json.loads(pathlib.Path(sys.argv[1]).read_text(encoding="utf-8"))
runner_status = int(sys.argv[2])
assert runner_status != 0, "controlled failing instrumentation must fail the real runner"
assert result["instrumentation_attempted"] is True, result
assert result["instrumentation_started"] is True, result
assert result["AUTO_SMOKE_PASS"] is False, result
assert result["private_evidence_pull_failed"] is True, result
assert result["classification"] != "AUTO_SMOKE_PASS", result
assert result["CLASSIFIER_TFLITE_RUNTIME_PASS"] is True, result
assert result["PRODUCTION_REVEAL_INSTRUMENTATION_PASS"] is False, result
assert result["COLD_START_SESSION_PRELOAD_PASS"] is False, result
assert result["COLD_START_SESSION_PRELOAD_COMMAND_PASS_COUNT"] == 0, result
assert result["FISHMASK_DEMO_PERFORMANCE_BASELINE_PASS"] is False, result
assert result["AUTO_PRODUCTION_SMOKE_PASS"] is False, result
assert result["APP_FORCE_STOP_VERIFIED_BETWEEN_TESTS"] is True, result
assert result["APP_FORCE_STOP_VERIFIED_BETWEEN_REVEAL_AND_AUTO"] is True, result
assert result["failure_phase"] == "PRODUCTION_REVEAL_INSTRUMENTATION", result
assert result["failure_reason"] != "APP_STARTUP_DID_NOT_COMPLETE", result
assert result["validation_reason"] == "UPSTREAM_RUNTIME_NOT_REACHED", result
assert result["slimsam_validation_reason"] == "UPSTREAM_RUNTIME_NOT_REACHED", result
cases = result["instrumentation_cases"]
assert cases["production_night_catch_reveal"]["root_cause"] == "APP_PROCESS_CRASH", cases
auto = cases["production_home_picker_auto"]
assert auto["skipped"] is True and not auto["started"] and not auto["passed"], auto
assert auto["failure_phase"] == "SKIPPED_AFTER_UNSAFE_NATIVE_STATE", auto
memory = json.loads(pathlib.Path(sys.argv[1]).with_name('memory-analysis.json').read_text(encoding='utf-8'))
assert memory['lowmemorykiller_app_kill_observed'] is False, memory
PY

python3 - "$test_root/adb-calls.log" "$test_root/evidence/test-cases/classifier/result.json" \
  "$test_root/evidence/test-cases/production-reveal/result.json" \
  "$test_root/evidence/test-cases/cold-start-1/result.json" \
  "$test_root/evidence/test-cases/cold-start-2/result.json" \
  "$test_root/evidence/test-cases/cold-start-3/result.json" \
  "$test_root/evidence/test-cases/fishmask-performance-baseline/result.json" \
  "$test_root/evidence/test-cases/production-auto/result.json" <<'PY'
import json, pathlib, sys
calls = pathlib.Path(sys.argv[1]).read_text(encoding='utf-8').splitlines()
classifier_call = next(i for i, row in enumerate(calls) if 'am instrument -w -r -e class com.yujian.ai.ClassifierRealTfliteTensorBindingTest#packagedClassifierRunsWithFrozenTensorBinding' in row)
force_stop_call = next(i for i, row in enumerate(calls) if 'am force-stop com.yujian.ai.uiv2' in row)
reveal_call = next(i for i, row in enumerate(calls) if 'am instrument -w -r -e class com.yujian.ai.RecognitionRevealProductionRuntimeTest#realNightCatchHandoffDrivesTheNativeResultReveal' in row)
assert classifier_call < force_stop_call < reveal_call, calls
assert not any('coldStartWaitsForRealVisionAndDecoderSessions' in row for row in calls), calls
assert not any('tenPresetFishCacheMissesRunProductionRecognitionAndMask' in row for row in calls), calls
assert not any('RecognitionResultHandoffProductionNavigationTest#' in row for row in calls), calls
assert sum('am force-stop com.yujian.ai.uiv2.test' in row for row in calls) >= 2, calls
first = json.loads(pathlib.Path(sys.argv[2]).read_text())
second = json.loads(pathlib.Path(sys.argv[3]).read_text())
third = [json.loads(pathlib.Path(path).read_text()) for path in sys.argv[4:7]]
performance = json.loads(pathlib.Path(sys.argv[7]).read_text())
auto = json.loads(pathlib.Path(sys.argv[8]).read_text())
assert first['passed'] is True and first['test'].endswith('#packagedClassifierRunsWithFrozenTensorBinding'), first
assert second['passed'] is False and second['test'].endswith('#realNightCatchHandoffDrivesTheNativeResultReveal'), second
assert all(case['skipped'] is True and case['passed'] is False and case['test'].endswith('#coldStartWaitsForRealVisionAndDecoderSessions') for case in third), third
assert performance['skipped'] is True and performance['passed'] is False, performance
assert auto['skipped'] is True and auto['passed'] is False and auto['test'].endswith('#hostedApi36HomePickerAutoRecognitionCompletesResultHandoff'), auto
assert pathlib.Path(sys.argv[2]).with_name('results.xml').is_file()
assert pathlib.Path(sys.argv[3]).with_name('results.xml').is_file()
for path in sys.argv[4:]:
    assert pathlib.Path(path).with_name('results.xml').is_file()
PY

# Missing the explicit V3.4 full-acceptance switch must fail before running tests.
single_evidence="$test_root/mode-missing-evidence"
mkdir -p "$single_evidence"
for resource_file in \
  avd-config-generated.txt avd-config-before-launch.txt avd-config-after-launch.ini hardware-qemu-effective.ini \
  avd-prelaunch-report.json emulator-version.txt emulator-version-probe.json emulator-host-processes.json \
  device-properties.txt device-readiness.txt \
  guest-proc-meminfo.txt guest-proc-cpuinfo.txt guest-proc-swaps.txt \
  kvm-preflight.txt emulator-resource-contract.json; do
  cp "$test_root/evidence/$resource_file" "$single_evidence/$resource_file"
done
set +e
(cd "$repo_root" && env \
  PATH="$test_root/bin:$PATH" \
  HOME="$test_root/home" \
  ANDROID_AVD_HOME="$test_root/home/.android/avd" \
  EVIDENCE_DIR="$single_evidence" \
  APK_DIR="$test_root/apks" \
  SOURCE_SHA=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa \
  FAKE_ADB_CALLS="$test_root/mode-missing-adb-calls.log" \
  FAKE_APP_STARTED="$test_root/app-started" \
  FAKE_APP_STOPPED="$test_root/app-stopped" \
  FAKE_INSTRUMENTATION_INVOKED="$test_root/single-instrumentation-invoked" \
  FAKE_EXEC_OUT_EXIT=2 \
  bash "$runner") > "$test_root/single-runner.stdout" 2>&1
single_runner_status=$?
set -e
python3 - "$single_evidence/runtime-result.json" "$single_runner_status" "$test_root/mode-missing-adb-calls.log" <<'PY'
import json, pathlib, sys
result_path = pathlib.Path(sys.argv[1])
status = int(sys.argv[2])
calls_path = pathlib.Path(sys.argv[3])
result = json.loads(result_path.read_text(encoding='utf-8'))
calls = calls_path.read_text(encoding='utf-8').splitlines() if calls_path.is_file() else []
instrumentation = [row for row in calls if 'am instrument -w -r' in row]
assert status != 0, 'controlled single-photo failure must fail closed'
assert result['e2e_acceptance_mode'] == 'API36_FULL_ACCEPTANCE', result
assert result['classification'] == 'INFRA_BLOCKED', result
assert result['failure_reason'] == 'API36_FULL_ACCEPTANCE_MODE_NOT_ENABLED', result
assert not instrumentation, instrumentation
PY

# A missing exact-head resource report must fail before any ADB or instrumentation call.
missing_evidence="$test_root/resource-report-missing"
mkdir -p "$missing_evidence"
set +e
(cd "$repo_root" && env \
  PATH="$test_root/bin:$PATH" \
  HOME="$test_root/home" \
  ANDROID_AVD_HOME="$test_root/home/.android/avd" \
  EVIDENCE_DIR="$missing_evidence" \
  APK_DIR="$test_root/apks" \
  SOURCE_SHA=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa \
  FAKE_ADB_CALLS="$test_root/missing-resource-adb-calls.log" \
  bash "$runner") > "$test_root/missing-resource.stdout" 2>&1
missing_runner_status=$?
set -e
python3 - "$missing_evidence/runtime-result.json" "$missing_runner_status" "$test_root/missing-resource-adb-calls.log" <<'PY'
import json, pathlib, sys
result = json.loads(pathlib.Path(sys.argv[1]).read_text(encoding='utf-8'))
status = int(sys.argv[2])
calls_path = pathlib.Path(sys.argv[3])
calls = calls_path.read_text(encoding='utf-8').splitlines() if calls_path.is_file() else []
assert status != 0, 'missing resource report must block the runner'
assert result['classification'] == 'INFRA_BLOCKED', result
assert result['API36_RESOURCE_CONTRACT_PASS'] is False, result
assert result['instrumentation_started'] is False, result
assert not calls, calls
PY

printf '%s\n' \
  'PROC_SWAPS_PERMISSION_DENIED=RECORDED' \
  'PROC_PRESSURE_PERMISSION_DENIED=RECORDED' \
  'APP_STARTUP_PASS=TRUE' \
  'APP_FIRST_FRAME_PASS=TRUE' \
  'INSTRUMENTATION_COMMAND_INVOKED=TRUE' \
  'INSTRUMENTATION_ATTEMPTED=TRUE' \
  'AUTO_SMOKE_PASS=FALSE'
