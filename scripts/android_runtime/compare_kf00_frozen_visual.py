#!/usr/bin/env python3
"""Create exact-canvas KF00 frozen-master visual evidence from runtime captures."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
from pathlib import Path

from PIL import Image, ImageChops, ImageEnhance, ImageStat


EXPECTED_REFERENCE_SHA256 = "9ee56a37fc5638c8c758caff0d10bf9a8a3cfda70c4ab6235080cc40eb66a72a"
EXPECTED_CANVAS_PX = (1080, 2400)
EXPECTED_CANVAS_DP = (360, 800)
EXPECTED_DENSITY_DPI = 480
TEXT_HINTS = ("最近鱼获", "全部", "拍照识鱼", "记录下一条鱼", "草鱼", "42.6 cm", "1.28 kg", "浙江")


def fail(message: str) -> None:
    raise SystemExit(f"KF00_FROZEN_VISUAL_COMPARE_FAIL: {message}")


def read_json(path: Path) -> dict:
    if not path.is_file():
        fail(f"missing JSON evidence: {path}")
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        fail(f"invalid JSON evidence {path}: {error}")


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def png(path: Path) -> Image.Image:
    try:
        image = Image.open(path)
        image.verify()
        return Image.open(path).convert("RGB")
    except OSError as error:
        fail(f"invalid PNG {path}: {error}")


def pixel_metrics(reference: Image.Image, production: Image.Image) -> dict:
    diff = ImageChops.difference(reference, production)
    stats = ImageStat.Stat(diff)
    red, green, blue = diff.split()
    max_difference = ImageChops.lighter(ImageChops.lighter(red, green), blue)
    changed = sum(max_difference.histogram()[9:])
    bbox = diff.getbbox()
    return {
        "mean_absolute_difference_rgb": [round(value, 4) for value in stats.mean],
        "rms_difference_rgb": [round(value, 4) for value in stats.rms],
        "changed_pixel_threshold_8_fraction": round(changed / max(1, reference.width * reference.height), 8),
        "difference_bounds_px": list(bbox) if bbox else None,
        "masking": "NONE_FULL_FRAME",
    }


def parse_bounds(value: str) -> list[int] | None:
    match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", value or "")
    return [int(part) for part in match.groups()] if match else None


def observed_text_bounds(hierarchy: dict) -> list[dict]:
    nodes = hierarchy.get("nodes", [])
    results = []
    for node in nodes:
        text = str(node.get("text", "")).strip()
        bounds = parse_bounds(str(node.get("bounds_px", "")))
        if not text or bounds is None or not any(hint in text for hint in TEXT_HINTS):
            continue
        results.append({
            "text": text,
            "bounds_px_ltrb": bounds,
            "bounds_dp_ltrb": [round(value / 3, 3) for value in bounds],
        })
    return results


def layout_bounds(layout: dict) -> list[dict]:
    result = []
    for element in layout.get("elements", []):
        bounds = element.get("bounds_dp")
        if isinstance(bounds, list) and len(bounds) == 4:
            result.append({"id": element.get("id"), "bounds_dp_xywh": bounds})
    return result


def validate_runtime_profile(profile: dict, production_path: Path, hierarchy: dict) -> None:
    if profile.get("profile_id") != "api28_1080x2400":
        fail("runtime profile is not the exact 1080x2400 KF00 profile")
    if profile.get("execution_mode") != "ANDROID_DEVICE_RUNTIME" or profile.get("status") != "CAPTURED":
        fail("production screenshot was not captured by Android runtime")
    if profile.get("source_commit") in (None, "", "unknown"):
        fail("runtime profile has no source commit")
    if profile.get("display_size_override") is not False:
        fail("exact 1080x2400 capture used a display-size override")
    if profile.get("density_dpi") != EXPECTED_DENSITY_DPI:
        fail(f"expected density {EXPECTED_DENSITY_DPI}, got {profile.get('density_dpi')!r}")
    if profile.get("font_scale") != 1.0:
        fail(f"expected font scale 1.0, got {profile.get('font_scale')!r}")
    wm = str(profile.get("reported_wm_size", ""))
    if "Physical size: 1080x2400" not in wm or "Override size:" in wm:
        fail(f"wm size is not an unmodified 1080x2400 display: {wm!r}")
    screenshot = profile.get("screenshot", {})
    if screenshot.get("dimensions_px") != list(EXPECTED_CANVAS_PX):
        fail("runtime metadata screenshot dimensions are not 1080x2400")
    if screenshot.get("sha256") != sha256(production_path):
        fail("runtime profile screenshot hash does not match captured PNG")
    if hierarchy.get("status") != "CAPTURED":
        fail("runtime UIAutomator hierarchy was not captured")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--production", type=Path, required=True)
    parser.add_argument("--device-profile", type=Path, required=True)
    parser.add_argument("--hierarchy", type=Path, required=True)
    parser.add_argument("--layout", type=Path, required=True)
    parser.add_argument("--compose-screenshot", type=Path, required=True)
    parser.add_argument("--compose-profile", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args()

    if not args.reference.is_file() or sha256(args.reference) != EXPECTED_REFERENCE_SHA256:
        fail("frozen KF00 reference image is missing or its SHA256 changed")
    layout = read_json(args.layout)
    if layout.get("id") != "KF00_HOME_V2_1" or layout.get("design_canvas_px") != list(EXPECTED_CANVAS_PX):
        fail("KF00 layout contract does not declare the 1080x2400 canvas")
    if layout.get("reference_dp") != list(EXPECTED_CANVAS_DP) or layout.get("export_scale") != 3:
        fail("KF00 design reference must be 360x800dp at 3x")
    profile = read_json(args.device_profile)
    hierarchy = read_json(args.hierarchy)
    validate_runtime_profile(profile, args.production, hierarchy)

    master = png(args.reference)
    production = png(args.production)
    if master.size != EXPECTED_CANVAS_PX or production.size != EXPECTED_CANVAS_PX:
        fail(f"native reference and production must both be 1080x2400, got {master.size} and {production.size}")

    compose_profile = read_json(args.compose_profile)
    if compose_profile.get("profile") != "360x800-font-1" or compose_profile.get("status") != "PASS":
        fail("responsive baseline profile is not the passing 360x800dp / fontScale 1.0 profile")
    if compose_profile.get("mode") != "COMPOSE_CONSTRAINT_SIMULATION" or compose_profile.get("window_dp") != [360, 800]:
        fail("responsive baseline must remain explicitly identified as a Compose constraint simulation")
    compose_image = png(args.compose_screenshot)
    if compose_image.size != EXPECTED_CANVAS_DP:
        fail(f"responsive Compose screenshot must be 360x800 px at density 1, got {compose_image.size}")

    output_dir = args.output_dir
    output_dir.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(args.reference, output_dir / "master.png")
    shutil.copyfile(args.production, output_dir / "production.png")

    overlay = Image.blend(master, production, 0.5)
    diff = ImageEnhance.Contrast(ImageChops.difference(master, production)).enhance(4)
    overlay.save(output_dir / "overlay.png")
    diff.save(output_dir / "diff.png")
    native_metrics = pixel_metrics(master, production)

    compose_dir = output_dir / "compose-360x800"
    compose_dir.mkdir(parents=True, exist_ok=True)
    master_compose = master.resize(EXPECTED_CANVAS_DP, Image.Resampling.LANCZOS)
    compose_overlay = Image.blend(master_compose, compose_image, 0.5)
    compose_diff = ImageEnhance.Contrast(ImageChops.difference(master_compose, compose_image)).enhance(4)
    master_compose.save(compose_dir / "master.png")
    compose_image.save(compose_dir / "production.png")
    compose_overlay.save(compose_dir / "overlay.png")
    compose_diff.save(compose_dir / "diff.png")
    compose_metrics = pixel_metrics(master_compose, compose_image)

    geometry = {
        "schema": "KF00_FROZEN_VISUAL_GEOMETRY_V1",
        "status": "PASS_CANVAS_AND_EVIDENCE",
        "reference": {
            "path": args.reference.name,
            "sha256": sha256(args.reference),
            "dimensions_px": list(master.size),
            "canvas_dp": list(EXPECTED_CANVAS_DP),
        },
        "native_runtime": {
            "profile_id": profile["profile_id"],
            "source_commit": profile["source_commit"],
            "apk_sha256": profile["apk_sha256"],
            "screenshot": args.production.name,
            "sha256": sha256(args.production),
            "dimensions_px": list(production.size),
            "density_dpi": profile["density_dpi"],
            "font_scale": profile["font_scale"],
            "reported_wm_size": profile["reported_wm_size"],
        },
        "canvas_alignment": {
            "status": "PASS",
            "reference_px": list(master.size),
            "production_px": list(production.size),
            "reference_dp": list(EXPECTED_CANVAS_DP),
            "production_dp": [production.width / 3, production.height / 3],
            "pixel_scale": 1,
            "resized_or_cropped": False,
        },
        "reference_component_bounds": layout_bounds(layout),
        "native_runtime_text_bounds": observed_text_bounds(hierarchy),
        "responsive_compose_profile": {
            "profile": compose_profile["profile"],
            "execution_mode": compose_profile["mode"],
            "screenshot_dimensions_px": compose_profile.get("screenshot_dimensions_px"),
            "bounds_dp": compose_profile.get("bounds_dp"),
            "evidence": "compose-360x800/production.png",
            "overlay": "compose-360x800/overlay.png",
            "diff": "compose-360x800/diff.png",
            "pixel_difference": compose_metrics,
        },
        "native_visual_diff": native_metrics,
        "dynamic_regions": [
            "L03 avatar may vary by REAL/DEFAULT/LOADING/FAILURE/GUEST state",
            "L06 and L07 fish photos are runtime user media or explicit placeholders",
            "L12 Orb may have a frame-dependent runtime shimmer",
        ],
        "dynamic_regions_masked": False,
        "review_status": "PENDING_MANUAL_REVIEW",
        "files": {
            "master": "master.png",
            "production": "production.png",
            "overlay": "overlay.png",
            "diff": "diff.png",
            "geometry": "geometry.json",
        },
    }
    (output_dir / "geometry.json").write_text(json.dumps(geometry, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "status": geometry["status"],
        "reference_sha256": geometry["reference"]["sha256"],
        "production_sha256": geometry["native_runtime"]["sha256"],
        "canvas_alignment": geometry["canvas_alignment"],
        "native_visual_diff": native_metrics,
        "responsive_compose_diff": compose_metrics,
        "review_status": geometry["review_status"],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
