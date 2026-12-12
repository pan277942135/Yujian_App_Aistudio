#!/usr/bin/env python3
"""Verify KF00 asset authority, safe previews, frozen inputs, and full checksums."""
from __future__ import annotations

import hashlib
import importlib.util
import json
from pathlib import Path
import sys
import tempfile
import xml.etree.ElementTree as ET

sys.dont_write_bytecode = True

from PIL import Image, ImageChops

PKG = Path(__file__).resolve().parents[1]
REPO = PKG.parents[2]
BG_DIR = REPO / "design/visual-system/backgrounds"
EXPECTED_BG = "96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea"
NH07_MASTER = REPO / "design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png"
NH07_DESIGN = REPO / "design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_3x_192.png"
NH07_RUNTIME = REPO / "app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png"
EXPECTED_NH07_MASTER = "12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643"
EXPECTED_NH07_EXPORT = "b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2"
RESPONSIVE = [(320, 568), (360, 640), (360, 720), (360, 800),
              (393, 873), (412, 915), (480, 960), (600, 960)]
GUEST = REPO / "app/src/main/assets/normal_home_runtime_v1/avatar/guest_avatar.png"
HOME_CAMERA = REPO / "app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt"
ORB_RENDERER = REPO / "recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore.kt"
CAPTURE_RASTER = REPO / "app/src/main/java/com/yujian/ai/ui/home/CaptureButtonRasterAssets.kt"
PRIMARY_CAPTURE = REPO / "design/system/components/primary_capture_button/assets/capture_button_main_v1.png"
EXPECTED_PRIMARY_CAPTURE = "501abcc58a65263dd879ad198a0a033630ab4bdcaf945eb02599e4f1249ca327"

# Assemble the retired leaf from code points so active source cannot reproduce it accidentally.
RETIRED_LEAF = bytes((100, 101, 102, 97, 117, 108, 116, 95, 97, 118, 97, 116, 97,
                      114, 95, 102, 97, 108, 108, 98, 97, 99, 107, 46, 112, 110, 103)).decode("ascii")
RETIRED_RELATIVE = "assets/avatar/" + RETIRED_LEAF
MIGRATION_REPORT = PKG / "reports/asset_authority_correction_v2.md"


def sha(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def require(ok: bool, message: str) -> None:
    if not ok:
        raise AssertionError(message)


def load_image(path: Path) -> Image.Image:
    image = Image.open(path)
    image.load()
    return image


def same_pixels(left: Image.Image, right: Image.Image) -> bool:
    return left.size == right.size and ImageChops.difference(left.convert("RGB"), right.convert("RGB")).getbbox() is None


def load_renderer():
    spec = importlib.util.spec_from_file_location("kf00_renderer_for_verification", PKG / "tools/render_kf00.py")
    require(spec is not None and spec.loader is not None, "renderer module cannot be loaded")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def verify_frozen_assets() -> None:
    master_bg = BG_DIR / "global_water_background_v2_1_master.png"
    require(master_bg.is_file() and sha(master_bg) == EXPECTED_BG, "frozen background master missing or changed")
    require(load_image(master_bg).size == (934, 1685), "frozen background master dimensions mismatch")
    background_manifest = json.loads((BG_DIR / "background_manifest.json").read_text(encoding="utf-8"))
    require(background_manifest["master"]["sha256"] == EXPECTED_BG, "background manifest master SHA mismatch")
    for ratio, spec in background_manifest["derived_variants"].items():
        path = BG_DIR / spec["file"]
        require(path.is_file(), f"frozen background variant missing: {ratio}")
        require(sha(path) == spec["sha256"], f"frozen background variant SHA mismatch: {ratio}")
        require(list(load_image(path).size) == spec["size_px"], f"frozen background variant dimensions mismatch: {ratio}")

    require(NH07_MASTER.is_file() and sha(NH07_MASTER) == EXPECTED_NH07_MASTER, "NH07 master missing or SHA mismatch")
    require(NH07_DESIGN.is_file() and sha(NH07_DESIGN) == EXPECTED_NH07_EXPORT, "NH07 design export missing or SHA mismatch")
    require(NH07_RUNTIME.is_file() and sha(NH07_RUNTIME) == EXPECTED_NH07_EXPORT, "NH07 Android export missing or SHA mismatch")
    require(load_image(NH07_MASTER).size == (1254, 1254), "NH07 master dimensions mismatch")
    require(load_image(NH07_DESIGN).size == (192, 192), "NH07 design export dimensions mismatch")
    require(load_image(NH07_RUNTIME).size == (192, 192), "NH07 Android export dimensions mismatch")
    for path in (NH07_MASTER, NH07_DESIGN, NH07_RUNTIME):
        image = load_image(path).convert("RGBA")
        alpha_min, alpha_max = image.getchannel("A").getextrema()
        require(alpha_min == 0 and alpha_max > 0, f"NH07 alpha transparency missing: {path.name}")
    require(NH07_DESIGN.read_bytes() == NH07_RUNTIME.read_bytes(), "NH07 design and Android runtime exports differ")


def verify_old_asset_retired() -> int:
    old_files = [p for p in PKG.rglob("*") if p.is_file() and p.name == RETIRED_LEAF]
    require(not old_files, "retired KF00 avatar file still exists")
    avatar_dir = PKG / "assets/avatar"
    require(not avatar_dir.exists() or not any(avatar_dir.iterdir()), "KF00 avatar directory contains an unregistered fallback")

    markers = (RETIRED_LEAF.encode("ascii"), RETIRED_RELATIVE.encode("ascii"))
    active_refs = []
    text_suffixes = {".json", ".md", ".py", ".svg", ".txt", ".xml", ".yaml", ".yml"}
    for path in PKG.rglob("*"):
        if not path.is_file() or path.suffix.lower() not in text_suffixes:
            continue
        if path.resolve() == MIGRATION_REPORT.resolve():
            continue
        contents = path.read_bytes()
        if any(marker in contents for marker in markers):
            active_refs.append(path.relative_to(PKG).as_posix())
    require(not active_refs, f"retired avatar active references remain: {active_refs}")
    return len(active_refs)


def verify_avatar_contract() -> dict:
    manifest = json.loads((PKG / "source/source_asset_manifest.json").read_text(encoding="utf-8"))
    avatar = manifest["assets"]["avatar_fallback"]
    require(manifest["id"] == "YUJIAN_KF00_SOURCE_AUDIT_V2", "source manifest version mismatch")
    require(avatar["id"] == "NH07_DEFAULT_AVATAR_V1", "NH07 is not the unique default avatar authority")
    require(avatar["authority"] == "UNIQUE_KF00_SIGNED_IN_DEFAULT_AVATAR", "NH07 authority scope mismatch")
    require(set(avatar["states"]) == {"REAL", "DEFAULT", "LOADING", "FAILURE", "GUEST"}, "avatar state contract incomplete")
    require("NH07" in avatar["states"]["DEFAULT"] and "NH07" in avatar["states"]["LOADING"]
            and "NH07" in avatar["states"]["FAILURE"], "signed-in fallback states do not map to NH07")
    require("takes precedence" in avatar["states"]["REAL"], "REAL avatar precedence not defined")
    require("independent Guest" in avatar["states"]["GUEST"], "Guest is not separate from NH07")
    require(avatar["master"]["sha256"] == EXPECTED_NH07_MASTER, "manifest NH07 master hash mismatch")
    require(avatar["android_runtime"]["sha256"] == EXPECTED_NH07_EXPORT, "manifest NH07 runtime hash mismatch")
    require(avatar["pixel_policy"]["additional_mask_or_white_rim"] == "FORBIDDEN", "double mask/rim policy missing")
    require("avatar_fallback" in manifest["assets"] and "legacy_avatar_fallback_v2" not in manifest["assets"],
            "retired fallback remains an active manifest entry")

    layout = json.loads((PKG / "design/kf00_layout.json").read_text(encoding="utf-8"))
    by_id = {element["id"]: element for element in layout["elements"]}
    l03 = by_id["L03_avatar"]
    require("nh07_default_avatar_master_1254.png" in l03["default_asset"], "layout L03 does not point to NH07")
    require(l03["states"] == avatar["states"], "layout and source manifest avatar states differ")
    require("no additional mask or rim" in l03["fit"], "layout permits duplicate NH07 treatment")
    return avatar


def verify_photo_orb_contracts() -> None:
    manifest = json.loads((PKG / "source/source_asset_manifest.json").read_text(encoding="utf-8"))
    assets = manifest["assets"]
    photo = assets["catch_photo"]
    require(photo["status"] == "USER_PROVIDED_AT_RUNTIME", "main catch photo is not explicitly user-provided")
    require(photo["runtime_field"] == "FishRecord.photoUri", "main catch photo source is not FishRecord.photoUri")
    require(photo["package_copy"] is False, "user photo is copied into public package")
    require("USER MEDIA" in photo["asset_class"], "main photo asset class is missing")
    for key in ("left_side_peek", "right_side_peek"):
        item = assets[key]
        require("adjacent FishRecord" in item["production_source"], f"{key} must use adjacent FishRecord media")
        require(item["screenshot_crop"]["asset_class"] == "REFERENCE ONLY", f"{key} screenshot crop is not reference-only")
        require(item["screenshot_crop"]["production_use"] == "FORBIDDEN", f"{key} screenshot crop is mapped to production")

    orb = assets["water_crystal_orb"]
    require(orb["status"] == "EXISTING_IMPLEMENTATION_REUSED", "Orb is not mapped to the existing implementation")
    require(orb["runtime_component"].endswith("HomeCameraButton.kt"), "Orb mapping is not HomeCameraButton")
    require(orb["renderer"].endswith("AIOrbCore.kt"), "Orb mapping is not AIOrbCore")
    require(orb["raster_loader"].endswith("CaptureButtonRasterAssets.kt"), "Orb raster loader mapping mismatch")
    require(orb["preview_asset"]["asset_class"] == "REFERENCE ONLY", "screenshot-derived Orb crop is marked production")
    require(sha(PRIMARY_CAPTURE) == EXPECTED_PRIMARY_CAPTURE, "frozen Primary Capture Button V1.1 source changed")
    for path in (GUEST, HOME_CAMERA, ORB_RENDERER, CAPTURE_RASTER, PRIMARY_CAPTURE):
        require(path.is_file(), f"mapped Guest / Orb source is missing: {path.relative_to(REPO)}")

    handoff = json.loads((PKG / "android-handoff/asset_mapping.json").read_text(encoding="utf-8"))
    mapped = {item["layer"]: item for item in handoff["mapping"]}
    require(mapped["L03"]["asset"] == "app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png", "handoff L03 runtime export mismatch")
    require(mapped["L06"]["asset"] == "FishRecord.photoUri" and mapped["L06"]["status"] == "USER_PROVIDED_AT_RUNTIME",
            "handoff L06 user media contract mismatch")
    require("adjacent FishRecord" in mapped["L07"]["asset"], "handoff L07 source mismatch")
    require("HomeCameraButton.kt" in mapped["L12"]["asset"], "handoff L12 does not reuse HomeCameraButton")
    require("included in HomeCameraButton" in mapped["L13"]["asset"], "handoff L13 is a duplicate camera asset")
    require(mapped["L12"]["preview_role"] == "REFERENCE ONLY" and mapped["L13"]["preview_role"] == "REFERENCE ONLY",
            "screenshot-derived Orb/camera crops are marked as production assets")
    require(set(handoff["asset_classes"]) == {"DESIGN SOURCE", "DESIGN PREVIEW", "RUNTIME ASSET", "USER MEDIA", "REFERENCE ONLY"},
            "handoff asset class vocabulary incomplete")


def verify_renderer_and_previews() -> int:
    module = load_renderer()
    require(module.AVATAR.resolve() == NH07_MASTER.resolve(), "Python renderer does not use NH07 master")
    require(not hasattr(module, "LEFT_PEEK") and not hasattr(module, "RIGHT_PEEK"),
            "renderer still loads screenshot-derived side-card photos")

    svg_path = PKG / "design/KF00_HOME_V2_1.svg"
    svg_text = svg_path.read_text(encoding="utf-8")
    require("nh07_default_avatar_master_1254.png" in svg_text, "SVG default avatar does not use NH07 master")
    require("鱼获照片素材待确认" in svg_text, "public SVG does not disclose the photo placeholder")
    require("L07-neighboring-user-photo-placeholders" in svg_text, "SVG side-card placeholders are missing")
    require("HomeCameraButton / AIOrbCore" in svg_text, "SVG Orb reuse contract is missing")
    require(RETIRED_LEAF not in svg_text, "SVG still refers to the retired avatar fallback")
    root = ET.parse(svg_path).getroot()
    for node in root.iter():
        href = node.attrib.get("href") or node.attrib.get("{http://www.w3.org/1999/xlink}href")
        if href and not href.startswith("data:"):
            require((svg_path.parent / href).resolve().is_file(), f"SVG linked asset missing: {href}")

    with tempfile.TemporaryDirectory(prefix="kf00-authority-check-") as temp_dir:
        temp = Path(temp_dir)
        generated_svg = temp / "template.svg"
        generated_layout = temp / "layout.json"
        module.write_svg(generated_svg)
        module.write_layout_json(generated_layout)
        require(generated_svg.read_bytes() == svg_path.read_bytes(), "SVG template output differs from committed SVG")
        require(generated_layout.read_bytes() == (PKG / "design/kf00_layout.json").read_bytes(),
                "layout generator would overwrite the complete asset contract")

    image, geometry = module.render_page(360, 800, 3)
    require(geometry["avatar"]["state"] == "DEFAULT_NH07", "default preview avatar is not NH07")
    require(geometry["avatar"]["additional_rim"] is False, "renderer adds an extra white rim to NH07")
    require(geometry["side_photo_status"] == "USER_PROVIDED_AT_RUNTIME_PLACEHOLDER",
            "side-card preview does not use user-photo placeholders")
    base = module.scale_background(load_image(module.BG), image.width, image.height).convert("RGBA")
    avatar = load_image(NH07_MASTER).convert("RGBA").resize(
        (geometry["avatar"]["size_px"], geometry["avatar"]["size_px"]), Image.Resampling.LANCZOS
    )
    x, y, size = geometry["avatar"]["x_px"], geometry["avatar"]["y_px"], geometry["avatar"]["size_px"]
    expected_patch = base.crop((x, y, x + size, y + size))
    expected_patch.alpha_composite(avatar, (0, 0))
    actual_patch = image.crop((x, y, x + size, y + size))
    require(same_pixels(expected_patch, actual_patch), "default avatar preview adds a mask/rim or does not match NH07")

    safe_files = list((PKG / "previews/responsive").glob("kf00_*dp_safe.png"))
    require(len(safe_files) == len(RESPONSIVE), "expected exactly eight safe responsive previews")
    require(not list(PKG.rglob("*private*.png")), "private user-media preview found inside public KF00 package")
    for width_dp, height_dp in RESPONSIVE:
        path = PKG / f"previews/responsive/kf00_{width_dp}x{height_dp}dp_safe.png"
        require(path.is_file(), f"responsive preview missing: {width_dp}x{height_dp}")
        saved = load_image(path)
        require(saved.size == (width_dp * 3, height_dp * 3), f"responsive preview dimensions mismatch: {width_dp}x{height_dp}")
        fresh, layout = module.render_page(width_dp, height_dp, 3)
        require(layout["card_inside_width"], f"card outside viewport: {width_dp}x{height_dp}")
        require(layout["orb_inside_safe_area"], f"Orb crosses bottom safe area: {width_dp}x{height_dp}")
        require(layout["orb"]["width_dp"] == layout["orb"]["height_dp"], f"Orb is stretched: {width_dp}x{height_dp}")
        require(layout["avatar"]["state"] == "DEFAULT_NH07", f"preview avatar mismatch: {width_dp}x{height_dp}")
        require(same_pixels(saved, fresh), f"responsive preview is stale or differs from the canonical renderer: {width_dp}x{height_dp}")

    main_preview = PKG / "previews/KF00_HOME_V2_1_1080x2400.png"
    main_image = load_image(main_preview)
    require(main_image.size == (1080, 2400), "main 1080×2400 preview missing or has wrong dimensions")
    main_fresh, _ = module.render_page(360, 800, 3)
    require(same_pixels(main_image, main_fresh), "main preview is stale or differs from the canonical renderer")
    overview = PKG / "previews/responsive_overview.png"
    require(overview.is_file() and load_image(overview).size == (800, 1600), "responsive overview missing or malformed")

    before = {p.name: sha(p) for p in BG_DIR.glob("global_water_background_v2_1_*.png")}
    verified_backgrounds = module.generate_background_variants()
    after = {p.name: sha(p) for p in BG_DIR.glob("global_water_background_v2_1_*.png")}
    require(before == after, "--generate-backgrounds changed a frozen shared background")
    require(len(verified_backgrounds) == 5, "five frozen background variants were not verified")
    return len(safe_files)


def verify_json_and_docs() -> int:
    json_paths = list(PKG.rglob("*.json"))
    for path in json_paths:
        json.loads(path.read_text(encoding="utf-8"))
    sample = json.loads((PKG / "design/sample_data.json").read_text(encoding="utf-8"))
    require(sample.get("is_design_sample_not_production_data") is True, "sample data is not marked design-only")
    require(sample["capture_action"] == "拍照识鱼", "capture CTA text mismatch")
    require([x["label"] for x in sample["statistics"]] == ["累计鱼种", "累计鱼获", "记录天数"],
            "statistics labels mismatch")
    require(not list((PKG / "assets/catch_photos").glob("*.jpg"))
            and not list((PKG / "assets/catch_photos").glob("*.png")), "catch photo was copied into public package")
    spec = (PKG / "android-handoff/integration_spec.md").read_text(encoding="utf-8")
    for required in ("FishRecord.photoUri", "HomeCameraButton.kt", "AIOrbCore.kt", "REAL", "DEFAULT", "LOADING", "FAILURE", "GUEST"):
        require(required in spec, f"Android integration contract missing: {required}")
    require("DESIGN SOURCE" in spec and "DESIGN PREVIEW" in spec and "RUNTIME ASSET" in spec
            and "USER MEDIA" in spec and "REFERENCE ONLY" in spec, "integration asset classes incomplete")
    font_license = PKG / "assets/fonts/OFL-1.1.txt"
    require(font_license.is_file() and "OPEN FONT LICENSE Version 1.1" in font_license.read_text(encoding="utf-8"),
            "Noto font license missing")
    return len(json_paths)


def verify_sha256_sums() -> int:
    sums_path = PKG / "SHA256SUMS.txt"
    expected = {}
    for line in sums_path.read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        digest, relative_path = line.split("  ", 1)
        require(relative_path not in expected, f"duplicate SHA256SUMS entry: {relative_path}")
        expected[relative_path] = digest
    actual = {}
    for path in PKG.rglob("*"):
        if not path.is_file() or path.resolve() == sums_path.resolve():
            continue
        if "__pycache__" in path.parts or path.suffix == ".pyc":
            continue
        relative = path.relative_to(REPO).as_posix()
        actual[relative] = sha(path)
    require(list(expected) == sorted(expected), "SHA256SUMS paths are not lexicographically sorted")
    missing = sorted(set(actual) - set(expected))
    extra = sorted(set(expected) - set(actual))
    require(not missing and not extra, f"SHA256SUMS file set mismatch; missing={missing}, extra={extra}")
    mismatches = [path for path in actual if actual[path] != expected[path]]
    require(not mismatches, f"SHA256SUMS hash mismatch: {mismatches}")
    return len(actual)


def main() -> None:
    verify_frozen_assets()
    old_refs = verify_old_asset_retired()
    verify_avatar_contract()
    verify_photo_orb_contracts()
    responsive_count = verify_renderer_and_previews()
    json_count = verify_json_and_docs()
    sums_count = verify_sha256_sums()
    print("KF00_VERIFY=PASS")
    print(f"frozen_background_master_sha256={EXPECTED_BG}")
    print(f"NH07_master_sha256={EXPECTED_NH07_MASTER}")
    print(f"NH07_runtime_sha256={EXPECTED_NH07_EXPORT}")
    print(f"legacy_avatar_active_refs={old_refs}")
    print("avatar_states=REAL,DEFAULT,LOADING,FAILURE,GUEST")
    print("user_media=FishRecord.photoUri; side_cards=adjacent_FishRecord")
    print("orb=HomeCameraButton/AIOrbCore; screenshot_derived_production_assets=NONE")
    print(f"frozen_background_variants=5 responsive_previews={responsive_count}")
    print(f"json_files={json_count} complete_checksum_files={sums_count}")
    print("SVG_template_paths=PASS default_avatar_pixels=PASS preview_freshness=PASS")
    print("layout_bounds_and_safe_area=PASS")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"KF00_VERIFY=FAIL: {exc}", file=sys.stderr)
        sys.exit(1)
