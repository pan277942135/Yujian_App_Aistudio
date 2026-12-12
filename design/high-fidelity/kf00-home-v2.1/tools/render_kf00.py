#!/usr/bin/env python3
"""Deterministic KF00 preview renderer; public-safe by default.

This script creates design previews, not Android screenshots. Personal source
images are accepted only through explicit CLI paths and are never copied into
the repository by this tool.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
from typing import Optional

from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageOps


PKG = Path(__file__).resolve().parents[1]
REPO = PKG.parents[2]
BG = REPO / "design/visual-system/backgrounds/global_water_background_v2_1_master.png"
FONT = PKG / "assets/fonts/NotoSansCJK-Regular.ttc"
LOGO = PKG / "assets/logo/yujian_logo.png"
AVATAR = REPO / "design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png"
ORB = PKG / "assets/orb/water_crystal_camera_orb_derived.png"
CARD_OUTLINE = PKG / "assets/card/fish_card_outline.png"
GOLD_CAMERA = PKG / "assets/icons/camera_icon_gold_derived.png"

SOURCE_W, SOURCE_H = 934, 1685
SLICE_TOP_END = 500
SLICE_BOTTOM_START = 1150
REFERENCE_HASH = "8bb3bb1b4a2303d006bd3f6dbd373a11a02997d97ca64a1d5130c9432847e37c"
EXPECTED_BACKGROUND_SHA256 = "96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea"


def save_png(image: Image.Image, path: Path) -> None:
    """Write to a sibling temp file, then replace atomically to avoid truncation."""
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(path.stem + ".tmp" + path.suffix)
    image.save(temporary, format="PNG", optimize=True)
    temporary.replace(path)


def font(px: float, bold: bool = False) -> ImageFont.FreeTypeFont:
    # Bundled Noto CJK SC Regular is used for stable Chinese glyphs. Pillow's
    # stroke emulates a restrained medium weight where the design calls for it.
    return ImageFont.truetype(str(FONT), max(1, round(px)), index=2)


def scale_background(master: Image.Image, width: int, height: int) -> Image.Image:
    """Width-scale the source uniformly, then stretch only its low-detail middle."""
    master = master.convert("RGB")
    sx = width / master.width
    top_end = round(SLICE_TOP_END * sx)
    bottom_start = round(SLICE_BOTTOM_START * sx)
    top_h = top_end
    bottom_h = round((master.height - SLICE_BOTTOM_START) * sx)
    # Preserve the top and bottom optical structures; only the low-texture
    # center water receives the variable vertical scale.
    if height < top_h + bottom_h + 1:
        squeeze = (height - 1) / (top_h + bottom_h)
        top_h = max(1, round(top_h * squeeze))
        bottom_h = max(1, height - top_h - 1)
    center_h = max(1, height - top_h - bottom_h)
    top_src = master.crop((0, 0, master.width, SLICE_TOP_END))
    center_src = master.crop((0, SLICE_TOP_END, master.width, SLICE_BOTTOM_START))
    bottom_src = master.crop((0, SLICE_BOTTOM_START, master.width, master.height))
    top = top_src.resize((width, top_h), Image.Resampling.LANCZOS)
    middle = center_src.resize((width, center_h), Image.Resampling.LANCZOS)
    bottom = bottom_src.resize((width, bottom_h), Image.Resampling.LANCZOS)
    out = Image.new("RGB", (width, height))
    out.paste(top, (0, 0))
    out.paste(middle, (0, top_h))
    out.paste(bottom, (0, top_h + center_h))
    return out


def rounded_mask(size: tuple[int, int], radius: int) -> Image.Image:
    mask = Image.new("L", size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius=radius, fill=255)
    return mask


def fit_circle(path: Path, size_px: int) -> Image.Image:
    im = Image.open(path).convert("RGBA")
    im = ImageOps.fit(im, (size_px, size_px), method=Image.Resampling.LANCZOS, centering=(0.5, 0.5))
    mask = Image.new("L", (size_px, size_px), 0)
    ImageDraw.Draw(mask).ellipse((1, 1, size_px - 2, size_px - 2), fill=255)
    im.putalpha(ImageChops_multiply(im.getchannel("A"), mask))
    return im


def ImageChops_multiply(a: Image.Image, b: Image.Image) -> Image.Image:
    # Kept local to avoid any dependency beyond Pillow's core modules.
    return Image.frombytes("L", a.size, bytes((x * y + 127) // 255 for x, y in zip(a.tobytes(), b.tobytes())))


def rounded_photo(src: Image.Image, size: tuple[int, int], radius: int) -> Image.Image:
    source = src.convert("RGB")
    # Blurred fill occupies only the portrait aspect-ratio margins. The sharp
    # foreground is contained in full, preserving the complete fish and person.
    backdrop = ImageOps.fit(source, size, method=Image.Resampling.LANCZOS, centering=(0.5, 0.5))
    backdrop = backdrop.filter(ImageFilter.GaussianBlur(max(8, round(size[0] * 0.018))))
    im = backdrop.convert("RGBA")
    foreground = ImageOps.contain(source, size, method=Image.Resampling.LANCZOS).convert("RGBA")
    im.alpha_composite(foreground, ((size[0] - foreground.width) // 2, (size[1] - foreground.height) // 2))
    im.putalpha(rounded_mask(size, radius))
    return im


def draw_centered(draw: ImageDraw.ImageDraw, xy: tuple[float, float], text: str,
                  fnt: ImageFont.FreeTypeFont, fill, stroke_width: int = 0,
                  stroke_fill=None) -> None:
    draw.text(xy, text, font=fnt, fill=fill, anchor="mm", stroke_width=stroke_width,
              stroke_fill=stroke_fill or fill)


def photo_source(private_photo: Optional[Path]) -> Optional[Image.Image]:
    return Image.open(private_photo).convert("RGB") if private_photo else None


def render_page(width_dp: int, height_dp: int, scale: int = 3,
                private_photo: Optional[Path] = None,
                private_avatar: Optional[Path] = None) -> tuple[Image.Image, dict]:
    width, height = width_dp * scale, height_dp * scale
    canvas = scale_background(Image.open(BG), width, height).convert("RGBA")
    draw = ImageDraw.Draw(canvas, "RGBA")
    short = height_dp < 700
    compact = width_dp < 360
    content_w = min(width_dp, 480 if width_dp >= 600 else 440)
    gutter = max(20, round((width_dp - content_w) / 2 + (16 if width_dp >= 480 else 0)))
    safe_top = 24 if short else 30
    safe_bottom = 24
    header_h = 38 if short else 46
    stats_h = 54 if short else 66
    title_h = 25 if short else 30
    card_w = min(round(content_w * (0.68 if compact else 0.715)), 340)
    card_w = max(210, min(card_w, width_dp - 30))
    card_h = round(card_w / (0.91 if short else 0.85))
    cta_text_h = 21 if short else 24
    orb_d = 88 if short else 98
    gap_base = [6 if short else 14, 12 if short else 28, 7 if short else 14,
                7 if short else 18, 4 if short else 8]
    components_h = header_h + stats_h + title_h + card_h + cta_text_h + orb_d
    remaining = height_dp - safe_top - safe_bottom - components_h - sum(gap_base)
    if remaining < 0:
        card_h = max(190 if short else 230, card_h + remaining)
        components_h = header_h + stats_h + title_h + card_h + cta_text_h + orb_d
        remaining = max(0, height_dp - safe_top - safe_bottom - components_h - sum(gap_base))
    weights = [0.16, 0.28, 0.24, 0.22, 0.10]
    gaps = [v + round(remaining * w) for v, w in zip(gap_base, weights)]
    # Keep the final control inside the bottom safe area, including rounding.
    overflow = safe_top + safe_bottom + components_h + sum(gaps) - height_dp
    if overflow > 0:
        for idx in (4, 3, 2, 1, 0):
            reduction = min(gaps[idx], overflow)
            gaps[idx] -= reduction
            overflow -= reduction
            if overflow <= 0:
                break
    y = safe_top

    # Header: independent brand asset and a circular image/fallback.
    logo = Image.open(LOGO).convert("RGBA")
    logo_target_h = round((24 if short else 28) * scale)
    logo_target_w = round(logo_target_h * logo.width / logo.height)
    logo.thumbnail((round(84 * scale), logo_target_h), Image.Resampling.LANCZOS)
    canvas.alpha_composite(logo, (round(gutter * scale), round(y * scale + (header_h * scale - logo.height) / 2)))
    avatar_d = round((38 if short else 42) * scale)
    if private_avatar:
        # REAL profile media is cropped to a circle and receives the single thin rim.
        avatar = fit_circle(private_avatar, avatar_d)
    else:
        # NH07 is already a circular RGBA asset with a baked white rim; do not crop it
        # again or add a second outline.
        avatar = Image.open(AVATAR).convert("RGBA").resize(
            (avatar_d, avatar_d), Image.Resampling.LANCZOS
        )
    ax = width - round(gutter * scale) - avatar_d
    ay = round((y + (header_h - avatar_d / scale) / 2) * scale)
    canvas.alpha_composite(avatar, (ax, ay))
    if private_avatar:
        draw.ellipse((ax - 2 * scale, ay - 2 * scale, ax + avatar_d + 2 * scale, ay + avatar_d + 2 * scale),
                     outline=(255, 255, 255, 230), width=max(2, scale))
    y += header_h + gaps[0]

    # Three-column statistics.
    stats_top = y
    col_w = content_w / 3
    text_color = (5, 57, 84, 255)
    number_font = font((25 if short else 28) * scale)
    label_font = font((13 if short else 14) * scale)
    for i, (num, label) in enumerate((("12", "累计鱼种"), ("38", "累计鱼获"), ("7", "记录天数"))):
        cx = (gutter + i * col_w + col_w / 2) * scale
        draw_centered(draw, (cx, (stats_top + (21 if short else 24)) * scale), num,
                      number_font, text_color, stroke_width=max(0, scale // 3))
        draw_centered(draw, (cx, (stats_top + (44 if short else 49)) * scale), label, label_font, text_color)
    sep_xs = [(gutter + col_w) * scale, (gutter + 2 * col_w) * scale]
    for sx in sep_xs:
        draw.line((sx, (stats_top + 11) * scale, sx, (stats_top + stats_h - 11) * scale),
                  fill=(61, 207, 220, 145), width=max(1, scale))
    y += stats_h + gaps[1]

    # Section title and all-entry affordance.
    section_top = y
    title_font = font((19 if short else 21) * scale)
    link_font = font((16 if short else 18) * scale)
    draw.text((gutter * scale, (section_top + title_h / 2) * scale), "最近鱼获", font=title_font,
              fill=text_color, anchor="lm", stroke_width=max(0, scale // 4), stroke_fill=text_color)
    draw.text(((width - gutter * scale), (section_top + title_h / 2) * scale), "全部  ›", font=link_font,
              fill=text_color, anchor="rm")
    y += title_h + gaps[2]

    # Neighboring cards are runtime FishRecord media. Until a user supplies
    # authorized review photos, draw explicit placeholders rather than
    # reusing screenshot crops.
    card_x = (width - card_w * scale) // 2
    card_y = round(y * scale)
    card_px_w, card_px_h = card_w * scale, card_h * scale
    side_scale = width / 941
    side_y = card_y + round(37 * side_scale)
    side_w = max(1, round(109 * side_scale))
    side_h = max(1, round(512 * side_scale))
    for side_name in ("left", "right"):
        side_x = 0 if side_name == "left" else width - side_w
        side = Image.new("RGBA", (side_w, side_h), (115, 195, 205, 220))
        side_draw = ImageDraw.Draw(side, "RGBA")
        side_draw.rounded_rectangle(
            (1, 1, side_w - 2, side_h - 2),
            radius=max(4, round(12 * side_scale)),
            fill=(138, 211, 216, 224),
            outline=(255, 255, 255, 190),
            width=max(1, scale),
        )
        draw_centered(
            side_draw,
            (side_w / 2, side_h / 2),
            "用户照片",
            font(max(8, round(8 * side_scale * scale))),
            (14, 76, 94, 245),
        )
        canvas.alpha_composite(side, (side_x, side_y))

    radius = round(16 * scale)
    photo = photo_source(private_photo)
    if photo is not None:
        card = rounded_photo(photo, (card_px_w, card_px_h), radius)
        canvas.alpha_composite(card, (card_x, card_y))
        source_status = "private_photo"
    else:
        # Safe public preview: no fabricated person/fish image is supplied.
        placeholder = Image.new("RGBA", (card_px_w, card_px_h), (109, 192, 201, 255))
        pd = ImageDraw.Draw(placeholder, "RGBA")
        for yy in range(card_px_h):
            t = yy / max(1, card_px_h - 1)
            col = (int(125 - 26*t), int(207 - 35*t), int(213 - 25*t), 255)
            pd.line((0, yy, card_px_w, yy), fill=col)
        placeholder.putalpha(rounded_mask((card_px_w, card_px_h), radius))
        canvas.alpha_composite(placeholder, (card_x, card_y))
        source_status = "safe_placeholder"

    # Darken lower section only so the three lines remain readable.
    overlay_h = round(card_px_h * 0.31)
    overlay = Image.new("RGBA", (card_px_w, overlay_h), (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    for yy in range(overlay_h):
        alpha = round(154 * (yy / max(1, overlay_h - 1)) ** 0.72)
        od.line((0, yy, card_px_w, yy), fill=(0, 37, 51, alpha))
    canvas.alpha_composite(overlay, (card_x, card_y + card_px_h - overlay_h))
    if source_status == "safe_placeholder":
        placeholder_font = font(18 * scale)
        draw_centered(draw, (width / 2, card_y + card_px_h * 0.42), "鱼获照片素材待确认",
                      placeholder_font, (10, 74, 92, 245))
        draw_centered(draw, (width / 2, card_y + card_px_h * 0.50), "安全预览占位，不代表最终视觉",
                      font(12 * scale), (17, 82, 101, 230))
    white = (255, 255, 255, 255)
    fish_font = font((21 if short else 22) * scale)
    details_font = font((13 if short else 14) * scale)
    text_x = card_x + round(18 * scale)
    text_y = card_y + card_px_h - round((15 if short else 18) * scale)
    draw.text((text_x, text_y), "昨天 18:20 · 浙江·千岛湖", font=details_font, fill=white, anchor="ls")
    text_y -= round((23 if short else 25) * scale)
    draw.text((text_x, text_y), "42.6 cm · 1.28 kg", font=details_font, fill=white, anchor="ls")
    text_y -= round((29 if short else 32) * scale)
    draw.text((text_x, text_y), "草鱼", font=fish_font, fill=white, anchor="ls")
    # The independent outline asset is a native-size reference; draw a crisp
    # vector white border at the target density to keep the card editable.
    draw.rounded_rectangle((card_x, card_y, card_x + card_px_w - 1, card_y + card_px_h - 1),
                           radius=radius, outline=(255, 255, 255, 238), width=max(2, scale))
    y = card_y / scale + card_h + gaps[3]

    # Capture action: text remains outside the 1:1 crystal orb.
    draw_centered(draw, (width / 2, (y + cta_text_h / 2) * scale), "拍照识鱼",
                  font(17 * scale), (255, 255, 255, 255), stroke_width=0)
    y += cta_text_h + gaps[4]
    orb_px = orb_d * scale
    orb_im = Image.open(ORB).convert("RGBA").resize((orb_px, orb_px), Image.Resampling.LANCZOS)
    orb_x = (width - orb_px) // 2
    orb_y = round(y * scale)
    # Soft shadow gives separation without adding new visual objects.
    shadow = Image.new("RGBA", (orb_px + 12 * scale, orb_px + 12 * scale), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).ellipse((6 * scale, 7 * scale, orb_px + 6 * scale, orb_px + 7 * scale), fill=(0, 61, 78, 48))
    shadow = shadow.filter(ImageFilter.GaussianBlur(5 * scale))
    canvas.alpha_composite(shadow, (orb_x - 6 * scale, orb_y - 4 * scale))
    canvas.alpha_composite(orb_im, (orb_x, orb_y))

    geometry = {
        "width_dp": width_dp, "height_dp": height_dp, "scale": scale,
        "safe_top_dp": safe_top, "safe_bottom_dp": safe_bottom,
        "card": {"x_dp": round(card_x / scale, 2), "y_dp": round(card_y / scale, 2),
                 "width_dp": card_w, "height_dp": card_h, "radius_dp": 16},
        "orb": {"x_dp": round(orb_x / scale, 2), "y_dp": round(orb_y / scale, 2),
                "width_dp": orb_d, "height_dp": orb_d},
        "minimum_action_target_dp": 48,
        "source_status": source_status,
        "side_photo_status": "USER_PROVIDED_AT_RUNTIME_PLACEHOLDER",
        "avatar": {
            "x_px": ax, "y_px": ay, "size_px": avatar_d,
            "state": "REAL_PRIVATE_PREVIEW" if private_avatar else "DEFAULT_NH07",
            "source": "private input" if private_avatar else "NH07 master",
            "additional_rim": bool(private_avatar),
        },
        "card_inside_width": card_x >= 0 and card_x + card_px_w <= width,
        "orb_inside_safe_area": orb_y >= safe_top * scale and orb_y + orb_px <= height - safe_bottom * scale,
        "layout_end_dp": round((orb_y + orb_px) / scale, 2),
    }
    return canvas.convert("RGB"), geometry


RESPONSIVE = [(320, 568), (360, 640), (360, 720), (360, 800), (393, 873),
              (412, 915), (480, 960), (600, 960)]


def generate_background_variants() -> dict:
    """Verify frozen shared background exports without writing to their directory."""
    out_dir = BG.parent
    manifest_path = out_dir / "background_manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    master = manifest["master"]
    if (master["sha256"] != EXPECTED_BACKGROUND_SHA256
            or manifest.get("source_sha256") != EXPECTED_BACKGROUND_SHA256
            or sha256_file(BG) != EXPECTED_BACKGROUND_SHA256):
        raise ValueError("Frozen background master SHA-256 mismatch; refusing to write or replace shared assets.")
    verified = {}
    for ratio, spec in manifest["derived_variants"].items():
        path = out_dir / spec["file"]
        if not path.is_file() or sha256_file(path) != spec["sha256"]:
            raise ValueError(f"Frozen background variant changed or is missing: {spec['file']}")
        image = Image.open(path)
        image.load()
        if list(image.size) != spec["size_px"]:
            raise ValueError(f"Frozen background variant dimensions mismatch: {spec['file']}")
        verified[ratio] = {
            "path": spec["file"],
            "size_px": spec["size_px"],
            "sha256": spec["sha256"],
            "action": "PRESERVED_AND_VERIFIED",
        }
    return verified


def sha256_file(path: Path) -> str:
    import hashlib
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def render_responsive(out_dir: Path, private_photo: Optional[Path] = None,
                      private_avatar: Optional[Path] = None, scale: int = 3) -> list[dict]:
    out_dir.mkdir(parents=True, exist_ok=True)
    records = []
    for w, h in RESPONSIVE:
        image, geometry = render_page(w, h, scale, private_photo, private_avatar)
        suffix = "private" if private_photo or private_avatar else "safe"
        out = out_dir / f"kf00_{w}x{h}dp_{suffix}.png"
        save_png(image, out)
        records.append({"path": str(out), **geometry})
    return records


def make_overview(records: list[dict], output: Path) -> None:
    montage = Image.new("RGB", (800, 1600), "#e8f7f7")
    for i, record in enumerate(records):
        source = Image.open(record["path"]).convert("RGB")
        source.thumbnail((260, 316), Image.Resampling.LANCZOS)
        x0, y0 = (i % 2) * 400, (i // 2) * 400
        d = ImageDraw.Draw(montage)
        d.text((x0 + 200, y0 + 24), f"{record['width_dp']} × {record['height_dp']} dp", font=font(22), fill="#123f5a", anchor="mm")
        montage.paste(source, (x0 + (400 - source.width) // 2, y0 + 52))
    save_png(montage, output)


def write_layout_json(out: Path) -> None:
    obj = {
        "id": "KF00_HOME_V2_1", "design_canvas_px": [1080, 2400],
        "reference_dp": [360, 800], "export_scale": 3,
        "units": {"layout": "dp", "text": "sp", "export": "px"},
        "elements": [
            {"id": "L01_background", "kind": "nine_slice_image", "asset": "../../../visual-system/backgrounds/global_water_background_v2_1_master.png", "bounds_dp": [0, 0, 360, 800]},
            {"id": "L02_logo", "kind": "image", "bounds_dp": [32, 38, 76, 27], "fit": "contain"},
            {"id": "L03_avatar", "kind": "stateful_profile_avatar", "bounds_dp": [286, 34, 42, 42], "shape": "circle",
             "default_asset": "../../../pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png",
             "android_runtime_asset": "app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png",
             "states": {
                 "REAL": "authenticated user profile media; takes precedence after successful decode",
                 "DEFAULT": "NH07",
                 "LOADING": "NH07 with a subtle loading indicator",
                 "FAILURE": "NH07",
                 "GUEST": "independent Guest avatar; never replaced by NH07",
             },
             "fit": "preserve source ratio and alpha; baked white rim; no additional mask or rim"},
            {"id": "L04_statistics", "kind": "native_text", "columns": ["12 / 累计鱼种", "38 / 累计鱼获", "7 / 记录天数"]},
            {"id": "L05_recent_header", "kind": "native_text", "title": "最近鱼获", "action": "全部 >"},
            {"id": "L06_catch_photo", "kind": "user_uploaded_fish_record_photo", "source": "FishRecord.photoUri",
             "status": "USER_PROVIDED_AT_RUNTIME", "fit": "contain_full_original_fish",
             "preview": "explicit placeholder until a user supplies an authorized review photo"},
            {"id": "L07_side_peeks", "kind": "neighboring_user_fish_record_photos", "visible_fraction_each": 0.12,
             "production_source": "adjacent FishRecord.photoUri values",
             "preview": "explicit user-photo placeholders; screenshot crops are REFERENCE ONLY"},
            {"id": "L08_card_outline", "kind": "vector_shape", "corner_radius_dp": 16, "stroke": "white/90%"},
            {"id": "L09_card_gradient", "kind": "native_vertical_gradient", "coverage_fraction": 0.34},
            {"id": "L10_catch_metadata", "kind": "native_text", "values": ["草鱼", "42.6 cm · 1.28 kg", "昨天 18:20", "浙江·千岛湖"]},
            {"id": "L11_capture_title", "kind": "native_text", "value": "拍照识鱼", "font_size_sp": 17, "weight": "Medium"},
            {"id": "L12_crystal_orb", "kind": "existing_compose_component",
             "component": "app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt",
             "renderer": "app/src/main/java/com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore.kt",
             "design_authority": "design/system/components/ai_orb_core/README.md",
             "preview_asset": "assets/orb/water_crystal_camera_orb_derived.png",
             "preview_role": "REFERENCE ONLY; static screenshot-derived reference"},
            {"id": "L13_camera_icon", "kind": "included_in_existing_capture_component",
             "component": "HomeCameraButton / Primary Capture Button V1.1",
             "production_rule": "do not create a separate production camera icon",
             "preview_asset": "assets/icons/camera_icon_gold_derived.png",
             "preview_role": "REFERENCE ONLY; screenshot-derived"}
        ],
        "avatar_authority": "NH07_DEFAULT_AVATAR_V1",
        "sample_data_not_production": True,
        "safe_preview_contains_placeholder": True,
        "asset_classes": ["DESIGN SOURCE", "DESIGN PREVIEW", "RUNTIME ASSET", "USER MEDIA", "REFERENCE ONLY"],
        "asset_authority_revision": "KF00_ASSET_AUTHORITY_CORRECTION_V2"
    }
    out.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def write_svg(path: Path) -> None:
    # SVG remains editable: labels, card geometry and gradient are native SVG;
    # private photograph/avatar are omitted from this public-safe design source.
    content = '''<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="1080" height="2400" viewBox="0 0 1080 2400">
  <title>KF00 Home V2.1 — editable public-safe source; NH07 is the default avatar authority</title>
  <defs>
    <linearGradient id="cardFade" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#002b3c" stop-opacity="0"/><stop offset="1" stop-color="#002b3c" stop-opacity="0.78"/></linearGradient>
    <clipPath id="cardClip"><rect x="284" y="590" width="512" height="604" rx="48"/></clipPath>
  </defs>
  <g id="L01-background"><image x="0" y="0" width="1080" height="2400" href="../../../visual-system/backgrounds/global_water_background_v2_1_9x20.png"/></g>
  <g id="L02-brand"><image x="96" y="92" width="252" height="84" preserveAspectRatio="xMinYMid meet" href="../assets/logo/yujian_logo.png"/><image id="L03-default-avatar-NH07" x="858" y="96" width="126" height="126" preserveAspectRatio="xMidYMid meet" href="../../../pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png"/></g>
  <g id="L04-statistics" font-family="Noto Sans CJK SC, sans-serif" fill="#063954" text-anchor="middle"><text x="245" y="414" font-size="84">12</text><text x="245" y="476" font-size="42">累计鱼种</text><text x="540" y="414" font-size="84">38</text><text x="540" y="476" font-size="42">累计鱼获</text><text x="835" y="414" font-size="84">7</text><text x="835" y="476" font-size="42">记录天数</text><path d="M392 398v70M688 398v70" stroke="#3dcfdb" stroke-opacity=".7" stroke-width="4"/></g>
  <g id="L05-recent-header" font-family="Noto Sans CJK SC, sans-serif" fill="#063954"><text x="96" y="754" font-size="63">最近鱼获</text><text x="984" y="754" font-size="54" text-anchor="end">全部 ›</text></g>
  <g id="L07-neighboring-user-photo-placeholders" font-family="Noto Sans CJK SC, sans-serif" text-anchor="middle"><rect x="0" y="928" width="125" height="588" rx="30" fill="#8ad3d8" fill-opacity=".88" stroke="#fff" stroke-opacity=".75" stroke-width="4"/><text x="62" y="1240" font-size="30" fill="#12485d">用户照片</text><rect x="955" y="928" width="125" height="588" rx="30" fill="#8ad3d8" fill-opacity=".88" stroke="#fff" stroke-opacity=".75" stroke-width="4"/><text x="1017" y="1240" font-size="30" fill="#12485d">用户照片</text></g>
  <g id="L06-catch-photo-placeholder"><rect x="154" y="885" width="771" height="906" rx="48" fill="#75c9d2"/><text x="540" y="1280" font-family="Noto Sans CJK SC, sans-serif" font-size="48" text-anchor="middle" fill="#12485d">鱼获照片素材待确认</text><text x="540" y="1344" font-family="Noto Sans CJK SC, sans-serif" font-size="34" text-anchor="middle" fill="#12485d">公开安全预览占位</text><rect x="154" y="1483" width="771" height="308" fill="url(#cardFade)"/></g>
  <g id="L08-card-outline"><rect x="154" y="885" width="771" height="906" rx="48" fill="none" stroke="#fff" stroke-opacity=".92" stroke-width="6"/></g>
  <g id="L10-catch-metadata" font-family="Noto Sans CJK SC, sans-serif" fill="#fff"><text x="208" y="1507" font-size="66">草鱼</text><text x="208" y="1581" font-size="42">42.6 cm · 1.28 kg</text><text x="208" y="1653" font-size="42">昨天 18:20 · 浙江·千岛湖</text></g>
  <g id="L11-capture-title" font-family="Noto Sans CJK SC, sans-serif" fill="#fff" text-anchor="middle"><text x="540" y="1972" font-size="51">拍照识鱼</text></g>
  <g id="L12-crystal-orb" data-production-component="HomeCameraButton / AIOrbCore" data-preview-role="REFERENCE ONLY"><image x="393" y="2034" width="294" height="294" href="../assets/orb/water_crystal_camera_orb_derived.png"/></g>
  <g id="L13-camera-icon" data-production-component="included in HomeCameraButton" data-preview-role="REFERENCE ONLY"/>
</svg>
'''
    path.write_text(content, encoding="utf-8")


def parse_args() -> argparse.Namespace:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--width-dp", type=int, default=360)
    ap.add_argument("--height-dp", type=int, default=800)
    ap.add_argument("--scale", type=int, default=3)
    ap.add_argument("--output", type=Path, default=PKG / "previews/KF00_HOME_V2_1_1080x2400.png")
    ap.add_argument("--private-catch-photo", type=Path, help="Local-only photo input; never copied or committed by this script.")
    ap.add_argument("--private-avatar", type=Path, help="Local-only avatar input; never copied or committed by this script.")
    ap.add_argument("--generate-backgrounds", action="store_true", help="Verify the five frozen shared background variants without rewriting them.")
    ap.add_argument("--all-responsive", action="store_true", help="Generate all eight preview sizes and a comparison overview.")
    ap.add_argument("--preview-dir", type=Path, default=PKG / "previews/responsive")
    return ap.parse_args()


def main() -> None:
    args = parse_args()
    PKG.joinpath("design").mkdir(parents=True, exist_ok=True)
    write_layout_json(PKG / "design/kf00_layout.json")
    write_svg(PKG / "design/KF00_HOME_V2_1.svg")
    if args.generate_backgrounds:
        print(json.dumps({"background_variants": generate_background_variants()}, indent=2))
    if args.all_responsive:
        records = render_responsive(args.preview_dir, args.private_catch_photo, args.private_avatar, args.scale)
        overview = args.preview_dir.parent / ("responsive_overview_private.png" if args.private_catch_photo or args.private_avatar else "responsive_overview.png")
        make_overview(records, overview)
        print(json.dumps({"responsive_previews": records, "overview": str(overview)}, ensure_ascii=False, indent=2))
    if (args.private_catch_photo or args.private_avatar) and args.output == PKG / "previews/KF00_HOME_V2_1_1080x2400.png":
        args.output = PKG / "previews/KF00_HOME_V2_1_1080x2400_private.png"
    args.output.parent.mkdir(parents=True, exist_ok=True)
    image, geometry = render_page(args.width_dp, args.height_dp, args.scale,
                                  args.private_catch_photo, args.private_avatar)
    save_png(image, args.output)
    print(json.dumps({"output": str(args.output), **geometry}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
