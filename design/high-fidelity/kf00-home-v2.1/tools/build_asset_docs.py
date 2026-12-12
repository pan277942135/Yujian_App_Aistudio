#!/usr/bin/env python3
"""Build reproducible KF00 source manifests, tokens, and handoff metadata."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path
from PIL import Image

PKG = Path(__file__).resolve().parents[1]
REPO = PKG.parents[2]
BG_DIR = REPO / "design/visual-system/backgrounds"


def sha(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for block in iter(lambda: f.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()


def img(path: Path) -> dict:
    im = Image.open(path)
    return {"size_px": list(im.size), "mode": im.mode, "bytes": path.stat().st_size, "sha256": sha(path)}


def file_info(path: Path) -> dict:
    return {"bytes": path.stat().st_size, "sha256": sha(path)}


def write_json(path: Path, value: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def main() -> None:
    photo = REPO / "app/src/main/assets/home_normal/fish_record/sample_recent_catch.jpg"
    assets = {
        "background": {"id": "GLOBAL_WATER_BACKGROUND_V2_1", "source_file": "00 渔获APP背景.png",
                       "source_sha256": "96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea",
                       "master": "design/visual-system/backgrounds/global_water_background_v2_1_master.png"},
        "home_reference": {"source_file": "00 渔见湖光鱼获首页.png",
                           "source_sha256": "8bb3bb1b4a2303d006bd3f6dbd373a11a02997d97ca64a1d5130c9432847e37c",
                           "not_packaged": True, "purpose": "layout and asset source reference only"},
        "logo": {"source": "app/src/main/res/drawable-nodpi/brand_title_primary.png",
                 "asset": "assets/logo/yujian_logo.png", "file": img(PKG / "assets/logo/yujian_logo.png")},
        "avatar_fallback": {"source": "app/src/main/res/drawable-nodpi/normal_home_default_avatar_v2.png",
                            "asset": "assets/avatar/default_avatar_fallback.png", "description": "generic non-identifiable fallback",
                            "file": img(PKG / "assets/avatar/default_avatar_fallback.png")},
        "avatar_reference": {"status": "NOT_PACKAGED_PUBLIC", "source": "flattened home reference screenshot",
                             "crop_xyxy": [772, 91, 864, 183], "losses": ["low resolution", "screenshot compression", "not an original avatar"]},
        "catch_photo": {"source": "app/src/main/assets/home_normal/fish_record/sample_recent_catch.jpg",
                        "source_sha256": sha(photo), "file": img(photo), "status": "EXISTS_IN_REPOSITORY_NOT_DUPLICATED_IN_KF00_PACKAGE",
                        "contains_recognizable_person": True, "provenance_and_rights": "NOT_VERIFIED",
                        "publication": "Local-only preview; publication requires explicit confirmation under task instructions."},
        "left_side_peek": {"source": "flattened home reference", "crop_xyxy": [0, 553, 109, 1065],
                            "classification": "DERIVED_FROM_FLATTENED_SCREENSHOT", "file": img(PKG / "assets/catch_previews/left_side_peek.png"),
                            "losses": ["reduced-resolution crop", "not the original photo"]},
        "right_side_peek": {"source": "flattened home reference", "crop_xyxy": [829, 553, 941, 1065],
                             "classification": "DERIVED_FROM_FLATTENED_SCREENSHOT", "file": img(PKG / "assets/catch_previews/right_side_peek.png"),
                             "losses": ["reduced-resolution crop", "not the original photo"]},
        "water_crystal_orb": {"source": "flattened home reference", "crop_xyxy": [348, 1364, 590, 1606],
                              "classification": "DERIVED_FROM_FLATTENED_SCREENSHOT", "alpha": "circular outer mask; opaque inside radius 108 px and linear fade to 0 by radius 120 px",
                              "file": img(PKG / "assets/orb/water_crystal_camera_orb_derived.png"),
                              "losses": ["242×242 raster", "inner glass/background is flattened", "original Orb source is needed for production fidelity"]},
        "camera_icon": {"source": "flattened home reference", "crop_xyxy": [425, 1441, 516, 1520],
                        "classification": "DERIVED_FROM_FLATTENED_SCREENSHOT", "file": img(PKG / "assets/icons/camera_icon_gold_derived.png"),
                        "losses": ["raster extraction", "native vector source not found"]},
        "card_outline": {"source": "app/src/main/assets/home_normal/fish_card/fish_card_outline.png",
                         "classification": "REUSED_EXISTING_ASSET", "file": img(PKG / "assets/card/fish_card_outline.png")},
        "card_gradient": {"source": "app/src/main/assets/home_normal/fish_card/fish_card_gradient.png",
                          "classification": "REUSED_EXISTING_ASSET", "file": img(PKG / "assets/card/fish_card_gradient.png")},
        "chevron": {"source": "app/src/main/assets/home_normal_v1_2/assets/icons/all_chevron.svg",
                    "classification": "REUSED_EXISTING_ASSET", "sha256": sha(PKG / "assets/icons/all_chevron.svg")},
        "font": {"source": "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc, TTC index 2",
                 "license": "SIL Open Font License 1.1", "file": file_info(PKG / "assets/fonts/NotoSansCJK-Regular.ttc")}
    }
    write_json(PKG / "source/source_asset_manifest.json", {"id": "YUJIAN_KF00_SOURCE_AUDIT_V1", "repo": "pan277942135/Yujian_App_Aistudio", "branch": "main", "assets": assets})

    bounds = [0, 500, 1150, 1685]
    variants = {}
    for ratio, name, size in [("9x16", "9x16", [1080, 1920]), ("9x18", "9x18", [1080, 2160]),
                              ("9x19.5", "9x19_5", [1080, 2340]), ("9x20", "9x20", [1080, 2400]),
                              ("9x21", "9x21", [1080, 2520])]:
        file = BG_DIR / f"global_water_background_v2_1_{name}.png"
        variants[ratio] = {"file": file.name, "size_px": size, "bytes": file.stat().st_size, "sha256": sha(file)}
    source_sha = sha(BG_DIR / "global_water_background_v2_1_master.png")
    write_json(BG_DIR / "background_slices.json", {"id": "GLOBAL_WATER_BACKGROUND_V2_1", "source": {"file": "00 渔获APP背景.png", "sha256": source_sha, "size_px": [934, 1685]},
        "adaptation": {"method": "width-uniform-scale plus vertical 9-slice", "source_y_boundaries_px": bounds,
                       "horizontal_scale": "target_width_px / 934", "top": "uniformly scaled with aspect preserved",
                       "center": "only low-texture center water may stretch vertically", "bottom": "uniformly scaled with aspect preserved",
                       "color_adjustment": "none", "retouching": "none", "AI_generation": "none"}, "variants": variants})
    write_json(BG_DIR / "background_manifest.json", {"id": "GLOBAL_WATER_BACKGROUND_V2_1", "master": {"file": "global_water_background_v2_1_master.png", **img(BG_DIR / "global_water_background_v2_1_master.png")},
        "source_sha256": source_sha, "expected_source_sha256": "96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea", "derived_variants": variants})

    tokens = {"id": "YUJIAN_DESIGN_TOKENS_V1", "color_sampling_note": "Representative colors sampled from the frozen background, logo/text, and Orb/camera reference assets; the background itself is not color-adjusted.",
        "colors": {"brand_primary": "#063954", "brand_secondary": "#3DCFDB", "water_background_sample": "#6DE0EF", "primary_text": "#063954", "secondary_text": "#466F7E", "glass_border": "#FFFFFFE8", "energy_gold": "#D9AD62"},
        "typography": {"font_family": "Noto Sans CJK SC", "font_license": "SIL OFL 1.1", "logo": "independent image asset", "page_title_sp": 20, "statistics_number_sp": 28, "statistics_label_sp": 14, "recent_title_sp": 21, "species_name_sp": 22, "metadata_sp": 14, "capture_action_sp": 17, "capture_action_weight": "Medium in Android; regular face in raster preview"},
        "components": {"card_corner_radius_dp": 16, "card_border_dp": 2, "card_border_alpha": 0.92, "card_gradient_height_fraction": 0.34, "avatar_dp": [38, 44], "orb_dp": [88, 104], "minimum_touch_target_dp": [48, 48], "spacing_base_dp": 4}}
    write_json(REPO / "design/visual-system/tokens/yujian_design_tokens_v1.json", tokens)

    write_json(PKG / "design/responsive_rules.json", {"width_breakpoints_dp": [
        {"max_exclusive": 360, "class": "Compact", "rule": "reduce gaps and card height while retaining statistics and capture action"},
        {"min_inclusive": 360, "max_inclusive": 411, "class": "Standard", "rule": "reference layout"},
        {"min_inclusive": 412, "max_inclusive": 479, "class": "Expanded", "rule": "increase horizontal breathing room"},
        {"min_inclusive": 480, "max_exclusive": 600, "class": "Large", "max_content_width_dp": 440, "rule": "center a capped column"},
        {"min_inclusive": 600, "class": "Tablet", "max_content_width_dp": 480, "rule": "center a single-column body"}],
        "height_breakpoints_dp": [{"max_exclusive": 700, "class": "Short", "rule": "compress vertical gaps, shorten the card and Orb, allow scrolling for large font scale"},
        {"min_inclusive": 700, "max_exclusive": 850, "class": "Regular", "rule": "standard section rhythm"},
        {"min_inclusive": 850, "class": "Tall", "rule": "use extra height for spacing, not component scaling"}],
        "safe_areas": {"background": "may draw edge-to-edge", "interactive_content": "keep inside WindowInsets.safeDrawing", "handle": ["status bar", "navigation bar", "gesture navigation", "display cutout"]},
        "component_rules": {"main_card_width_fraction": [0.68, 0.72], "main_card_max_width_dp": 340, "tablet_content_max_width_dp": 480, "card_radius_dp": 16, "side_peek_fraction": [0.10, 0.14], "orb_aspect_ratio": 1.0, "minimum_action_target_dp": [48, 48], "layout_units": "dp", "text_units": "sp", "export_units": "px"}})
    write_json(PKG / "design/sample_data.json", {"is_design_sample_not_production_data": True,
        "statistics": [{"value": 12, "label": "累计鱼种", "definition": "已保存且确认的不同鱼种数量"},
                       {"value": 38, "label": "累计鱼获", "definition": "有效保存的鱼获记录总数"},
                       {"value": 7, "label": "记录天数", "definition": "至少存在一条有效鱼获记录的本地自然日数量"}],
        "recent_catch": {"species": "草鱼", "length": "42.6 cm", "weight": "1.28 kg", "time": "昨天 18:20", "location": "浙江·千岛湖"}, "capture_action": "拍照识鱼"})

    # Include the complete OFL text provided by the installed Noto package.
    copyright_file = Path("/usr/share/doc/fonts-noto-cjk/copyright").read_text(encoding="utf-8")
    marker = "License: SIL-1.1\n"
    ofl = copyright_file.split(marker, 1)[1]
    (PKG / "assets/fonts/OFL-1.1.txt").write_text("Noto Sans CJK — SIL Open Font License 1.1\n\n" + ofl, encoding="utf-8")
    (PKG / "assets/catch_photos/README.md").write_text("""# Catch photo source gap\n\nThe exact source JPEG exists at `app/src/main/assets/home_normal/fish_record/sample_recent_catch.jpg`; its hash is recorded in `source/source_asset_manifest.json`. It contains a recognizable person. The repository fixture register marks its provenance and publication rights `NOT_VERIFIED`. The task brief requires explicit confirmation before adding identifiable imagery to this public repository.\n\nThis directory intentionally contains no photo copy. The public preview uses a clearly labeled placeholder. A full local-only preview and ZIP were created outside the Git repository for review.\n""", encoding="utf-8")
    print("KF00 manifests, tokens, and font license written")


if __name__ == "__main__":
    main()
