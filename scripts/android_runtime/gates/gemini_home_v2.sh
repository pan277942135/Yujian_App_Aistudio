#!/usr/bin/env bash

gate_test_classes() {
  printf '%s\n' 'com.yujian.ai.ui.home.GeminiNormalHomeResponsiveTest,com.yujian.ai.ui.home.Kf00FrozenBackgroundRuntimeTest'
}

GEMINI_DEVICE_MATRIX_REQUEST_MARKER="$YUJIAN_EVIDENCE_DIR/android-device/device-matrix-requested"

gate_additional_test_classes() {
  local setup_log="$YUJIAN_EVIDENCE_DIR/android-device/device-matrix_setup.log"
  mkdir -p "$(dirname "$GEMINI_DEVICE_MATRIX_REQUEST_MARKER")"
  : > "$GEMINI_DEVICE_MATRIX_REQUEST_MARKER"
  : > "$setup_log"
  "$YUJIAN_ADB_BIN" shell settings put system font_scale 1.0 >> "$setup_log" 2>&1 || true
  "$YUJIAN_ADB_BIN" shell wm size 360x800 >> "$setup_log" 2>&1 || true
  "$YUJIAN_ADB_BIN" shell wm density 160 >> "$setup_log" 2>&1 || true
  gemini_v2_run_seed seedGeminiReferenceGuestHome >> "$setup_log" 2>&1 || true
  # The seed instrumentation runner may restore API 28 global animation settings.
  # Reapply and log the frozen deterministic profile immediately before M07.
  local scale actual
  for scale in animator_duration_scale transition_animation_scale window_animation_scale; do
    if ! "$YUJIAN_ADB_BIN" shell settings put global "$scale" 0.0 >> "$setup_log" 2>&1; then
      printf 'ANIMATION_SCALE_WRITE_FAILED key=%s\n' "$scale" >> "$setup_log"
      continue
    fi
    actual="$("$YUJIAN_ADB_BIN" shell settings get global "$scale" 2>>"$setup_log" | tr -d '\r')"
    printf 'pre_device_matrix_animation_scale key=%s value=%s\n' "$scale" "$actual" >> "$setup_log"
  done
  printf '%s\n' 'com.yujian.ai.ui.home.GeminiHomeDeviceMatrixTest'
}

gate_instrumentation_arguments() {
  local test_classes="$1"
  if [[ "$test_classes" == *"GeminiHomeDeviceMatrixTest"* ]]; then
    printf '%s\n' "-e profile_id M07 -e source_sha $BUILD_SHA -e font_scale 1.0 -e expected_display_px 360x800 -e layout_variant ADAPTIVE_V2 -e scenario three_unique_catches"
  fi
}

gate_additional_test_timeout_seconds() {
  printf '%s\n' '900'
}

gate_instrumentation_timeout_seconds() {
  printf '%s\n' '900'
}

gate_before_instrumentation() {
  "$YUJIAN_ADB_BIN" logcat -c >/dev/null 2>&1 || true
}

gemini_v2_pull_device_matrix_evidence() {
  local target="$YUJIAN_EVIDENCE_DIR/android-device/device-matrix"
  local remote="/sdcard/Android/data/$YUJIAN_APP_PACKAGE/files/nh01-adaptive-visual-balance-v2"
  local log="$YUJIAN_EVIDENCE_DIR/android-device/device-matrix_pull.log"
  mkdir -p "$target" "$(dirname "$log")"
  rm -rf "$target/nh01-adaptive-visual-balance-v2"
  if ! "$YUJIAN_ADB_BIN" pull "$remote" "$target" > "$log" 2>&1; then
    return 1
  fi
  [[ -s "$target/nh01-adaptive-visual-balance-v2/M07-adaptive_v2.json" ]]
}

gemini_v2_assert_device_matrix_evidence() {
  local report_root="$YUJIAN_EVIDENCE_DIR/android-device/device-matrix/nh01-adaptive-visual-balance-v2"
  python3 - "$report_root" "$BUILD_SHA" <<'PY'
import json, pathlib, sys
root = pathlib.Path(sys.argv[1])
source_sha = sys.argv[2]
report_path = root / "M07-adaptive_v2.json"
if not report_path.is_file():
    raise SystemExit(f"matrix report is missing: {report_path}")
report = json.loads(report_path.read_text(encoding="utf-8"))
required = {
    "status": "PASS",
    "profile_id": "M07",
    "layout_variant": "ADAPTIVE_V2",
    "scenario": "three_unique_catches",
    "source_commit": source_sha,
    "expected_display_px": "360x800",
    "density_dpi": 160,
}
for key, expected in required.items():
    if report.get(key) != expected:
        raise SystemExit(f"matrix report {key} mismatch: expected {expected!r}, got {report.get(key)!r}")
if abs(float(report.get("font_scale", -1)) - 1.0) > 0.02:
    raise SystemExit(f"matrix report font_scale mismatch: {report.get('font_scale')!r}")
screenshots = report.get("screenshots")
if not isinstance(screenshots, dict):
    raise SystemExit("matrix screenshots object is missing")
for phase in ("startup", "initial", "after_swipe"):
    name = screenshots.get(phase)
    if not isinstance(name, str) or not name:
        raise SystemExit(f"matrix screenshot name missing for {phase}")
    screenshot = root / name
    if not screenshot.is_file() or screenshot.stat().st_size == 0:
        raise SystemExit(f"matrix screenshot missing or empty: {screenshot}")
print("GeminiHomeDeviceMatrixTest M07 360x800 evidence PASS")
PY
}

gemini_v2_pull_compose_evidence() {
  local target="$1" log="$2"
  local external="/sdcard/Android/data/$YUJIAN_APP_PACKAGE/files/nh01-gemini-v3"
  local subdir
  mkdir -p "$target" "$(dirname "$log")"
  : > "$log"
  # Remove the old whole-root pull shape so stale nested files cannot satisfy validation.
  rm -rf "$target/nh01-gemini-v3" "$target/compose-simulation" "$target/avatar"
  for subdir in compose-simulation avatar; do
    printf 'remote=%s/%s\nlocal_parent=%s\n' "$external" "$subdir" "$target" >> "$log"
    if ! "$YUJIAN_ADB_BIN" pull "$external/$subdir" "$target" >> "$log" 2>&1; then
      printf 'pull_failed=%s\n' "$subdir" >> "$log"
      return 1
    fi
    if [[ ! -d "$target/$subdir" ]]; then
      printf 'expected_directory_missing=%s/%s\n' "$target" "$subdir" >> "$log"
      return 1
    fi
  done
}

gate_after_instrumentation() {
  local output="$YUJIAN_EVIDENCE_DIR/compose-simulation"
  local log="$YUJIAN_EVIDENCE_DIR/android-device/compose_evidence_pull_after_instrumentation.log"
  local result=0
  mkdir -p "$output" "$YUJIAN_EVIDENCE_DIR/android-device"
  if [[ -f "$GEMINI_DEVICE_MATRIX_REQUEST_MARKER" ]]; then
    "$YUJIAN_ADB_BIN" shell wm size reset >/dev/null 2>&1 || result=1
    "$YUJIAN_ADB_BIN" shell wm density reset >/dev/null 2>&1 || result=1
    "$YUJIAN_ADB_BIN" shell settings put system font_scale 1.0 >/dev/null 2>&1 || result=1
    gemini_v2_pull_device_matrix_evidence || result=1
  fi
  gemini_v2_pull_compose_evidence "$output" "$log" || result=1
  return "$result"
}

gemini_v2_run_seed() {
  local method="$1"
  local log="$YUJIAN_EVIDENCE_DIR/seed_${method}.log"
  timeout 240s "$YUJIAN_ADB_BIN" shell am instrument -w -r \
    -e class "com.yujian.ai.HomeVisualEvidenceSeedTest#$method" \
    "$YUJIAN_INSTRUMENTATION_TARGET" > "$log" 2>&1
  local rc=$?
  if (( rc != 0 )) || grep -Eiq 'FAILURES!!!|INSTRUMENTATION_FAILED|Assertion(Error|FailedError)|Process (crashed|has died)|Process .* (crashed|has died)|shortMsg=Process crashed' "$log"; then
    cat "$log" >&2
    return 1
  fi
  grep -Eq 'INSTRUMENTATION_CODE:[[:space:]]*0|OK \([0-9]+ test' "$log"
}

gemini_v2_wait_for_app() {
  local expected_size="$1"
  local attempt resumed pid screenshot wm_size physical_size override_size logical_size
  screenshot="$YUJIAN_EVIDENCE_DIR/android-device/readiness_"$expected_size".png"
  wm_size="$("$YUJIAN_ADB_BIN" shell wm size 2>&1 | tr -d '\r' || true)"
  physical_size="$(sed -n 's/^Physical size: //p' <<< "$wm_size" | head -n 1)"
  override_size="$(sed -n 's/^Override size: //p' <<< "$wm_size" | head -n 1)"
  logical_size="$physical_size"
  if [[ -n "$override_size" ]]; then logical_size="$override_size"; fi
  if [[ "$logical_size" != "$expected_size" || -z "$physical_size" ]]; then
    printf 'expected_logical_size=%s\nreported_wm_size=%s\n' "$expected_size" "$wm_size" >&2
    return 1
  fi
  for attempt in $(seq 1 30); do
    resumed="$("$YUJIAN_ADB_BIN" shell dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|ResumedActivity' | head -n 1 || true)"
    pid="$("$YUJIAN_ADB_BIN" shell pidof "$YUJIAN_APP_PACKAGE" 2>/dev/null | tr -d '\r' || true)"
    if [[ "$resumed" == *"$YUJIAN_APP_PACKAGE/com.yujian.ai.MainActivity"* && "$pid" =~ [0-9] ]]; then
      local render_attempt
      for render_attempt in $(seq 1 20); do
        "$YUJIAN_ADB_BIN" exec-out screencap -p > "$screenshot" || return 1
        if python3 - "$screenshot" "$physical_size" <<'PY'
from PIL import Image, ImageStat
import sys
path, expected = sys.argv[1], tuple(int(part) for part in sys.argv[2].split("x"))
image = Image.open(path).convert("RGB")
if image.size != expected:
    raise SystemExit(1)
stat = ImageStat.Stat(image)
if sum(stat.stddev) / 3.0 < 18 or sum(stat.mean) / 3.0 < 12:
    raise SystemExit(1)
PY
        then
          return 0
        fi
        sleep 1
      done
    fi
    sleep 1
  done
  return 1
}

gemini_v2_verify_display_profile() {
  local expected_size="$1" output="$2" wm_size physical_size override_size logical_size attempt screenshot
  screenshot="$output/display_profile_"$expected_size".png"
  local profile_log="$output/display_profile_"$expected_size".log"
  wm_size="$("$YUJIAN_ADB_BIN" shell wm size 2>&1 | tr -d '\r' || true)"
  physical_size="$(sed -n 's/^Physical size: //p' <<< "$wm_size" | head -n 1)"
  override_size="$(sed -n 's/^Override size: //p' <<< "$wm_size" | head -n 1)"
  logical_size="$physical_size"
  if [[ -n "$override_size" ]]; then logical_size="$override_size"; fi
  {
    printf 'expected_logical_size=%s\n' "$expected_size"
    printf 'physical_size=%s\n' "$physical_size"
    if [[ -n "$override_size" ]]; then
      printf 'override_size=%s\n' "$override_size"
    else
      printf 'override_size=NONE\n'
    fi
    printf 'logical_size=%s\n' "$logical_size"
    printf 'reported_wm_size=%s\n' "$wm_size"
  } > "$profile_log"
  if [[ -z "$physical_size" || "$logical_size" != "$expected_size" ]]; then
    echo "logical_display_size_mismatch=true" >> "$profile_log"
    return 1
  fi
  for attempt in $(seq 1 5); do
    if "$YUJIAN_ADB_BIN" exec-out screencap -p > "$screenshot" 2>> "$profile_log" && \
       python3 - "$screenshot" "$physical_size" >> "$profile_log" 2>&1 <<'PY'
from PIL import Image
import pathlib, sys
path = pathlib.Path(sys.argv[1])
with Image.open(path) as image:
    actual = f"{image.width}x{image.height}"
expected_physical = sys.argv[2]
print(f"screencap_size={actual}")
print(f"expected_physical_size={expected_physical}")
if actual != expected_physical:
    print("screencap_physical_size_mismatch=true")
    raise SystemExit(1)
PY
    then
      return 0
    fi
    echo "screencap_attempt=$attempt did not match physical size" >> "$profile_log"
    sleep 1
  done
  return 1
}

gemini_v2_capture_hierarchy() {
  local profile="$1"
  local directory="$YUJIAN_EVIDENCE_DIR/android-device"
  local device_xml="/sdcard/nh01_gemini_${profile}_window.xml"
  local dump_log="$directory/${profile}_uiautomator_dump.log"
  local xml="$directory/${profile}_window.xml"
  local json="$directory/${profile}_bounds.json"
  local status="NOT_RUN"
  if timeout 45s "$YUJIAN_ADB_BIN" shell uiautomator dump --compressed "$device_xml" > "$dump_log" 2>&1 && \
     "$YUJIAN_ADB_BIN" pull "$device_xml" "$xml" >> "$dump_log" 2>&1 && [[ -s "$xml" ]]; then
    if python3 - "$xml" "$json" <<'PY'
import json, sys, xml.etree.ElementTree as ET
source, output = sys.argv[1:]
root = ET.parse(source).getroot()
nodes = []
for node in root.iter("node"):
    bounds = node.attrib.get("bounds", "")
    if not bounds:
        continue
    nodes.append({
        "text": node.attrib.get("text", ""),
        "content_description": node.attrib.get("content-desc", ""),
        "resource_id": node.attrib.get("resource-id", ""),
        "class": node.attrib.get("class", ""),
        "clickable": node.attrib.get("clickable") == "true",
        "bounds_px": bounds,
    })
with open(output, "w", encoding="utf-8") as handle:
    json.dump({"source": "ANDROID_UIAUTOMATOR", "status": "CAPTURED", "nodes": nodes}, handle, ensure_ascii=False, indent=2)
PY
    then
      status="CAPTURED"
    fi
  fi
  if [[ "$status" != "CAPTURED" ]]; then
    python3 - "$json" "$dump_log" <<'PY'
import json, sys
json.dump({"source": "ANDROID_UIAUTOMATOR", "status": "NOT_RUN", "reason": "API28 hierarchy dump unavailable or timed out", "log": sys.argv[2]}, open(sys.argv[1], "w", encoding="utf-8"), ensure_ascii=False, indent=2)
PY
  fi
  printf '%s\n' "$status"
}

gemini_v2_assert_reference_home() {
  local profile="$1"
  local source="$YUJIAN_EVIDENCE_DIR/android-device/${profile}_bounds.json"
  python3 - "$source" <<'PY'
import json, pathlib, sys
payload = json.loads(pathlib.Path(sys.argv[1]).read_text(encoding="utf-8"))
if payload.get("status") != "CAPTURED":
    raise SystemExit("Gemini Home hierarchy bounds are unavailable")
texts = [str(node.get("text", "")) for node in payload.get("nodes", [])]
required_exact = {"3", "1", "草鱼"}
missing = sorted(value for value in required_exact if value not in texts)
required_fragments = ("最近鱼获", "42.6 cm", "1.28 kg", "浙江 · 千岛湖", "拍照识鱼")
missing.extend(value for value in required_fragments if not any(value in text for text in texts))
if missing:
    raise SystemExit("Reference business state is not present in the running Gemini page: " + ", ".join(missing))
payload["business_fixture"] = {
    "species_count": 3,
    "catch_count": 3,
    "record_days": 1,
    "species_name": "草鱼",
    "length_cm": 42.6,
    "weight_kg": 1.28,
    "location": "浙江 · 千岛湖",
    "photo_source": "home_normal/fish_record/sample_recent_catch.jpg",
    "verification": "PASS_ANDROID_UIAUTOMATOR_TEXT",
}
pathlib.Path(sys.argv[1]).write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
PY
}

gemini_v2_wait_for_reference_home() {
  local profile="$1" status attempt
  local wait_log="$YUJIAN_EVIDENCE_DIR/android-device/${profile}_reference_home_wait.log"
  for attempt in $(seq 1 12); do
    status="$(gemini_v2_capture_hierarchy "$profile")"
    if [[ "$status" == "CAPTURED" ]] && gemini_v2_assert_reference_home "$profile" >> "$wait_log" 2>&1; then
      printf '%s\n' "$status"
      return 0
    fi
    sleep 1
  done
  cat "$wait_log" >&2 2>/dev/null || true
  return 1
}

gemini_v2_write_device_profile() {
  local profile="$1" size="$2" screenshot="$3" hierarchy_status="$4" display_override="$5"
  python3 - "$YUJIAN_EVIDENCE_DIR/android-device" "$profile" "$size" "$screenshot" \
    "$hierarchy_status" "$display_override" "$BUILD_SHA" "$YUJIAN_APP_APK" "$YUJIAN_ADB_BIN" <<'PY'
import hashlib, json, pathlib, subprocess, sys
from PIL import Image
directory, profile, requested_size, screenshot_path, hierarchy_status, display_override, source_sha, apk_path, adb = sys.argv[1:]
def shell(*args):
    return subprocess.check_output([adb, "shell", *args], text=True, timeout=20).strip().replace("\r", "")
screen = pathlib.Path(screenshot_path)
with Image.open(screen) as image:
    dimensions = list(image.size)
payload = {
    "profile_id": profile,
    "execution_mode": "ANDROID_DEVICE_RUNTIME",
    "status": "CAPTURED",
    "api_level": int(shell("getprop", "ro.build.version.sdk")),
    "device_model": shell("getprop", "ro.product.model"),
    "build_fingerprint": shell("getprop", "ro.build.fingerprint"),
    "requested_resolution_px": [int(part) for part in requested_size.split("x")],
    "reported_wm_size": shell("wm", "size"),
    "density_dpi": int(shell("wm", "density").split(":")[-1].strip()),
    "font_scale": float(shell("settings", "get", "system", "font_scale")),
    "display_size_override": display_override == "true",
    "source_commit": source_sha,
    "apk_sha256": hashlib.sha256(pathlib.Path(apk_path).read_bytes()).hexdigest(),
    "screenshot": {
        "path": screen.name,
        "sha256": hashlib.sha256(screen.read_bytes()).hexdigest(),
        "dimensions_px": dimensions,
        "capture": "adb exec-out screencap -p",
    },
    "node_bounds": {
        "source": "Android UIAutomator hierarchy",
        "status": hierarchy_status,
        "path": f"{profile}_bounds.json",
    },
    "interactions": {
        "guest_avatar_login": "PASS_IN_COMPOSE_CALLBACK_TEST; physical-route verification is separately reported",
        "camera_identify": "PASS_IN_COMPOSE_CALLBACK_TEST",
        "catch_record": "PASS_IN_COMPOSE_CALLBACK_TEST",
        "vertical_scroll": "PASS_IN_COMPOSE_CONSTRAINT_TEST",
        "horizontal_carousel": "PASS_IN_COMPOSE_CONSTRAINT_TEST",
    },
}
pathlib.Path(directory, f"{profile}.json").write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps(payload, ensure_ascii=False))
PY
}

gate_collect_evidence() {
  local output="$YUJIAN_EVIDENCE_DIR/android-device"
  local app_package="$YUJIAN_APP_PACKAGE"
  mkdir -p "$output"
  "$YUJIAN_ADB_BIN" shell settings put system font_scale 1.0 >/dev/null
  "$YUJIAN_ADB_BIN" shell wm density 480 >/dev/null
  local base_wm_size physical_size override_size
  base_wm_size="$("$YUJIAN_ADB_BIN" shell wm size 2>&1 | tr -d '\r')"
  physical_size="$(sed -n 's/^Physical size: //p' <<< "$base_wm_size" | head -n 1)"
  override_size="$(sed -n 's/^Override size: //p' <<< "$base_wm_size" | head -n 1)"
  if [[ "$physical_size" != "1080x2400" || -n "$override_size" ]]; then
    printf 'KF00_NATIVE_PROFILE_REQUIRED physical=%s override=%s\n' "$physical_size" "$override_size" | tee -a "$output/native_profile_preflight.log"
    runtime_set_failure "EMULATOR_PROFILE" "KF00_NATIVE_SCREEN_MUST_BE_1080X2400_WITHOUT_SIZE_OVERRIDE"
    return "$EXIT_BLOCKED_INFRA"
  fi
  # Animation scales are disabled once by android-emulator-runner before this gate.
  gemini_v2_assert_device_matrix_evidence || {
    runtime_set_failure "EVIDENCE" "GEMINI_DEVICE_MATRIX_REPORT_OR_SCREENSHOTS_INVALID"
    return "$EXIT_FAIL_EVIDENCE"
  }
  gemini_v2_run_seed seedGeminiReferenceGuestHome || {
    runtime_set_failure "EVIDENCE" "GEMINI_REFERENCE_GUEST_SEED_FAILED"
    return "$EXIT_FAIL_EVIDENCE"
  }

  "$YUJIAN_ADB_BIN" shell am force-stop "$app_package"
  home_launch_started_epoch="$(date +%s)"
  "$YUJIAN_ADB_BIN" shell monkey -p "$app_package" -c android.intent.category.LAUNCHER 1 >/dev/null
  gemini_v2_wait_for_app 1080x2400 || {
    runtime_set_failure "EVIDENCE" "GEMINI_HOME_API28_DID_NOT_RENDER_1080X2400"
    return "$EXIT_FAIL_EVIDENCE"
  }
  home_launch_seconds="$(( $(date +%s) - home_launch_started_epoch ))"
  printf 'home_launch_1080x2400_seconds=%s\n' "$home_launch_seconds" | tee -a "$YUJIAN_EVIDENCE_DIR/infra/runtime_timings.log"
  local bounds_2400
  bounds_2400="$(gemini_v2_wait_for_reference_home api28_1080x2400)" || {
    runtime_set_failure "EVIDENCE" "GEMINI_REFERENCE_HOME_DATA_OR_ROUTE_NOT_VERIFIED_1080X2400"
    return "$EXIT_FAIL_EVIDENCE"
  }
  "$YUJIAN_ADB_BIN" exec-out screencap -p > "$output/gemini_home_1080x2400.png" || return "$EXIT_FAIL_EVIDENCE"
  gemini_v2_write_device_profile \
    api28_1080x2400 \
    1080x2400 \
    "$output/gemini_home_1080x2400.png" \
    "$bounds_2400" false || return "$EXIT_FAIL_EVIDENCE"

  "$YUJIAN_ADB_BIN" shell wm size 1080x2340 > "$output/1080x2340_wm_size.log" 2>&1 || return "$EXIT_BLOCKED_INFRA"
  if ! gemini_v2_verify_display_profile 1080x2340 "$output"; then
    runtime_set_failure "EMULATOR_PROFILE" "API28_DISPLAY_PROFILE_UNAVAILABLE_EXPECTED_1080X2340"
    return "$EXIT_BLOCKED_INFRA"
  fi
  "$YUJIAN_ADB_BIN" shell am force-stop "$app_package"
  "$YUJIAN_ADB_BIN" shell monkey -p "$app_package" -c android.intent.category.LAUNCHER 1 >/dev/null
  gemini_v2_wait_for_app 1080x2340 || {
    runtime_set_failure "EVIDENCE" "GEMINI_HOME_API28_DID_NOT_RENDER_1080X2340"
    return "$EXIT_FAIL_EVIDENCE"
  }
  local bounds_2340
  bounds_2340="$(gemini_v2_wait_for_reference_home api28_1080x2340)" || {
    runtime_set_failure "EVIDENCE" "GEMINI_REFERENCE_HOME_DATA_OR_ROUTE_NOT_VERIFIED_1080X2340"
    return "$EXIT_FAIL_EVIDENCE"
  }
  "$YUJIAN_ADB_BIN" exec-out screencap -p > "$output/gemini_home_1080x2340.png" || return "$EXIT_FAIL_EVIDENCE"
  gemini_v2_write_device_profile \
    api28_1080x2340 \
    1080x2340 \
    "$output/gemini_home_1080x2340.png" \
    "$bounds_2340" true || return "$EXIT_FAIL_EVIDENCE"

  "$YUJIAN_ADB_BIN" shell wm size 720x1280 > "$output/720x1280_wm_size.log" 2>&1 || return "$EXIT_BLOCKED_INFRA"
  "$YUJIAN_ADB_BIN" shell wm density 320 > "$output/720x1280_wm_density.log" 2>&1 || return "$EXIT_BLOCKED_INFRA"
  if ! gemini_v2_verify_display_profile 720x1280 "$output"; then
    runtime_set_failure "EMULATOR_PROFILE" "API28_DISPLAY_PROFILE_UNAVAILABLE_EXPECTED_720X1280"
    return "$EXIT_BLOCKED_INFRA"
  fi
  "$YUJIAN_ADB_BIN" shell am force-stop "$app_package"
  "$YUJIAN_ADB_BIN" shell monkey -p "$app_package" -c android.intent.category.LAUNCHER 1 >/dev/null
  gemini_v2_wait_for_app 720x1280 || {
    runtime_set_failure "EVIDENCE" "GEMINI_HOME_API28_DID_NOT_RENDER_720X1280"
    return "$EXIT_FAIL_EVIDENCE"
  }
  local bounds_720
  bounds_720="$(gemini_v2_wait_for_reference_home api28_720x1280)" || {
    runtime_set_failure "EVIDENCE" "GEMINI_REFERENCE_HOME_DATA_OR_ROUTE_NOT_VERIFIED_720X1280"
    return "$EXIT_FAIL_EVIDENCE"
  }
  "$YUJIAN_ADB_BIN" exec-out screencap -p > "$output/gemini_home_720x1280.png" || return "$EXIT_FAIL_EVIDENCE"
  gemini_v2_write_device_profile \
    api28_720x1280 \
    720x1280 \
    "$output/gemini_home_720x1280.png" \
    "$bounds_720" true || return "$EXIT_FAIL_EVIDENCE"

  "$YUJIAN_ADB_BIN" shell wm size reset >/dev/null 2>&1 || true
  "$YUJIAN_ADB_BIN" shell wm density reset >/dev/null 2>&1 || true
  "$YUJIAN_ADB_BIN" shell settings put system font_scale 1.0 >/dev/null || true

  local compose_root="$YUJIAN_EVIDENCE_DIR/compose-simulation"
  if ! gemini_v2_pull_compose_evidence "$compose_root" "$output/compose_evidence_pull.log"; then
    runtime_set_failure "EVIDENCE" "GEMINI_COMPOSE_PROFILE_EVIDENCE_NOT_RETRIEVED"
    return "$EXIT_FAIL_EVIDENCE"
  fi
  if ! python3 "$SCRIPT_DIR/android_runtime/validate_kf00_visual_runtime_evidence.py" "$compose_root" \
      > "$output/gemini_required_reports_validation.log" 2>&1; then
    cat "$output/gemini_required_reports_validation.log" >&2
    runtime_set_failure "EVIDENCE" "GEMINI_REQUIRED_REPORT_VALIDATION_FAILED"
    return "$EXIT_FAIL_EVIDENCE"
  fi
  local repo_root="$(cd "$SCRIPT_DIR/.." && pwd)"
  local visual_dir="$output/visual-review"
  python3 "$SCRIPT_DIR/android_runtime/compare_kf00_frozen_visual.py" \
    --reference "$repo_root/design/high-fidelity/kf00-home-v2.1/previews/KF00_HOME_V2_1_1080x2400.png" \
    --production "$output/gemini_home_1080x2400.png" \
    --device-profile "$output/api28_1080x2400.json" \
    --hierarchy "$output/api28_1080x2400_bounds.json" \
    --layout "$repo_root/design/high-fidelity/kf00-home-v2.1/design/kf00_layout.json" \
    --compose-screenshot "$compose_root/compose-simulation/360x800-font-1.png" \
    --compose-profile "$compose_root/compose-simulation/360x800-font-1.json" \
    --output-dir "$visual_dir" || {
      runtime_set_failure "EVIDENCE" "KF00_FROZEN_SCREEN_COMPARISON_FAILED"
      return "$EXIT_FAIL_EVIDENCE"
    }
  local report="$YUJIAN_EVIDENCE_DIR/Gemini_NH01_Responsive_Runtime_Report_V3.json"
  python3 - "$report" "$BUILD_SHA" "$bounds_2400" "$bounds_2340" "$bounds_720" \
    "$compose_root/compose-simulation/gemini_responsive_compose_report.json" "$visual_dir/geometry.json" <<'PY'
import json, pathlib, sys
output, source_sha, bounds_2400, bounds_2340, bounds_720, compose_report_path, visual_geometry_path = sys.argv[1:]
compose_report = json.loads(pathlib.Path(compose_report_path).read_text(encoding="utf-8"))
visual_geometry = json.loads(pathlib.Path(visual_geometry_path).read_text(encoding="utf-8"))
payload = {
    "schema": "NH01_GEMINI_RESPONSIVE_RUNTIME_REPORT_V3",
    "source_commit": source_sha,
    "physical_device_profiles": [
        {"profile": "API28_1080x2400", "execution_mode": "ANDROID_DEVICE_RUNTIME", "status": "CAPTURED", "display_size_override": False, "bounds_status": bounds_2400},
        {"profile": "API28_1080x2340", "execution_mode": "ANDROID_DEVICE_RUNTIME", "status": "CAPTURED", "display_size_override": True, "bounds_status": bounds_2340},
        {"profile": "API28_720x1280", "execution_mode": "ANDROID_EMULATOR_DISPLAY_OVERRIDE", "status": "CAPTURED", "display_size_override": True, "density_dpi": 320, "bounds_status": bounds_720},
    ],
    "compose_constraint_simulation": {
        "report": "compose-simulation/compose-simulation/gemini_responsive_compose_report.json",
        "status": "PASS",
        "profiles": compose_report["profile_count"],
        "required_viewport_matrix_dp": compose_report["required_viewport_matrix_dp"],
        "required_font_scales": compose_report["required_font_scales"],
        "execution_mode": compose_report["mode"],
    },
    "avatar_transitions": {"report": "compose-simulation/avatar/gemini_avatar_transition_report.json", "status": "PASS"},
    "finite_carousel": {"report": "compose-simulation/compose-simulation/carousel/gemini_catch_carousel_count_report.json", "status": "PASS", "cases": [0, 1, 2, 3, 10]},
    "reference_business_fixture": {"species_count": 3, "catch_count": 3, "record_days": 1, "species_name": "草鱼", "length_cm": 42.6, "weight_kg": 1.28, "location": "浙江 · 千岛湖", "fish_photo_source": "home_normal/fish_record/sample_recent_catch.jpg", "fish_photo_usage": "TEST_FIXTURE_ONLY", "production_fish_photo_source": "FishRecord.photoUri"},
    "physical_screenshot_business_state_verified_by": "Android UIAutomator hierarchy text on all three captures",
    "frozen_visual_comparison": {
        "status": visual_geometry["status"],
        "reference_sha256": visual_geometry["reference"]["sha256"],
        "production_sha256": visual_geometry["native_runtime"]["sha256"],
        "overlay": "android-device/visual-review/overlay.png",
        "diff": "android-device/visual-review/diff.png",
        "geometry": "android-device/visual-review/geometry.json",
        "pixel_difference": visual_geometry["native_visual_diff"],
        "human_visual_review": "PENDING_SEPARATE_REVIEW",
    },
    "frozen_pixel_parity": "MEASURED_FULL_FRAME_UNMASKED",
    "visual_review": "PENDING_SEPARATE_REVIEW",
}
pathlib.Path(output).write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
PY

  runtime_set_failure "" ""
  return "$EXIT_PASS"
}
