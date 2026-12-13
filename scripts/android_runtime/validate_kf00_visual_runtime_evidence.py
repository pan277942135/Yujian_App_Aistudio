#!/usr/bin/env python3
"""Fail closed when KF00 responsive, avatar, or runtime screenshot evidence is incomplete."""

from __future__ import annotations

import json
import sys
from pathlib import Path

from PIL import Image


REQUIRED_VIEWPORTS = (
    "320x568",
    "360x640",
    "360x720",
    "360x800",
    "393x873",
    "412x915",
    "480x960",
    "600x960",
)
REQUIRED_SCALES = ((1.0, "1"), (1.15, "1_15"))
EXPECTED_NH07_SHA256 = "b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2"


def fail(message: str) -> None:
    raise SystemExit(f"KF00_RUNTIME_EVIDENCE_FAIL: {message}")


def read_json(path: Path) -> dict:
    if not path.is_file():
        fail(f"missing report: {path}")
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        fail(f"invalid JSON {path}: {error}")


def required_profile_names() -> set[str]:
    return {
        f"{viewport}-font-{scale_token}"
        for viewport in REQUIRED_VIEWPORTS
        for _, scale_token in REQUIRED_SCALES
    }


def validate_profiles(compose_dir: Path, report: dict) -> int:
    if report.get("schema") != "NH01_GEMINI_RESPONSIVE_COMPOSE_REPORT_V3":
        fail("unexpected Compose report schema")
    if report.get("page_visual_authority") != "KF00 V2.1":
        fail("Compose report is not bound to KF00 V2.1")
    if report.get("mode") != "COMPOSE_CONSTRAINT_SIMULATION":
        fail("responsive report must identify its execution mode")
    if report.get("device_capture") != "NOT_RUN_BY_THIS_TEST":
        fail("Compose simulation must not be mislabeled as device capture")
    if report.get("required_viewport_matrix_dp") != list(REQUIRED_VIEWPORTS):
        fail("required eight viewport matrix differs from contract")
    if report.get("required_font_scales") != [1, 1.15] and report.get("required_font_scales") != [1.0, 1.15]:
        fail("required font scales must be 1.0 and 1.15")
    if report.get("production_fish_photo_source") != "FishRecord.photoUri":
        fail("production fish photo source is not FishRecord.photoUri")
    if report.get("fish_photo_usage") != "TEST_FIXTURE_ONLY":
        fail("test fish photo is not explicitly marked as a fixture")
    if report.get("fish_photo_render_mode") != "CONTAIN_FULL_ORIGINAL_FISH":
        fail("fish photo contract does not preserve the full original fish")

    profiles = report.get("profiles")
    if not isinstance(profiles, list):
        fail("profiles must be a JSON array")
    if report.get("profile_count") != len(profiles):
        fail("profile_count does not match the collected profiles")
    if len(profiles) < 32:
        fail(f"expected 32 responsive and stress profiles; received {len(profiles)}")

    by_name: dict[str, dict] = {}
    for profile in profiles:
        name = profile.get("profile")
        if not isinstance(name, str) or name in by_name:
            fail(f"missing or duplicate profile name: {name!r}")
        by_name[name] = profile
        if profile.get("status") != "PASS":
            fail(f"profile did not pass: {name}")
        if profile.get("mode") != "COMPOSE_CONSTRAINT_SIMULATION":
            fail(f"profile has an unexpected mode: {name}")

        window = profile.get("window_dp")
        if not isinstance(window, list) or len(window) != 2:
            fail(f"missing window geometry: {name}")
        width, height = (int(window[0]), int(window[1]))
        screenshot_name = profile.get("screenshot")
        if not isinstance(screenshot_name, str) or Path(screenshot_name).name != screenshot_name:
            fail(f"invalid screenshot path: {name}")
        screenshot = compose_dir / screenshot_name
        profile_json = compose_dir / f"{name}.json"
        if not screenshot.is_file() or not profile_json.is_file():
            fail(f"profile screenshot or JSON is missing: {name}")
        try:
            with Image.open(screenshot) as image:
                if image.size != (width, height):
                    fail(f"profile screenshot dimensions differ from dp window: {name} {image.size} != {(width, height)}")
                image.verify()
        except OSError as error:
            fail(f"invalid profile screenshot {name}: {error}")

        dimensions = profile.get("screenshot_dimensions_px")
        if dimensions != [width, height]:
            fail(f"reported screenshot dimensions differ from profile window: {name}")
        interactions = profile.get("interactions", {})
        for action in ("guest_avatar_login", "camera_identify", "species_stats", "all_catches", "catch_record"):
            if interactions.get(action) != "PASS":
                fail(f"interaction {action} did not pass at {name}")
        if profile.get("camera_touch_target_min_dp", 0) < 48:
            fail(f"camera touch target is below 48dp: {name}")
        if profile.get("cta_camera_overlap") is not False:
            fail(f"CTA and camera overlap at {name}")

    missing = sorted(required_profile_names() - by_name.keys())
    if missing:
        fail(f"required 8-size / 2-font-scale profiles missing: {', '.join(missing)}")
    return len(profiles)


def validate_avatar(avatar_dir: Path) -> None:
    report = read_json(avatar_dir / "gemini_avatar_transition_report.json")
    expected = {
        "schema": "KF00_NH07_AVATAR_TRANSITION_REPORT_V1",
        "avatar_visual_source": "NH07_RUNTIME_RESOURCE",
        "nh07_runtime_sha256": EXPECTED_NH07_SHA256,
        "avatar_visual_crop": "FIT_PRESERVE_ALPHA_NO_ADDITIONAL_RING",
        "user_avatar_load": "PASS",
        "user_avatar_failure_fallback": "NH07_PASS",
        "guest_avatar_independent_asset": "PASS",
        "account_switch_clears_previous_avatar": "PASS",
        "logout_clears_previous_avatar": "PASS",
        "guest_click": "LOGIN_PASS",
        "signed_in_click": "PROFILE_PASS",
    }
    for key, value in expected.items():
        if report.get(key) != value:
            fail(f"avatar contract mismatch: {key}={report.get(key)!r}")
    for field in ("avatar_screenshot", "guest_screenshot"):
        name = report.get(field)
        if not isinstance(name, str) or Path(name).name != name or not (avatar_dir / name).is_file():
            fail(f"avatar screenshot missing: {field}")


def validate_carousel(compose_dir: Path) -> None:
    report = read_json(compose_dir / "carousel" / "gemini_catch_carousel_count_report.json")
    if report.get("schema") != "NH01_GEMINI_CAROUSEL_COUNT_REPORT_V3":
        fail("unexpected carousel report schema")
    if report.get("insert_keeps_selected_catch_id") != "PASS":
        fail("carousel insertion did not preserve selected catch")
    if report.get("delete_keeps_selection_on_live_id") != "PASS":
        fail("carousel deletion did not select an existing catch")
    cases = report.get("count_cases", [])
    if {case.get("catch_count") for case in cases} != {0, 1, 2, 3, 10}:
        fail("carousel 0/1/2/3/10-record coverage is incomplete")
    for case in cases:
        catch_count = case.get("catch_count")
        if catch_count == 0:
            if case.get("page_count") != 0 or case.get("interaction") != "EMPTY_STATE_PASS":
                fail("zero-catch carousel did not report the finite empty-state contract")
            if case.get("current_catch_id") is not None:
                fail("zero-catch carousel unexpectedly selected a catch")
            continue
        if case.get("click_mapping") != "PASS" or case.get("finite_previous_next_mapping") != "PASS":
            fail(f"carousel mapping failed for count={catch_count}")


def main() -> None:
    if len(sys.argv) != 2:
        fail("usage: validate_kf00_visual_runtime_evidence.py <compose-evidence-root>")
    root = Path(sys.argv[1])
    compose_dir = root / "compose-simulation"
    report = read_json(compose_dir / "gemini_responsive_compose_report.json")
    profile_count = validate_profiles(compose_dir, report)
    validate_avatar(root / "avatar")
    validate_carousel(compose_dir)
    print(
        "KF00_RUNTIME_EVIDENCE_PASS "
        f"required_viewports={len(REQUIRED_VIEWPORTS)} font_scales={len(REQUIRED_SCALES)} "
        f"profiles={profile_count} nh07_sha256={EXPECTED_NH07_SHA256}"
    )


if __name__ == "__main__":
    main()
