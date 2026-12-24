#!/usr/bin/env python3
"""Android-only P0 verifier for Empty Home V2.  V1 verifier is intentionally untouched."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import struct
import subprocess
import sys
import zlib
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
FEATURE = ROOT / "design/pages/home/empty_home"
CANONICAL = FEATURE / "shared/contracts"
RUNTIME = ROOT / "app/src/main/assets/empty_home_runtime_v2"
# Approved V2.2 amendment: one ripple group, three 3.6s waves, event-gated bobber haptics.
REQUIRED = {
    "static/scene_base.webp",
    "dynamic/cloud.png", "dynamic/sun_beam_mask.png", "dynamic/particle_mask.png",
    "dynamic/rod.png", "dynamic/line.png", "dynamic/bobber.png", "dynamic/bobber_reflection.png", "dynamic/ripple_mask.png",
    "camera/camera_button_base.png", "camera/camera_gold_rim_mask.png", "camera/camera_breath_glow.png",
    "config/runtime_manifest.json", "config/authority_manifest.json", "config/layer_contract.json",
    "config/anchor_contract.json", "config/responsive_mapping_contract.json",
    "config/motion_contract.json", "config/haptic_contract.json", "config/hero_asset_contract.json",
    "config/w5_runtime_candidate_geometry.json",
}
FORBIDDEN = ("proof", "preview", "validation", ".mp4", ".gif", "frozen", "source")

# Frozen R21.2 V8 Empty Home runtime assets from Yujian_R212_V8.zip (reference/assets.csv).
R212_DAWN_DIR = Path("app/src/main/assets/r212_dawn")
R212_FORBIDDEN_TOKENS = FORBIDDEN + (".html", ".zip", ".htm")
R212_DAWN_ASSETS: dict[str, dict[str, object]] = {
    "r212_lake.png": {
        "width": 841,
        "height": 1870,
        "size": 1844126,
        "color_type": 2,  # RGB
        "sha256": "d0286b4899bf394091c68b628ac33025b2d1090cbff9ce9ed1acf8249c2d1f3e",
    },
    "r212_lake_caustic.png": {
        "width": 841,
        "height": 1870,
        "size": 98151,
        "color_type": 6,  # RGBA
        "sha256": "591027507b5278aeb2eec2ceec3faca4c5c96e98ddb90c9b17fc3f6fce0a838f",
    },
    "r212_mist_0.png": {
        "width": 432,
        "height": 104,
        "size": 23768,
        "color_type": 6,
        "sha256": "c2ab65096fa043dcf6ba3646142b513c9b35f9713e12bb56b777ce73eecbca2d",
    },
    "r212_mist_1.png": {
        "width": 432,
        "height": 104,
        "size": 23398,
        "color_type": 6,
        "sha256": "c3487ff86e0ccd705e6ec404343322143c57bd5f7e8cb4c0689f70efe688badf",
    },
    "r212_mist_2.png": {
        "width": 432,
        "height": 104,
        "size": 23772,
        "color_type": 6,
        "sha256": "0545e69ddd989064300173d904fef3b8c6c64761883774b61b62594158e7bcb7",
    },
    "r212_patch.png": {
        "width": 47,
        "height": 213,
        "size": 12777,
        "color_type": 6,
        "sha256": "f2422b1b5b061de74336713463ebbfb57ab14086d1a69aa851a3d87260d8c244",
    },
    "r212_reflection.png": {
        "width": 47,
        "height": 102,
        "size": 3226,
        "color_type": 6,
        "sha256": "65129540edc38248fc1117e2bec2be2843a8d19a02de8b4ac57779b4e62f2740",
    },
    "r212_stem.png": {
        "width": 47,
        "height": 112,
        "size": 3279,
        "color_type": 6,
        "sha256": "c6b1ebcf978865218da4429e0eb020d9e39985da55c1414dacba34ebf107cdfe",
    },
    "r212_title.png": {
        "width": 1774,
        "height": 887,
        "size": 421587,
        "color_type": 6,
        "sha256": "f4d40c269e4e3712388c815ffed91b19aca8ea31a0e37b80c95cda82a84034f7",
    },
}


def load(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def clean_tracked_blob_bytes(path: Path) -> bytes | None:
    """Read raw Git bytes only for a clean, unstaged repository path.

    Contract pins name Git blobs.  This keeps Windows line-ending filters from
    changing a clean text contract's SHA while preserving fail-closed behavior
    for modified or staged content.
    """
    try:
        relative = path.resolve().relative_to(ROOT.resolve()).as_posix()
    except ValueError:
        return None
    try:
        worktree_clean = subprocess.run(
            ["git", "diff", "--quiet", "--no-ext-diff", "--", relative],
            cwd=ROOT,
            check=False,
        ).returncode == 0
        index_clean = subprocess.run(
            ["git", "diff", "--cached", "--quiet", "--no-ext-diff", "--", relative],
            cwd=ROOT,
            check=False,
        ).returncode == 0
        if not (worktree_clean and index_clean):
            return None
        process = subprocess.Popen(
            ["git", "cat-file", "blob", f":{relative}"],
            cwd=ROOT,
            stdout=subprocess.PIPE,
            stderr=subprocess.DEVNULL,
        )
    except OSError:
        return None
    assert process.stdout is not None
    content = process.stdout.read()
    process.stdout.close()
    return content if process.wait() == 0 else None


def digest(path: Path) -> str:
    return hashlib.sha256(clean_tracked_blob_bytes(path) or path.read_bytes()).hexdigest()


def png_dimensions(path: Path) -> tuple[int, int]:
    with path.open("rb") as stream:
        if stream.read(8) != b"\x89PNG\r\n\x1a\n":
            raise AssertionError(f"not PNG: {path}")
        length = struct.unpack(">I", stream.read(4))[0]
        if stream.read(4) != b"IHDR" or length < 8:
            raise AssertionError(f"invalid PNG header: {path}")
        return struct.unpack(">II", stream.read(8))


def fail(errors: list[str], message: str) -> None:
    errors.append(message)


def validate_png_stream(path: Path) -> tuple[int, int, int, int]:
    """Validate full PNG chunk structure, CRC32s, and zlib IDAT scanline payload."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise AssertionError(f"not PNG: {path}")
    pos = 8
    width = height = bit_depth = color_type = 0
    saw_ihdr = False
    saw_iend = False
    idat = bytearray()
    while pos < len(data):
        if pos + 8 > len(data):
            raise AssertionError(f"truncated PNG chunk header: {path}")
        length = struct.unpack(">I", data[pos:pos + 4])[0]
        chunk_type = data[pos + 4:pos + 8]
        chunk_start = pos + 8
        chunk_end = chunk_start + length
        crc_end = chunk_end + 4
        if crc_end > len(data):
            raise AssertionError(f"truncated PNG chunk {chunk_type!r}: {path}")
        payload = data[chunk_start:chunk_end]
        expected_crc = struct.unpack(">I", data[chunk_end:crc_end])[0]
        actual_crc = zlib.crc32(chunk_type + payload) & 0xFFFFFFFF
        if actual_crc != expected_crc:
            raise AssertionError(f"PNG CRC mismatch in {chunk_type!r}: {path}")
        if chunk_type == b"IHDR":
            if saw_ihdr or length != 13:
                raise AssertionError(f"invalid IHDR chunk: {path}")
            width, height, bit_depth, color_type = struct.unpack(">IIBB", payload[:10])
            compression, filter_method, interlace = struct.unpack(">BBB", payload[10:13])
            if compression != 0 or filter_method != 0 or interlace != 0:
                raise AssertionError(f"unsupported PNG encoding parameters: {path}")
            saw_ihdr = True
        elif chunk_type == b"IDAT":
            idat.extend(payload)
        elif chunk_type == b"IEND":
            if length != 0:
                raise AssertionError(f"invalid IEND chunk: {path}")
            saw_iend = True
            pos = crc_end
            break
        pos = crc_end
    if not saw_ihdr or not saw_iend or not idat:
        raise AssertionError(f"incomplete PNG structure: {path}")
    if pos != len(data):
        raise AssertionError(f"trailing bytes after PNG IEND: {path}")
    channels = {0: 1, 2: 3, 4: 2, 6: 4}.get(color_type)
    if channels is None or bit_depth != 8:
        raise AssertionError(f"unsupported PNG bit_depth={bit_depth} color_type={color_type}: {path}")
    raw = zlib.decompress(bytes(idat))
    expected_len = height * (1 + width * channels)
    if len(raw) != expected_len:
        raise AssertionError(f"PNG decoded payload size mismatch ({len(raw)} != {expected_len}): {path}")
    return width, height, bit_depth, color_type


def verify_r212_v8_empty_home(root: Path, errors: list[str]) -> dict[str, object]:
    """Validate V8 R21.2 dawn empty-home assets and live HomeScreen -> R212DawnEmptyHome -> R212DawnAssets binding."""
    dawn_dir = root / R212_DAWN_DIR
    if not dawn_dir.is_dir():
        fail(errors, f"missing V8 dawn asset directory: {R212_DAWN_DIR.as_posix()}")
        return {"verified_assets": 0, "status": "FAIL"}

    present_files = sorted(p.relative_to(dawn_dir).as_posix() for p in dawn_dir.rglob("*") if p.is_file())
    forbidden = [p for p in present_files if any(token in p.lower() for token in R212_FORBIDDEN_TOKENS)]
    if forbidden:
        fail(errors, "forbidden R21.2 dawn payloads: " + ", ".join(forbidden))
    unexpected = sorted(set(present_files) - set(R212_DAWN_ASSETS))
    if unexpected:
        fail(errors, "unexpected R21.2 dawn files: " + ", ".join(unexpected))

    verified_count = 0
    for filename, spec in sorted(R212_DAWN_ASSETS.items()):
        asset_path = dawn_dir / filename
        if not asset_path.is_file():
            fail(errors, f"missing R21.2 dawn asset: {filename}")
            continue
        raw_bytes = asset_path.read_bytes()
        if len(raw_bytes) != spec["size"]:
            fail(errors, f"R21.2 dawn asset byte size mismatch: {filename} ({len(raw_bytes)} != {spec['size']})")
        actual_sha = hashlib.sha256(raw_bytes).hexdigest()
        if actual_sha != spec["sha256"]:
            fail(errors, f"R21.2 dawn asset SHA256 mismatch: {filename} ({actual_sha} != {spec['sha256']})")
        try:
            width, height, bit_depth, color_type = validate_png_stream(asset_path)
            if (width, height) != (spec["width"], spec["height"]):
                fail(errors, f"R21.2 dawn asset dimensions mismatch: {filename} ({width}x{height} != {spec['width']}x{spec['height']})")
            if color_type != spec["color_type"] or bit_depth != 8:
                fail(errors, f"R21.2 dawn asset format mismatch: {filename} (bd={bit_depth} ct={color_type})")
            else:
                verified_count += 1
        except (OSError, AssertionError, zlib.error, struct.error) as exc:
            fail(errors, f"R21.2 dawn asset PNG integrity failed ({filename}): {exc}")

    home_screen_path = root / "app/src/main/java/com/yujian/ai/ui/screens/HomeScreen.kt"
    dawn_ui_path = root / "app/src/main/java/com/yujian/ai/ui/home/dawn/R212DawnEmptyHome.kt"
    dawn_assets_path = root / "app/src/main/java/com/yujian/ai/ui/home/dawn/R212DawnAssets.kt"
    app_entry_path = root / "app/src/main/java/com/yujian/ai/YujianApp.kt"
    for req_path in (home_screen_path, dawn_ui_path, dawn_assets_path, app_entry_path):
        if not req_path.is_file():
            fail(errors, f"missing V8 empty-home production source: {req_path.relative_to(root).as_posix()}")
            return {"verified_assets": verified_count, "status": "FAIL"}

    home_screen = home_screen_path.read_text(encoding="utf-8")
    dawn_ui = dawn_ui_path.read_text(encoding="utf-8")
    dawn_assets = dawn_assets_path.read_text(encoding="utf-8")
    app_entry = app_entry_path.read_text(encoding="utf-8")

    # HomeScreen active routing and anti-regression checks
    if re.search(r"\bscaleX\b|\bscaleY\b|\brefX\s*\(|\brefY\s*\(", home_screen):
        fail(errors, "HomeScreen still contains independent X/Y reference scaling")
    if "ContentScale.FillBounds" in home_screen:
        fail(errors, "Empty Home Hero may not use ContentScale.FillBounds")
    if "painterResource(R.drawable.empty_home_title_v2)" in home_screen:
        fail(errors, "HomeScreen must not revert to legacy V2.2 empty_home_title_v2 Hero")
    if "HomeEmptyScene(" in home_screen:
        fail(errors, "HomeScreen must not revert to legacy V2.2 HomeEmptyScene")
    if "WebView" in home_screen or "WebView" in dawn_ui:
        fail(errors, "Empty Home must not embed WebView")
    if not re.search(r"if\s*\(\s*showEmptyState\s*\)\s*\{[\s\S]*?R212DawnEmptyHome\(", home_screen):
        fail(errors, "HomeScreen must route showEmptyState to R212DawnEmptyHome")
    if not re.search(r"else\s+if\s*\(\s*isResolving\s*&&\s*recentCatches\.isEmpty\(\)\s*\)", home_screen):
        fail(errors, "HomeScreen must keep unresolved loading/error guard separate from empty home")

    # YujianApp real-empty-archive gating and camera/album entry wiring
    if "resolveHomeState(catchesState.catches, catchesState.resolved)" not in app_entry:
        fail(errors, "YujianApp must resolve Home state strictly from catches archive and resolved flag")
    if "val showEmpty = resolvedHomeState == HomeState.EMPTY" not in app_entry:
        fail(errors, "YujianApp must gate showEmpty solely on HomeState.EMPTY")
    if "showEmptyState = showEmpty" not in app_entry or "isResolving = resolvedHomeState == null" not in app_entry:
        fail(errors, "YujianApp must pass showEmptyState and isResolving explicitly to HomeScreen")
    if "onIdentify = { enterCapture() }" not in app_entry or "onAlbumClick = { enterCapture(openGallery = true) }" not in app_entry:
        fail(errors, "YujianApp must wire both camera and album entries from HomeScreen")

    # R212DawnEmptyHome geometry, title ContentScale.Fit, dynamic float, and controls
    for marker, reason in (
        ("const val CANVAS_W = 841f", "R212DawnMath.CANVAS_W must equal frozen 841f"),
        ("const val CANVAS_H = 1870f", "R212DawnMath.CANVAS_H must equal frozen 1870f"),
        ("const val FLOAT_PIVOT_X = 629.5f", "R212DawnMath.FLOAT_PIVOT_X must equal frozen 629.5f"),
        ("const val FLOAT_PIVOT_Y = 1087f", "R212DawnMath.FLOAT_PIVOT_Y must equal frozen 1087f"),
        ("const val PATCH_ORIGIN_X = 606", "R212DawnMath.PATCH_ORIGIN_X must equal frozen 606"),
        ("const val PATCH_ORIGIN_Y = 976", "R212DawnMath.PATCH_ORIGIN_Y must equal frozen 976"),
        ("const val TITLE_W = 616f", "R212DawnMath.TITLE_W must equal frozen 616f"),
        ("const val TITLE_H = 308f", "R212DawnMath.TITLE_H must equal frozen 308f"),
        ("const val RIPPLE_PERIOD_SEC = 3.62f", "R212DawnMath.RIPPLE_PERIOD_SEC must equal frozen 3.62f"),
        ("R212DawnMath.coverTransform(", "R212DawnEmptyHome must use shared coverTransform"),
        ("R212DawnMath.floatPose(", "R212DawnEmptyHome must drive independent dynamic float pose"),
        ("loaded.stem", "R212DawnEmptyHome must render dynamic bobber stem"),
        ("loaded.reflection", "R212DawnEmptyHome must render separate non-rigid reflection"),
        ("R212DawnMath.mistPosition(", "R212DawnEmptyHome must animate three mist layers"),
        ("R212DawnMath.ripple(", "R212DawnEmptyHome must render local bobber ripples"),
        ("R212DawnMath.SUN_FLECKS", "R212DawnEmptyHome must render 42 seeded sun flecks"),
        ("loaded.caustic", "R212DawnEmptyHome must render caustic layer"),
        ("motionState.reduceMotion", "R212DawnEmptyHome must honor reduceMotion"),
        ("HomeCameraButton(", "R212DawnEmptyHome must use unified HomeCameraButton"),
        ("fromEmptyHome = true", "R212DawnEmptyHome must mark shutter transition fromEmptyHome = true"),
        ("shadowStyle = R212CrystalShadowStyle.DAWN_LAKE", "R212DawnEmptyHome must use DAWN_LAKE crystal shadow"),
        ('testTag("r212-dawn-album-entry")', "R212DawnEmptyHome must expose independent album entry"),
        ("sizeIn(minWidth = 48.dp, minHeight = 48.dp)", "R212DawnEmptyHome album entry must meet 48dp touch target"),
    ):
        if marker not in dawn_ui:
            fail(errors, reason)
    if "ContentScale.FillBounds" in dawn_ui:
        fail(errors, "R212DawnEmptyHome must not use ContentScale.FillBounds")
    if not re.search(
        r"Image\([\s\S]*?loaded\.title\.asImageBitmap\(\)[\s\S]*?contentScale\s*=\s*ContentScale\.Fit[\s\S]*?testTag\(\"r212-dawn-title\"\)",
        dawn_ui,
    ):
        fail(errors, "R212DawnEmptyHome must render canonical r212_title.png with ContentScale.Fit and testTag r212-dawn-title")

    # R212DawnAssets loading and patch registration checks
    if 'private const val R212_ASSET_DIR = "r212_dawn"' not in dawn_assets:
        fail(errors, "R212DawnAssets must load from assets/r212_dawn")
    if "inScaled = false" not in dawn_assets or "Bitmap.Config.ARGB_8888" not in dawn_assets:
        fail(errors, "R212DawnAssets must decode unscaled ARGB_8888 bitmaps")
    for filename in sorted(R212_DAWN_ASSETS):
        if f'decode("{filename}")' not in dawn_assets:
            fail(errors, f"R212DawnAssets must decode frozen asset {filename}")
    if "R212DawnMath.PATCH_ORIGIN_X" not in dawn_assets or "R212DawnMath.PATCH_ORIGIN_Y" not in dawn_assets:
        fail(errors, "R212DawnAssets must composite patch at frozen PATCH_ORIGIN_X/Y")
    if "AquaWater.registerLake(lakePatched)" not in dawn_assets:
        fail(errors, "R212DawnAssets must register patched dawn lake plate with AquaWater")

    return {
        "verified_assets": verified_count,
        "expected_assets": len(R212_DAWN_ASSETS),
        "asset_dir": R212_DAWN_DIR.as_posix(),
        "status": "PASS" if not errors else "FAIL",
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--r212-only",
        action="store_true",
        help="Verify only active V8 R21.2 dawn empty-home assets and production bindings (for trimmed checkouts without design/).",
    )
    args = parser.parse_args(argv)
    errors: list[str] = []
    report: dict[str, object] = {"gate": "EMPTY_HOME_RUNTIME_V2", "errors": errors}
    r212_report = verify_r212_v8_empty_home(ROOT, errors)
    report["r212_v8"] = r212_report
    if args.r212_only:
        report["status"] = "PASS" if not errors else "FAIL"
        print(json.dumps(report, indent=2, ensure_ascii=False))
        return 0 if not errors else 1

    missing = sorted(item for item in REQUIRED if not (RUNTIME / item).is_file())
    if missing:
        fail(errors, "missing runtime assets: " + ", ".join(missing))
    forbidden = sorted(str(path.relative_to(RUNTIME)) for path in RUNTIME.rglob("*") if path.is_file() and any(token in path.name.lower() for token in FORBIDDEN))
    if forbidden:
        fail(errors, "forbidden runtime payloads: " + ", ".join(forbidden))
    if errors:
        report["status"] = "FAIL"
        print(json.dumps(report, indent=2, ensure_ascii=False))
        return 1

    runtime = load(RUNTIME / "config/runtime_manifest.json")
    design_runtime = load(CANONICAL / "runtime_manifest.json")
    anchors = load(RUNTIME / "config/anchor_contract.json")
    candidate_geometry = load(RUNTIME / "config/w5_runtime_candidate_geometry.json")
    motion = load(RUNTIME / "config/motion_contract.json")
    layers = load(RUNTIME / "config/layer_contract.json")
    haptic = load(RUNTIME / "config/haptic_contract.json")
    authority = load(CANONICAL / "authority_manifest.json")
    responsive = load(CANONICAL / "responsive_mapping_contract.json")

    # The design-side machine contracts are the sole visual authority. Packaged
    # Runtime copies must remain byte-semantically equal, including responsive
    # mapping, so local APK assets cannot drift into a second active authority.
    for name in ("anchor_contract.json", "responsive_mapping_contract.json", "layer_contract.json", "motion_contract.json", "haptic_contract.json", "hero_asset_contract.json"):
        canonical_contract = load(CANONICAL / name)
        packaged_contract = load(RUNTIME / "config" / name)
        if canonical_contract != packaged_contract:
            fail(errors, f"design and packaged Runtime contract diverge: {name}")
    if candidate_geometry != load(CANONICAL / "w5_runtime_candidate_geometry.json"):
        fail(errors, "design and packaged W5 candidate geometry diverge")

    if authority.get("authority_status") != "CURRENT":
        fail(errors, "authority manifest is not marked CURRENT")
    if authority.get("design_version") != "Empty_Home_Final_Design_V2" or authority.get("visual_revision") != "V2.2":
        fail(errors, "authority manifest must name the measured V2.2 Fishing Composition")
    if authority.get("contracts", {}).get("responsive_mapping") != "responsive_mapping_contract.json":
        fail(errors, "authority manifest does not register the responsive mapping contract")
    if authority.get("contracts", {}).get("hero_asset") != "hero_asset_contract.json":
        fail(errors, "authority manifest does not register the frozen Hero asset contract")
    if design_runtime != runtime:
        fail(errors, "design and packaged Runtime manifests diverge")
    if (
        candidate_geometry.get("status") != "USER_DIRECTED_CANDIDATE_DELTA_NOT_FROZEN"
        or candidate_geometry.get("source_mapping", {}).get("path") != "design/manager/empty_home_v22_component_mapping.json"
        or candidate_geometry.get("source_mapping", {}).get("sha256") != digest(ROOT / "design/manager/empty_home_v22_component_mapping.json")
        or candidate_geometry.get("runtime_verification") != "NOT_RUN"
    ):
        fail(errors, "W5 geometry must remain a source-backed, unfrozen candidate until native review")
    if candidate_geometry.get("bobber", {}).get("center_reference_px") != [531, 1161]:
        fail(errors, "W5 candidate bobber center must be [531, 1161]")
    if candidate_geometry.get("bobber", {}).get("bbox_reference_px") != {"x": 519, "y": 1122, "width": 24, "height": 78}:
        fail(errors, "W5 candidate bobber bbox must be [519, 1122, 24, 78]")
    if candidate_geometry.get("bobber", {}).get("water_contact_reference_px") != [531, 1195]:
        fail(errors, "W5 candidate contact must be [531, 1195]")
    if candidate_geometry.get("ripple", {}).get("center_reference_px") != [531, 1195]:
        fail(errors, "W5 candidate ripple center must match the water contact")
    if candidate_geometry.get("line", {}).get("control_points_reference_px") != [[390, 1184], [531, 1086]]:
        fail(errors, "W5 candidate fishing-line curve differs from the mapped candidate")
    if candidate_geometry.get("responsive_transform", "").find("sceneTransform") < 0:
        fail(errors, "W5 candidate must preserve the existing responsive sceneTransform")
    layer_candidate = layers.get("runtime_candidate_geometry", {})
    if layer_candidate.get("status") != candidate_geometry.get("status") or layer_candidate.get("canonical_anchor_contract") != "UNCHANGED":
        fail(errors, "layer contract must identify the W5 candidate without replacing the canonical anchor authority")
    if responsive.get("design_version") != "Empty_Home_Final_Design_V2" or responsive.get("visual_revision") != "V2.2":
        fail(errors, "responsive mapping contract must name V2 / V2.2")
    if responsive.get("reference_canvas") != [1080, 1920]:
        fail(errors, "responsive mapping reference canvas must be [1080, 1920]")
    groups = responsive.get("groups", {})
    header_mapping = groups.get("safe_top_ui", {})
    if (
        header_mapping.get("top_margin_after_safe_inset_dp") != 16
        or header_mapping.get("compact_width_top_margin_after_safe_inset_dp") != 0
        or header_mapping.get("maximum_content_width_dp") != 430
        or header_mapping.get("minimum_touch_target_dp") != 48
    ):
        fail(errors, "safe-top header geometry/target contract is incomplete")
    if responsive.get("contract_revision") != "EMPTY_HOME_RESPONSIVE_MAPPING_V1_2":
        fail(errors, "responsive mapping contract revision must identify the compact-header correction")
    compact_typography = header_mapping.get("compact_typography", {})
    if compact_typography != {
        "title_line_height_sp": 23,
        "subtitle_line_height_sp": 12,
        "vertical_gap_dp": 1,
        "include_font_padding": False,
        "font_sizes_unchanged": True,
    }:
        fail(errors, "compact header typography must match the tested compact layout mapping")
    scene_mapping = groups.get("scene_space", {})
    if scene_mapping.get("strategy") != "UNIFORM_COVER_COMPOSITION_AWARE" or scene_mapping.get("all_scene_locked_elements_share_transform") is not True:
        fail(errors, "scene elements must share one composition-aware sceneTransform")
    expected_scene_targets = [
        {"width": 1080, "height": 1920}, {"width": 1080, "height": 2160},
        {"width": 1080, "height": 2340}, {"width": 1080, "height": 2400},
        {"width": 720, "height": 1600},
        {"width": 320, "height": 640, "validation": "STRUCTURAL_ONLY"},
    ]
    if responsive.get("responsive_scene_capture_targets_px") != expected_scene_targets:
        fail(errors, "responsive scene targets must cover the six approved aspect profiles")
    protected_bounds = scene_mapping.get("fishing_protected_bounds_reference_px", {})
    if (protected_bounds.get("left"), protected_bounds.get("right")) != (0, 660):
        fail(errors, "fishing protected horizontal bounds must preserve rod through ripple")
    if groups.get("hero_copy", {}).get("reference_machine_bbox_px") != {"x": 50, "y": 224, "width": 620, "height": 310}:
        fail(errors, "hero responsive mapping differs from the frozen machine bbox")
    if groups.get("hero_copy", {}).get("fill_bounds") is not False or groups.get("hero_copy", {}).get("stretch") is not False:
        fail(errors, "hero may not use FillBounds or anisotropic stretching")
    if [item.get("width_dp") for item in responsive.get("responsive_profiles_to_verify", [])] != [320, 360, 393, 411]:
        fail(errors, "responsive mapping must cover all four required width profiles")

    hero_contract = load(CANONICAL / "hero_asset_contract.json")
    hero_source = ROOT / hero_contract["source"]["path"]
    hero_design_asset = ROOT / hero_contract["asset"]["design_path"]
    hero_runtime_asset = ROOT / hero_contract["asset"]["runtime_resource_path"]
    if hero_contract.get("authority_status") != "CURRENT" or hero_contract.get("visual_revision") != "V2.2":
        fail(errors, "Hero asset contract is not the current V2.3 authority")
    if hero_contract.get("asset", {}).get("sha256") != "36b7ad90c6b685d286ba54ef92659f58bfb5e28b29824848c6cfded06ecf4cf5":
        fail(errors, "Hero asset must preserve the task-pinned 36b7ad90...cf5 source SHA")
    if not hero_source.is_file() or digest(hero_source) != hero_contract["source"]["sha256"]:
        fail(errors, "Hero derivation source SHA does not match the frozen normalized V2 reference")
    for candidate in (hero_design_asset, hero_runtime_asset):
        if not candidate.is_file() or digest(candidate) != hero_contract["asset"]["sha256"]:
            fail(errors, "canonical design Hero and Android resource must match the frozen derived SHA")
    if hero_design_asset.read_bytes() != hero_runtime_asset.read_bytes():
        fail(errors, "Android Hero resource is not an exact copy of the canonical design asset")
    try:
        with hero_design_asset.open("rb") as png:
            header = png.read(29)
        width, height = struct.unpack(">II", header[16:24])
        color_type = header[25]
        expected_size = tuple(hero_contract["asset"]["dimensions_px"])
        if (width, height) != expected_size or color_type != 6:
            fail(errors, "canonical Hero asset must be the declared RGBA PNG")
    except (OSError, struct.error):
        fail(errors, "canonical Hero asset PNG header is invalid")
    hero_ratio = hero_contract["asset"]["dimensions_px"][0] / hero_contract["asset"]["dimensions_px"][1]
    layout_box = hero_contract["layout_reference_bbox_px"]
    fit_scale = min(layout_box["width"] / hero_contract["asset"]["dimensions_px"][0], layout_box["height"] / hero_contract["asset"]["dimensions_px"][1])
    rendered_ratio = (
        hero_contract["asset"]["dimensions_px"][0] * fit_scale
        / (hero_contract["asset"]["dimensions_px"][1] * fit_scale)
    )
    if hero_contract["asset"].get("render_content_scale") != "FIT" or abs(rendered_ratio / hero_ratio - 1.0) > 0.01:
        fail(errors, "Hero FIT rendering must preserve the source aspect ratio within one percent")

    layout_source = (ROOT / "app/src/main/java/com/yujian/ai/ui/home/EmptyHomeLayoutMapping.kt").read_text(encoding="utf-8")
    home_screen = (ROOT / "app/src/main/java/com/yujian/ai/ui/screens/HomeScreen.kt").read_text(encoding="utf-8")
    scene_entry = (ROOT / "app/src/main/java/com/yujian/ai/ui/home/HomeEmptyScene.kt").read_text(encoding="utf-8")
    scene_renderer = (ROOT / "app/src/main/java/com/yujian/ai/ui/home/EmptyHomeSceneRenderer.kt").read_text(encoding="utf-8")
    motion_source = (ROOT / "app/src/main/java/com/yujian/ai/ui/home/EmptyHomeMotion.kt").read_text(encoding="utf-8")
    haptic_source = (ROOT / "app/src/main/java/com/yujian/ai/ui/home/CaptureHaptics.kt").read_text(encoding="utf-8")
    geometry_constants = {
        "REFERENCE_WIDTH_PX": anchors["reference_canvas"]["width"],
        "REFERENCE_HEIGHT_PX": anchors["reference_canvas"]["height"],
        "HERO_X_PX": anchors["hero_title"]["bbox_reference_px"]["x"],
        "HERO_Y_PX": anchors["hero_title"]["bbox_reference_px"]["y"],
        "HERO_WIDTH_PX": anchors["hero_title"]["bbox_reference_px"]["width"],
        "HERO_HEIGHT_PX": anchors["hero_title"]["bbox_reference_px"]["height"],
        "PROMPT_Y_PX": anchors["cta"]["prompt_top_reference_px"],
        "CAMERA_X_PX": anchors["camera_button"]["bbox_reference_px"]["x"],
        "CAMERA_Y_PX": anchors["camera_button"]["bbox_reference_px"]["y"],
        "CAMERA_SIZE_PX": anchors["cta"]["camera_size_reference_px"],
        "ALBUM_Y_PX": anchors["cta"]["album_top_reference_px"],
        "PROMPT_CAMERA_GAP_MIN_PX": responsive["groups"]["capture_cta_group"]["reference_geometry_px"]["prompt_to_camera_clear_gap_minimum"],
        "CAMERA_ALBUM_GAP_MIN_PX": responsive["groups"]["capture_cta_group"]["reference_geometry_px"]["camera_to_album_clear_gap_minimum"],
        "SAFE_HEADER_INSET_DP": responsive["groups"]["safe_top_ui"]["top_margin_after_safe_inset_dp"],
        "COMPACT_SAFE_HEADER_INSET_DP": responsive["groups"]["safe_top_ui"]["compact_width_top_margin_after_safe_inset_dp"],
        "COMPACT_HEADER_TITLE_LINE_HEIGHT_SP": compact_typography["title_line_height_sp"],
        "COMPACT_HEADER_SUBTITLE_LINE_HEIGHT_SP": compact_typography["subtitle_line_height_sp"],
        "COMPACT_HEADER_VERTICAL_GAP_DP": compact_typography["vertical_gap_dp"],
        "HEADER_MAX_WIDTH_DP": responsive["groups"]["safe_top_ui"]["maximum_content_width_dp"],
        "HEADER_MIN_TOUCH_TARGET_DP": responsive["groups"]["safe_top_ui"]["minimum_touch_target_dp"],
        "HERO_ASSET_WIDTH_PX": hero_contract["asset"]["dimensions_px"][0],
        "HERO_ASSET_HEIGHT_PX": hero_contract["asset"]["dimensions_px"][1],
    }
    for name, expected in geometry_constants.items():
        match = re.search(rf"const val {name} = ([0-9.]+)f", layout_source)
        if match is None or float(match.group(1)) != float(expected):
            fail(errors, f"EmptyHomeLayoutMapping.{name} diverges from the canonical machine contract")
    # Active Empty Home V8 binding is enforced by verify_r212_v8_empty_home() above.
    # Historical V2.2 hero_asset_contract.json & empty_home_title_v2.png provenance remains verified above.
    if re.search(r"\bscaleX\b|\bscaleY\b|\brefX\s*\(|\brefY\s*\(", home_screen):
        fail(errors, "HomeScreen still contains independent X/Y reference scaling")
    if "ContentScale.FillBounds" in home_screen:
        fail(errors, "Empty Home Hero may not use ContentScale.FillBounds")
    gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
    if "generateEmptyHomeFrozenHero" in gradle or "emptyHomeGeneratedResDir" in gradle or "emptyHomeFrozenHeroSource" in gradle:
        fail(errors, "Gradle may not regenerate the frozen Empty Home Hero at build time")
    if "sceneTransform = layoutMapping.sceneTransform" not in scene_entry:
        fail(errors, "HomeEmptyScene does not pass its single sceneTransform to the renderer")
    if "bitmap = assets.sceneBase" not in scene_renderer or "transform = transform" not in scene_renderer:
        fail(errors, "scene base and scene-locked overlays must share sceneTransform")
    if "protectedMaxOffsetX" not in motion_source or "coerceIn(protectedMinOffsetX, protectedMaxOffsetX)" not in motion_source:
        fail(errors, "scene transform does not clamp Cover alignment to the Fishing Protected Bounds")
    if "offsetX = (containerWidthPx - REFERENCE_SCENE_WIDTH * scale) / 2f" in motion_source:
        fail(errors, "centered Cover may crop the left-side rod and is not permitted")
    if "MistBlueGray" in scene_renderer:
        fail(errors, "Empty Home Scene may not add an unauthorized blue-gray grade")
    source = load(FEATURE / "source/provenance/source_manifest.json")
    production = load(FEATURE / "intermediate/validation/asset_production_report.json")
    asset_manifest = load(FEATURE / "shared/contracts/asset_manifest.json")
    resource_binding = load(FEATURE / "Page_Resource_Binding_V1.json")
    binding_hero = [asset for asset in resource_binding.get("asset_bindings", []) if asset.get("asset_id") == "home_empty_v2_hero"]
    if len(binding_hero) != 1 or binding_hero[0].get("sha256") != hero_contract["asset"]["sha256"] or binding_hero[0].get("bytes") != 111271:
        fail(errors, "Page Resource Binding must pin the task-approved Hero bytes and SHA")
    authority_by_id = {item.get("authority_id"): item for item in resource_binding.get("source_authorities", [])}
    for authority_id, contract_path in (
        ("emptyruntime", CANONICAL / "runtime_manifest.json"),
        ("emptyassets", CANONICAL / "asset_manifest.json"),
    ):
        source_authority = authority_by_id.get(authority_id, {})
        if source_authority.get("sha256") != digest(contract_path):
            fail(errors, f"Page Resource Binding has stale {authority_id} source SHA")
    checksums = (CANONICAL / "SHA256SUMS").read_text(encoding="utf-8")
    if "36b7ad90c6b685d286ba54ef92659f58bfb5e28b29824848c6cfded06ecf4cf5  design/pages/home/empty_home/shared/assets/hero/empty_home_hero_v2_2.png" not in checksums:
        fail(errors, "Empty Home SHA256SUMS does not pin the approved Hero asset")
    v22_authority = FEATURE / "source/frozen/Empty_Home_Frozen_Visual_V2_2.png"
    if not v22_authority.is_file() or digest(v22_authority) != "3071481ed7e58106381cdd5321267792491c21fd1a357e4362db1dad8e08e7ec":
        fail(errors, "canonical V2.2 Fishing Composition authority SHA mismatch")
    if authority.get("reference_canvas", {}).get("approved_delta_artwork", {}).get("repository_copy") != "design/pages/home/empty_home/source/frozen/Empty_Home_Frozen_Visual_V2_2.png":
        fail(errors, "authority manifest must use the committed V2.2 visual file")

    if runtime.get("design_version") != "Empty_Home_Final_Design_V2":
        fail(errors, "runtime manifest does not name Frozen V2")
    if runtime.get("reference_canvas") != [1080, 1920]:
        fail(errors, "runtime reference canvas must be [1080, 1920]")
    if runtime.get("visual_revision") != "V2.2":
        fail(errors, "runtime visual revision must be the measured V2.2 Fishing Composition")
    contract_hashes = runtime.get("contract_sha256", {})
    for name in runtime.get("current_contracts", []):
        packaged = RUNTIME / "config" / name
        if contract_hashes.get(name) != digest(packaged):
            fail(errors, "runtime manifest contract SHA256 mismatch: " + name)
    if runtime.get("approved_visual_sha256") != "3071481ed7e58106381cdd5321267792491c21fd1a357e4362db1dad8e08e7ec":
        fail(errors, "runtime approved visual SHA mismatch")
    for relative_path, expected_sha in runtime.get("sha256", {}).items():
        candidate = RUNTIME / relative_path
        if not candidate.is_file() or digest(candidate) != expected_sha:
            fail(errors, "runtime asset SHA256 mismatch: " + relative_path)
    if layers.get("order") != ["scene_base", "cloud_atmosphere", "sun_ambient", "rod", "line", "bobber_reflection", "water_contact_occlusion", "ripple", "bobber_body", "foreground_occlusion", "native_ui", "capture_action"]:
        fail(errors, "layer order does not preserve V2.2 fishing registration and separate reflection")
    layer_rules = layers.get("rules", {})
    if (
        layer_rules.get("ripple_count"),
        layer_rules.get("ripple_group_count"),
        layer_rules.get("contact_ring_count"),
        layer_rules.get("ripple_burst_duration_ms"),
        layer_rules.get("ripple_burst_trigger"),
        layer_rules.get("scene_base_has_baked_ripple"),
    ) != (3, 1, 1, 3600, "periodic_bobber_motion_event", False):
        fail(errors, "one ripple group / three-wave / no-baked-ripple rule failed")
    if layers.get("rules", {}).get("scene_transform") != "UNIFORM_COVER_COMPOSITION_AWARE" or layers.get("rules", {}).get("bobber_is_split_at_water_contact") is not True:
        fail(errors, "scene transform and bobber water-contact split rules are missing")
    if anchors["bobber"]["water_contact_reference_px"] != [561, 1323]:
        fail(errors, "bobber contact must match the measured V2.2 authority")
    if anchors["ripple"]["center_reference_px"] != [562, 1320]:
        fail(errors, "ripple center must match the measured V2.2 authority")
    if anchors["bobber"]["bbox_reference_px"] != {"x": 550, "y": 1250, "width": 24, "height": 78}:
        fail(errors, "V2.2 bobber body origin/size mismatch")
    if layers.get("rules", {}).get("bobber_water_treatment") != "single_body_plus_separate_faded_reflection":
        fail(errors, "separate V2.2 reflection treatment contract missing")
    if anchors.get("visual_revision") != "V2.2" or anchors.get("authority_status") != "CURRENT":
        fail(errors, "anchor contract is not the current measured V2.2 authority")
    if anchors.get("hero_title", {}).get("bbox_reference_px") != {"x": 50, "y": 224, "width": 620, "height": 310}:
        fail(errors, "Hero anchor differs from the frozen normalized reference contract")
    if anchors.get("rod", {}).get("asset_origin_reference_px") != [0, 1180]:
        fail(errors, "V2.2 rod asset origin mismatch")
    if anchors.get("rod", {}).get("tip_reference_px") != [337, 1184]:
        fail(errors, "V2.2 rod tip mismatch")
    if anchors.get("line", {}).get("control_points_reference_px") != [[389, 1257], [471, 1312]]:
        fail(errors, "V2.2 measured line fit control points mismatch")
    line = anchors.get("line", {})
    canonical_bobber = anchors["bobber"]
    canonical_line = anchors["line"]
    canonical_ripple = anchors["ripple"]
    anchor_values = {
        "EMPTY_HOME_V2_ROD_X": anchors["rod"]["bbox_reference_px"]["x"],
        "EMPTY_HOME_V2_ROD_Y": anchors["rod"]["bbox_reference_px"]["y"],
        "EMPTY_HOME_V2_ROD_TIP_X": anchors["rod"]["tip_reference_px"][0],
        "EMPTY_HOME_V2_ROD_TIP_Y": anchors["rod"]["tip_reference_px"][1],
        "EMPTY_HOME_V2_LINE_START_X": canonical_line["start_reference_px"][0],
        "EMPTY_HOME_V2_LINE_START_Y": canonical_line["start_reference_px"][1],
        "EMPTY_HOME_V2_LINE_C1_X": canonical_line["control_points_reference_px"][0][0],
        "EMPTY_HOME_V2_LINE_C1_Y": canonical_line["control_points_reference_px"][0][1],
        "EMPTY_HOME_V2_LINE_C2_X": canonical_line["control_points_reference_px"][1][0],
        "EMPTY_HOME_V2_LINE_C2_Y": canonical_line["control_points_reference_px"][1][1],
        "EMPTY_HOME_V2_LINE_END_X": canonical_line["end_reference_px"][0],
        "EMPTY_HOME_V2_LINE_END_Y": canonical_line["end_reference_px"][1],
        "EMPTY_HOME_V2_BOBBER_X": canonical_bobber["bbox_reference_px"]["x"],
        "EMPTY_HOME_V2_BOBBER_Y": canonical_bobber["bbox_reference_px"]["y"],
        "EMPTY_HOME_V2_RIPPLE_X": canonical_ripple["bbox_reference_px"]["x"],
        "EMPTY_HOME_V2_RIPPLE_Y": canonical_ripple["bbox_reference_px"]["y"],
        "EMPTY_HOME_V2_WATER_CONTACT_X": canonical_bobber["water_contact_reference_px"][0],
        "EMPTY_HOME_V2_WATER_CONTACT_Y": canonical_bobber["water_contact_reference_px"][1],
        "EMPTY_HOME_V2_BOBBER_REFLECTION_X": canonical_bobber["reflection_reference_px"]["x"],
        "EMPTY_HOME_V2_BOBBER_REFLECTION_Y": canonical_bobber["reflection_reference_px"]["y"],
        "EMPTY_HOME_V2_BOBBER_REFLECTION_ALPHA": canonical_bobber["reflection_reference_px"]["alpha_peak"],
    }
    for name, expected in anchor_values.items():
        match = re.search(rf"const val {name} = (-?[0-9.]+)f", motion_source)
        if match is None or float(match.group(1)) != float(expected):
            fail(errors, f"EmptyHomeMotion.{name} diverges from the canonical V2.2 measured anchor contract")
    if anchors.get("cta", {}).get("camera_size_reference_px") != 220:
        fail(errors, "V2.2 Camera size mismatch")
    if anchors["rod"]["tip_reference_px"] != [337, 1184]:
        fail(errors, "V2.2 rod tip mismatch")
    if line.get("start_reference_px") != anchors["rod"]["tip_reference_px"]:
        fail(errors, "V2.2 fishing line must start at rod tip")
    if line.get("control_points_reference_px") != [[389, 1257], [471, 1312]]:
        fail(errors, "V2.2 fishing line fit control points mismatch")
    if line.get("end_reference_px") != [560, 1326]:
        fail(errors, "V2.2 fishing line endpoint must enter the bobber contact occlusion")
    canonical_contact = canonical_bobber["water_contact_reference_px"]
    canonical_bounds = canonical_bobber["bbox_reference_px"]
    if not (
        canonical_bounds["x"] <= canonical_line["end_reference_px"][0] <= canonical_bounds["x"] + canonical_bounds["width"]
        and canonical_contact[1] <= canonical_line["end_reference_px"][1] <= canonical_contact[1] + 4
    ):
        fail(errors, "V2.2 canonical line endpoint is not inside the bobber water-contact occlusion region")
    if scene_renderer.count("cubicTo(") != 1:
        fail(errors, "fishing line renderer must contain exactly one cubic Bézier")
    fishing_layers = scene_renderer[scene_renderer.index("drawFrozenFishingLine(transform)"):]
    layer_markers = (
        "bitmap = assets.bobberReflection",
        "drawPeriodicBobberRipples(",
        "source = Rect(0, 0, assets.bobber.width, bobberSplit.splitY)",
    )
    layer_positions = [fishing_layers.find(marker) for marker in layer_markers]
    if any(position < 0 for position in layer_positions) or layer_positions != sorted(layer_positions):
        fail(errors, "bobber/reflection/contact/ripple ordering does not match V2.2 compositing")
    if scene_renderer.count("bitmap = assets.bobber,") != 1 or "bitmap = assets.bobberReflection" not in scene_renderer:
        fail(errors, "bobber body must render once and reflection must use its own asset")
    if "source = Rect(0, bobberSplit.splitY" in scene_renderer or "underwaterHeight.toFloat()" in scene_renderer:
        fail(errors, "Runtime must not render a second submerged bobber silhouette")
    if layers.get("rules", {}).get("bobber_underwater_visible_height_reference_px") != 0 or layers.get("rules", {}).get("bobber_underwater_alpha") != 0:
        fail(errors, "V2.2 reflection must remain separate from the single bobber body")
    if "waterContactY - bobberTopY" not in scene_renderer:
        fail(errors, "bobber source split must be derived from the fixed water-contact coordinate")
    line_renderer = scene_renderer[scene_renderer.index("private fun DrawScope.drawFrozenFishingLine"):scene_renderer.index("private fun DrawScope.drawSunParticles")]
    if line_renderer.count("drawPath(") != 1 or "DeepInk" in line_renderer or "Stroke(width = 2.25f" in line_renderer:
        fail(errors, "Fishing line must use one authority-matched pale stroke without a dark outline")
    reflection_asset = RUNTIME / "dynamic/bobber_reflection.png"
    body_asset = RUNTIME / "dynamic/bobber.png"
    if reflection_asset.read_bytes() == body_asset.read_bytes():
        fail(errors, "bobber reflection must be a distinct optical asset")
    for asset_path, expected in ((RUNTIME / "dynamic/rod.png", (340, 206)), (body_asset, (24, 78)), (reflection_asset, (12, 52))):
        try:
            if png_dimensions(asset_path) != expected:
                fail(errors, "fishing layer source dimensions mismatch: " + str(asset_path.relative_to(RUNTIME)))
        except (OSError, AssertionError):
            fail(errors, "invalid fishing layer PNG: " + str(asset_path.relative_to(RUNTIME)))
    cta = anchors.get("cta", {})
    if (
        cta.get("prompt_top_reference_px"),
        cta.get("camera_top_reference_px"),
        cta.get("camera_size_reference_px"),
        cta.get("album_top_reference_px"),
    ) != (1448, 1537, 220, 1780):
        fail(errors, "V2.2 CTA layout/spacing contract mismatch")
    bobber = motion.get("bobber", {})
    if (
        bobber.get("axis"), bobber.get("cycle_type"), bobber.get("event_cycle_duration_ms"),
        bobber.get("event_start_offsets_ms"), bobber.get("motion_duration_ms"),
        bobber.get("max_initial_dip_reference_px"), bobber.get("rotation_deg"), bobber.get("scale_animation"),
    ) != ("y", "periodic_events_with_quiet_intervals", 36000, [1500, 6800, 13600, 22400, 28200], 1400, 4, 0, False):
        fail(errors, "event-driven Y-only bobber motion contract failed")
    if "exp(-elapsed_seconds * 3.6) * cos(elapsed_seconds * 15)" not in bobber.get("motion_curve", ""):
        fail(errors, "bobber motion curve must preserve the deterministic ZIP-derived dip envelope")
    if bobber.get("rotation_status") != "DISABLED_PENDING_D01":
        fail(errors, "unconfirmed bobber rotation must remain disabled pending D01")
    ripple = motion.get("ripple", {})
    expected_event_starts = [1500, 6800, 13600, 22400, 28200]
    wave_layers = ripple.get("wave_layers", [])
    if (
        ripple.get("count"),
        ripple.get("duration_ms"),
        ripple.get("phase_offset_ms"),
        ripple.get("event_cycle_duration_ms"),
        ripple.get("event_start_offsets_ms"),
        ripple.get("trigger"),
        [wave.get("delay_ms") for wave in wave_layers],
    ) != (3, 3600, 0, 36000, expected_event_starts, "periodic_bobber_motion_event", [0, 420, 900]):
        fail(errors, "three-layer 3.6s ripple must share the bobber motion event start")
    if len(wave_layers) != 3 or [wave.get("radius_growth_reference_px") for wave in wave_layers] != [270, 190, 120]:
        fail(errors, "ripple wave-layer growth envelope diverges from the approved amendment")
    if (
        "calculatePeriodicBobberRippleBurst" not in motion_source
        or "calculatePeriodicBobberMotion" not in motion_source
        or "burstDurationSeconds = 3.6f" not in motion_source
        or "floatArrayOf(1.5f, 6.8f, 13.6f, 22.4f, 28.2f)" not in motion_source
        or "4f * exp(-elapsed * 3.6f) * cos(elapsed * 15f)" not in motion_source
        or "tiltDegrees" in motion_source
        or "drawPeriodicBobberRipples(" not in scene_renderer
        or "centerXReferencePx = EMPTY_HOME_V2_RIPPLE_X + assets.ripple.width / 2f" not in scene_renderer
        or "centerYReferencePx = EMPTY_HOME_V2_RIPPLE_Y + assets.ripple.height / 2f" not in scene_renderer
        or scene_renderer.count("delaySeconds =") < 3
        or "totalDurationSeconds = 3.6f" not in scene_renderer
    ):
        fail(errors, "ripple runtime implementation does not match the approved 3.6s schedule")
    automatic_haptic = haptic.get("automatic_bobber_nibble", {})
    if (
        haptic.get("page_enter") != "none"
        or haptic.get("idle") != "none"
        or automatic_haptic.get("enabled") is not True
        or automatic_haptic.get("trigger") != "periodic_bobber_motion_event_start"
        or automatic_haptic.get("event_cycle_duration_ms") != 36000
        or automatic_haptic.get("event_start_offsets_ms") != expected_event_starts
        or automatic_haptic.get("dedupe") != "one_per_motion_event_id"
        or automatic_haptic.get("initial_render") != "never_haptic"
        or automatic_haptic.get("max_start_latency_ms") != 120
        or automatic_haptic.get("max_triggers_per_cycle") != 5
        or automatic_haptic.get("requires_motion_enabled") is not True
        or automatic_haptic.get("requires_lifecycle_resumed") is not True
        or automatic_haptic.get("respects_system_haptic_feedback_setting") is not True
        or automatic_haptic.get("reduced_motion") != "disabled"
    ):
        fail(errors, "automatic bobber haptic safety / cadence contract failed")
    waveform = automatic_haptic.get("waveform", {})
    if waveform.get("timings_ms") != [0, 14, 45, 18] or waveform.get("amplitudes") != [0, 90, 0, 130]:
        fail(errors, "automatic bobber haptic waveform diverges from the approved subtle double-pulse")
    if (
        "currentMotionEventId.value" not in scene_renderer
        or "lastHapticBurstId" not in scene_renderer
        or "hasObservedMotionEvent" not in scene_renderer
        or "shouldEmitBobberNibbleHaptic(" not in scene_renderer
        or "calculatePeriodicBobberMotion(time)" not in scene_renderer
        or "currentMotionElapsedSeconds = currentBobberMotion.value.burstElapsedSeconds" not in scene_renderer
        or "tapRadiusPx = 90.dp.toPx()" not in scene_renderer
        or "captureClickHaptic(context, view)" not in scene_renderer
        or "drawInteractiveTapRipples(" not in scene_renderer
        or "motionState.running" not in scene_renderer
        or "!motionState.reduceMotion" not in scene_renderer
        or "bobberNibbleHaptic(context, view)" not in scene_renderer
        or "HAPTIC_FEEDBACK_ENABLED" not in haptic_source
        or "createWaveform(" not in haptic_source
    ):
        fail(errors, "event haptic implementation is not lifecycle / Reduce Motion / system-setting gated")
    if motion.get("cloud", {}).get("speed_reference_px_per_s") != 0.2:
        fail(errors, "cloud speed must be 0.2 reference px/s")
    beam = motion.get("sun_particle_beam", {})
    if beam.get("duration_ms") != 4800 or beam.get("max_alpha", 1) > .18 or beam.get("particle_count_range") != [6, 12]:
        fail(errors, "sun particle beam contract failed")
    rim = motion.get("camera_gold_rim", {})
    if (rim.get("first_delay_ms"), rim.get("duration_ms"), rim.get("repeat_interval_ms")) != (3000, 1400, 9000):
        fail(errors, "camera gold rim contract failed")
    if motion.get("camera_breath", {}).get("max_scale", 2) > 1.015:
        fail(errors, "camera breath max scale exceeds V2")
    if source["frozen_input"]["sha256"] != digest(FEATURE / "source/frozen/Empty_Home_Final_Design_V2.png"):
        fail(errors, "frozen source SHA256 mismatch")
    visual_revision = source.get("active_visual_revision", {})
    if visual_revision.get("revision") != "V2.2" or visual_revision.get("status") != "APPROVED_FROZEN":
        fail(errors, "V2.2 approved visual revision metadata missing")
    if visual_revision.get("sha256") != "3071481ed7e58106381cdd5321267792491c21fd1a357e4362db1dad8e08e7ec":
        fail(errors, "V2.2 approved visual source SHA mismatch")
    if production.get("status") != "PASS":
        fail(errors, "asset production/static recompose gate is not PASS")
    for asset in asset_manifest.get("assets", []):
        asset_path = ROOT / asset["path"]
        if not asset_path.is_file() or asset.get("sha256") != digest(asset_path):
            fail(errors, "shared asset SHA256 mismatch: " + asset.get("asset_id", "unknown"))

    report.update({
        "status": "PASS" if not errors else "FAIL",
        "design_version": runtime.get("design_version"),
        "visual_revision": runtime.get("visual_revision"),
        "reference_canvas": runtime.get("reference_canvas"),
        "asset_count": len(asset_manifest.get("assets", [])),
        "runtime_file_count": len([path for path in RUNTIME.rglob("*") if path.is_file()]),
        "asset_production": production.get("status"),
    })
    print(json.dumps(report, indent=2, ensure_ascii=False))
    return 0 if not errors else 1


if __name__ == "__main__":
    sys.exit(main())
