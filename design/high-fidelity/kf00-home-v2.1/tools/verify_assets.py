#!/usr/bin/env python3
"""Validate KF00 hashes, dimensions, safe preview coverage, and layout bounds."""
from __future__ import annotations

import hashlib
import importlib.util
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET
from PIL import Image

PKG = Path(__file__).resolve().parents[1]
REPO = PKG.parents[2]
BG_DIR = REPO / "design/visual-system/backgrounds"
EXPECTED_BG = "96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea"
NH07_MASTER = REPO / "design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png"
NH07_RUNTIME = REPO / "app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png"
EXPECTED_NH07_MASTER = "12ec5fc8c1a08723ea461edf327870df19b7dfe309587b18b6de28c9f701b643"
EXPECTED_NH07_RUNTIME = "b79dc7eaa6da78722cedb240b35985871c422531b3d452efaa5fba9aa3eeb7c2"
RESPONSIVE = [(320, 568), (360, 640), (360, 720), (360, 800), (393, 873), (412, 915), (480, 960), (600, 960)]


def sha(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for block in iter(lambda: f.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()


def require(ok: bool, message: str) -> None:
    if not ok:
        raise AssertionError(message)


def image_size(path: Path) -> tuple[int, int]:
    image = Image.open(path)
    image.load()  # catch truncated PNGs as well as wrong dimensions
    return image.size


def main() -> None:
    master = BG_DIR / "global_water_background_v2_1_master.png"
    require(sha(master) == EXPECTED_BG, "frozen background master SHA-256 mismatch")
    require(image_size(master) == (934, 1685), "frozen background master size mismatch")
    require(sha(NH07_MASTER) == EXPECTED_NH07_MASTER, "NH07 master SHA-256 mismatch")
    require(image_size(NH07_MASTER) == (1254, 1254), "NH07 master dimensions mismatch")
    require(sha(NH07_RUNTIME) == EXPECTED_NH07_RUNTIME, "NH07 Android runtime export SHA-256 mismatch")
    require(image_size(NH07_RUNTIME) == (192, 192), "NH07 Android runtime export dimensions mismatch")
    source_manifest = json.loads((PKG / "source/source_asset_manifest.json").read_text(encoding="utf-8"))
    require(source_manifest["assets"]["avatar_fallback"]["id"] == "NH07_DEFAULT_AVATAR_V1", "KF00 default avatar authority must be NH07")
    require(source_manifest["assets"]["water_crystal_orb"]["status"] == "EXISTING_IMPLEMENTATION_REUSED", "Orb must reuse existing implementation")
    bg_expected = {"9x16": (1080, 1920), "9x18": (1080, 2160), "9x19_5": (1080, 2340), "9x20": (1080, 2400), "9x21": (1080, 2520)}
    for suffix, size in bg_expected.items():
        path = BG_DIR / f"global_water_background_v2_1_{suffix}.png"
        require(path.exists() and image_size(path) == size, f"background variant missing, truncated, or wrong dimensions: {suffix}")

    canonical = PKG / "previews/KF00_HOME_V2_1_1080x2400.png"
    require(canonical.exists() and image_size(canonical) == (1080, 2400), "canonical 1080×2400 preview missing, truncated, or wrong size")
    require("鱼获照片素材待确认" in (PKG / "design/KF00_HOME_V2_1.svg").read_text(encoding="utf-8"), "public SVG must disclose the private photo source gap")
    svg_path = PKG / "design/KF00_HOME_V2_1.svg"
    svg_text = svg_path.read_text(encoding="utf-8")
    require("拍照识鱼" in svg_text and "记录下一条鱼" not in svg_text, "SVG capture CTA mismatch")
    root = ET.parse(svg_path).getroot()
    for node in root.iter():
        href = node.attrib.get("href") or node.attrib.get("{http://www.w3.org/1999/xlink}href")
        if href and not href.startswith("data:"):
            require((svg_path.parent / href).resolve().exists(), f"SVG linked asset missing: {href}")
    json_paths = list(PKG.rglob("*.json")) + list(BG_DIR.rglob("*.json"))
    json_paths += list((REPO / "design/visual-system/tokens").rglob("*.json"))
    for path in json_paths:
        json.loads(path.read_text(encoding="utf-8"))
    sample = json.loads((PKG / "design/sample_data.json").read_text(encoding="utf-8"))
    require(sample["capture_action"] == "拍照识鱼", "capture CTA text mismatch")
    require([x["label"] for x in sample["statistics"]] == ["累计鱼种", "累计鱼获", "记录天数"], "statistics labels mismatch")
    require(sample["recent_catch"] == {"species": "草鱼", "length": "42.6 cm", "weight": "1.28 kg", "time": "昨天 18:20", "location": "浙江·千岛湖"}, "recent catch sample content mismatch")
    require(not list((PKG / "assets/catch_photos").glob("*.jpg")) and not list((PKG / "assets/catch_photos").glob("*.png")), "personal catch photo must not be copied into the public package")

    for w, h in RESPONSIVE:
        path = PKG / f"previews/responsive/kf00_{w}x{h}dp_safe.png"
        require(path.exists() and image_size(path) == (w * 3, h * 3), f"responsive preview missing, truncated, or wrong dimensions: {w}x{h}")

    spec = importlib.util.spec_from_file_location("render_kf00", PKG / "tools/render_kf00.py")
    module = importlib.util.module_from_spec(spec)
    assert spec and spec.loader
    spec.loader.exec_module(module)
    require(module.AVATAR.resolve() == NH07_MASTER.resolve(), "renderer must use canonical NH07 master")
    for w, h in RESPONSIVE:
        _, geometry = module.render_page(w, h, 1)
        require(geometry["card_inside_width"], f"card outside viewport: {w}x{h}")
        require(geometry["orb_inside_safe_area"], f"Orb crosses bottom safe area: {w}x{h}")
        require(geometry["orb"]["width_dp"] == geometry["orb"]["height_dp"], f"Orb aspect ratio is not 1:1: {w}x{h}")
        require(geometry["minimum_action_target_dp"] >= 48, f"action target below 48dp: {w}x{h}")

    license_file = PKG / "assets/fonts/OFL-1.1.txt"
    require(license_file.exists() and "OPEN FONT LICENSE Version 1.1" in license_file.read_text(encoding="utf-8"), "Noto font license missing")
    print("KF00_VERIFY=PASS")
    print(f"background_master_sha256={sha(master)}")
    print(f"NH07_master_sha256={sha(NH07_MASTER)}")
    print(f"NH07_runtime_sha256={sha(NH07_RUNTIME)}")
    print(f"background_variants={len(bg_expected)} responsive_previews={len(RESPONSIVE)}")
    print(f"json_files={len(json_paths)} svg_links=PASS")
    print("public_package_personal_photo_copy=NONE")
    print("layout_bounds_and_safe_area=PASS")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"KF00_VERIFY=FAIL: {exc}", file=sys.stderr)
        sys.exit(1)
