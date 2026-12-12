#!/usr/bin/env python3
"""Deterministic KF01 V2.3 design-preview renderer.

The camera slot is intentionally transparent over the shared background; this
renderer never fabricates a CameraX frame. UI geometry is read from the KF01
layout and responsive JSON contracts. Outputs are design previews, not APK or
runtime evidence.
"""
from __future__ import annotations

import argparse
import json
import math
from pathlib import Path
from typing import Any

from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageOps

PKG = Path(__file__).resolve().parents[1]
REPO = PKG.parents[2]
LAYOUT = PKG / "design/kf01_layout.json"
RULES = PKG / "design/responsive_rules.json"
TOKENS = PKG / "tokens/kf01_camera_tokens_v1.json"
FONT = REPO / "design/high-fidelity/kf00-home-v2.1/assets/fonts/NotoSansCJK-Regular.ttc"
SOURCE = PKG / "source/KF01_V2_3_frozen_master.png"
ORB = PKG / "assets/orb/capture_orb_v2_3_master.png"
ALBUM = PKG / "assets/album/album_thumbnail_preview.png"
BG_DIR = REPO / "design/visual-system/backgrounds"
RESPONSIVE_SIZES = [(320, 568), (360, 640), (360, 720), (360, 800),
                    (393, 873), (412, 915), (480, 960), (600, 960)]

with LAYOUT.open(encoding="utf-8") as f:
    DESIGN = json.load(f)
with RULES.open(encoding="utf-8") as f:
    RESPONSIVE = json.load(f)
with TOKENS.open(encoding="utf-8") as f:
    COLOR_TOKENS = json.load(f)["tokens"]


def save_png(image: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.stem + ".tmp" + path.suffix)
    image.save(tmp, format="PNG", optimize=False, compress_level=6)
    tmp.replace(path)


def font(px: float) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(str(FONT), max(1, round(px)), index=2)


def rgba(hex_color: str, alpha: int = 255) -> tuple[int, int, int, int]:
    raw = hex_color.lstrip("#")
    return (int(raw[0:2], 16), int(raw[2:4], 16), int(raw[4:6], 16), alpha)


def choose_background(width_px: int, height_px: int) -> Image.Image:
    ratio = width_px / height_px
    variants = {
        "9x16": ("global_water_background_v2_1_9x16.png", 9 / 16),
        "9x18": ("global_water_background_v2_1_9x18.png", 9 / 18),
        "9x19.5": ("global_water_background_v2_1_9x19_5.png", 9 / 19.5),
        "9x20": ("global_water_background_v2_1_9x20.png", 9 / 20),
        "9x21": ("global_water_background_v2_1_9x21.png", 9 / 21),
    }
    name, _ = min(variants.values(), key=lambda item: abs(math.log(ratio / item[1])))
    src = Image.open(BG_DIR / name).convert("RGB")
    # Uniform cover-crop only. Preserve the top water surface on extra-wide screens.
    centering = (0.5, 0.0 if ratio > src.width / src.height else 0.5)
    return ImageOps.fit(src, (width_px, height_px), method=Image.Resampling.LANCZOS,
                        centering=centering).convert("RGBA")


def layout_for(width_dp: int, height_dp: int) -> dict[str, Any]:
    base = DESIGN["reference_canvas_dp"]
    top = RESPONSIVE["header"]["description_bottom_dp"]
    panel_h = RESPONSIVE["bottom_panel"]["height_dp"]
    panel_top = max(0, height_dp - panel_h)
    zoom_h = RESPONSIVE["zoom_control"]["height_dp"]
    zoom_center_y = panel_top - RESPONSIVE["zoom_control"]["panel_gap_dp"] - zoom_h / 2
    zoom_top = zoom_center_y - zoom_h / 2
    max_frame_w = (RESPONSIVE["large_screen"]["content_max_width_dp"]
                   if width_dp >= 600 else RESPONSIVE["large_screen"]["phone_max_width_dp"])
    side_gutter = RESPONSIVE["framing"]["side_gutter_dp"]
    frame_w = min(float(width_dp - side_gutter * 2), float(max_frame_w))
    frame_w = max(0.0, frame_w)
    desired_h = frame_w * RESPONSIVE["framing"]["height_to_width_ratio"]
    vertical_gap = RESPONSIVE["framing"]["minimum_vertical_gap_dp"]
    max_frame_h = max(0.0, zoom_top - top - vertical_gap)
    frame_h = min(desired_h, max_frame_h)
    center_y = (top + zoom_top) / 2 + RESPONSIVE["framing"]["center_offset_dp"]
    frame_x = (width_dp - frame_w) / 2
    frame_y = center_y - frame_h / 2
    content_max = RESPONSIVE["large_screen"]["content_max_width_dp"] if width_dp >= 600 else RESPONSIVE["large_screen"]["phone_max_width_dp"]
    content_w = min(float(width_dp), float(content_max))
    action_offset = min(content_w * RESPONSIVE["actions"]["side_offset_fraction"],
                        content_w / 2 - RESPONSIVE["actions"]["touch_target_dp"] / 2)
    panel_top = max(0.0, float(panel_top))
    s = RESPONSIVE["system_ui"]
    return {
        "screen_dp": {"width": width_dp, "height": height_dp},
        "safe_insets_dp": {"top": s["top_inset_dp"], "bottom": s["bottom_inset_dp"],
                            "left": s["side_inset_dp"], "right": s["side_inset_dp"]},
        "header": {
            "back_touch_target": _rect(RESPONSIVE["header"]["back_center_x_dp"],
                                        RESPONSIVE["header"]["back_center_y_dp"],
                                        RESPONSIVE["header"]["back_touch_target_dp"],
                                        RESPONSIVE["header"]["back_touch_target_dp"]),
            "title_center_dp": [width_dp / 2, RESPONSIVE["header"]["title_center_y_dp"]],
            "description_center_dp": [width_dp / 2, RESPONSIVE["header"]["description_center_y_dp"]],
        },
        "camera_preview_slot": {"x": round(frame_x, 2), "y": round(frame_y, 2),
                                 "width": round(frame_w, 2), "height": round(frame_h, 2),
                                 "ratio": round(frame_w / frame_h, 4) if frame_h else None,
                                 "runtime_only": True, "static_preview_content": "transparent; shared background remains visible"},
        "viewfinder": {"x": round(frame_x, 2), "y": round(frame_y, 2),
                       "width": round(frame_w, 2), "height": round(frame_h, 2)},
        "zoom_control": {"x": round(width_dp / 2 - RESPONSIVE["zoom_control"]["width_dp"] / 2, 2),
                         "y": round(zoom_top, 2),
                         "width": RESPONSIVE["zoom_control"]["width_dp"], "height": zoom_h,
                         "center_dp": [width_dp / 2, round(zoom_center_y, 2)]},
        "bottom_panel": {"x": 0, "y": round(panel_top, 2), "width": width_dp,
                         "height": height_dp - panel_top, "corner_radius_top_dp": 0},
        "actions": {
            "album": {"center_dp": [round(width_dp / 2 - action_offset, 2),
                                     round(panel_top + RESPONSIVE["actions"]["album_center_from_panel_top_dp"], 2)],
                      "thumbnail_size_dp": RESPONSIVE["actions"]["album_thumbnail_size_dp"],
                      "label_center_y_dp": round(panel_top + RESPONSIVE["actions"]["label_center_from_panel_top_dp"], 2),
                      "touch_target_dp": [RESPONSIVE["actions"]["touch_target_dp"]] * 2},
            "orb": {"center_dp": [width_dp / 2, round(panel_top + RESPONSIVE["actions"]["orb_center_from_panel_top_dp"], 2)],
                    "image_size_dp": RESPONSIVE["actions"]["orb_image_size_dp"],
                    "touch_target_dp": [RESPONSIVE["actions"]["orb_touch_target_dp"]] * 2},
            "flash": {"center_dp": [round(width_dp / 2 + action_offset, 2),
                                     round(panel_top + RESPONSIVE["actions"]["flash_center_from_panel_top_dp"], 2)],
                      "circle_size_dp": RESPONSIVE["actions"]["flash_circle_size_dp"],
                      "label_center_y_dp": round(panel_top + RESPONSIVE["actions"]["label_center_from_panel_top_dp"], 2),
                      "touch_target_dp": [RESPONSIVE["actions"]["touch_target_dp"]] * 2},
        },
        "system_gesture_indicator_preview_only": {
            "center_dp": [width_dp / 2, height_dp - s["gesture_indicator_bottom_offset_dp"]],
            "size_dp": [s["gesture_indicator_width_dp"], s["gesture_indicator_height_dp"]],
        },
        "font_scale": 1.0,
        "render_scale": 3,
        "static_preview_camera_frame": False,
    }


def _rect(cx: float, cy: float, w: float, h: float) -> dict[str, float]:
    return {"x": round(cx - w / 2, 2), "y": round(cy - h / 2, 2), "width": w, "height": h}


def _line_with_round_caps(draw: ImageDraw.ImageDraw, points: list[tuple[float, float]],
                          fill: tuple[int, int, int, int], width: int) -> None:
    pts = [(round(x), round(y)) for x, y in points]
    draw.line(pts, fill=fill, width=width, joint="curve")
    radius = max(1, width // 2)
    for x, y in (pts[0], pts[-1]):
        draw.ellipse((x - radius, y - radius, x + radius, y + radius), fill=fill)


def _sample_arc(cx: float, cy: float, radius: float, a0: float, a1: float,
                steps: int = 20) -> list[tuple[float, float]]:
    return [(cx + radius * math.cos(math.radians(a0 + (a1 - a0) * i / steps)),
             cy + radius * math.sin(math.radians(a0 + (a1 - a0) * i / steps)))
            for i in range(steps + 1)]


def _corner_paths(x: float, y: float, w: float, h: float, scale: int,
                  rules: dict[str, Any]) -> list[list[tuple[float, float]]]:
    arm_x = min(rules["corner_arm_dp"], w / 3)
    arm_y = min(rules["corner_arm_dp"], h / 3)
    r = min(rules["corner_radius_dp"], arm_x * 0.46, arm_y * 0.50)
    x0, y0, x1, y1 = x * scale, y * scale, (x + w) * scale, (y + h) * scale
    ax, ay, rr = arm_x * scale, arm_y * scale, r * scale
    paths=[]
    p=[(x0+ax,y0),(x0+rr,y0)];p+=_sample_arc(x0+rr,y0+rr,rr,-90,-180);p += [(x0,y0+ay)];paths.append(p)
    p=[(x1-ax,y0),(x1-rr,y0)];p+=_sample_arc(x1-rr,y0+rr,rr,-90,0);p += [(x1,y0+ay)];paths.append(p)
    p=[(x0,y1-ay),(x0,y1-rr)];p+=_sample_arc(x0+rr,y1-rr,rr,180,90);p += [(x0+ax,y1)];paths.append(p)
    p=[(x1,y1-ay),(x1,y1-rr)];p+=_sample_arc(x1-rr,y1-rr,rr,0,90);p += [(x1-ax,y1)];paths.append(p)
    return paths


def _draw_viewfinder(canvas: Image.Image, geom: dict[str, Any], scale: int) -> None:
    rules = RESPONSIVE["framing"]
    x,y,w,h=(geom[k] for k in ("x","y","width","height"))
    paths = _corner_paths(x,y,w,h,scale,rules)
    stroke = max(1,round(rules["stroke_width_dp"]*scale))
    layer=Image.new("RGBA",canvas.size,(0,0,0,0));ld=ImageDraw.Draw(layer)
    for path in paths:_line_with_round_caps(ld,path,(255,255,255,245),stroke)
    glow=layer.filter(ImageFilter.GaussianBlur(max(1,round(rules["glow_blur_dp"]*scale))))
    # A subtle white bloom is part of the frozen corner treatment, never a second frame.
    alpha=glow.getchannel("A").point(lambda value: round(value*rules["glow_alpha"]))
    glow.putalpha(alpha);canvas.alpha_composite(glow);canvas.alpha_composite(layer)


def draw_icon_back(canvas: Image.Image, cx: float, cy: float, size: float, scale: int) -> None:
    d=ImageDraw.Draw(canvas,"RGBA");ink=rgba(COLOR_TOKENS["primary_text"])
    x=(cx-size/2)*scale;y=(cy-size/2)*scale;sz=size*scale;sw=max(1,round(2.6*scale))
    pts=[(x+sz*.67,y+sz*.18),(x+sz*.32,y+sz*.50),(x+sz*.67,y+sz*.82)]
    _line_with_round_caps(d,pts,ink,sw)


def draw_zoom_icon(canvas: Image.Image, cx: float, cy: float, size: float, scale: int) -> None:
    d=ImageDraw.Draw(canvas,"RGBA");ink=rgba(COLOR_TOKENS["primary_text"])
    cx*=scale;cy*=scale;size*=scale;diam=size*.62;line=max(1,round(1.8*scale));x=cx-diam*.56;y=cy-diam*.56
    d.ellipse((x,y,x+diam,y+diam),outline=ink,width=line)
    _line_with_round_caps(d,[(x+diam*.74,y+diam*.74),(cx+size*.42,cy+size*.42)],ink,line)
    d.line((cx-diam*.20,cy,cx+diam*.20,cy),fill=ink,width=line)
    d.line((cx,cy-diam*.20,cx,cy+diam*.20),fill=ink,width=line)


def draw_flash_icon(canvas: Image.Image, cx: float, cy: float, size: float, scale: int) -> None:
    d=ImageDraw.Draw(canvas,"RGBA");ink=rgba(COLOR_TOKENS["flash_icon"])
    cx*=scale;cy*=scale;size*=scale; x=cx-size*.28; y=cy-size*.43
    coords=[(x+size*.45,y),(x+size*.18,y+size*.49),
            (x+size*.39,y+size*.49),(x+size*.26,y+size*.92),
            (x+size*.69,y+size*.34),(x+size*.47,y+size*.34),
            (x+size*.62,y)]
    _line_with_round_caps(d,coords,ink,max(1,round(1.5*scale)))


def _composite_asset(canvas: Image.Image, path: Path, center: tuple[float,float], size_dp: float,
                     scale: int, *, square_crop: bool = False) -> None:
    src=Image.open(path).convert("RGBA")
    target=round(size_dp*scale)
    if square_crop:src=ImageOps.fit(src,(target,target),method=Image.Resampling.LANCZOS,centering=(.5,.5))
    else:src=src.resize((target,target),Image.Resampling.LANCZOS)
    canvas.alpha_composite(src,(round(center[0]*scale-target/2),round(center[1]*scale-target/2)))


def render_page(width_dp: int, height_dp: int, scale: int = 3) -> tuple[Image.Image, dict[str, Any]]:
    if width_dp <= 0 or height_dp <= 0 or scale <= 0:raise ValueError("positive dimensions and scale required")
    width,height=width_dp*scale,height_dp*scale
    canvas=choose_background(width,height)
    g=layout_for(width_dp,height_dp)
    panel=g["bottom_panel"];panel_y=round(panel["y"]*scale)
    # The translucent rectangular glass surface and straight 90-degree upper corners.
    overlay=Image.new("RGBA",canvas.size,(0,0,0,0));od=ImageDraw.Draw(overlay,"RGBA")
    alpha_top=RESPONSIVE["bottom_panel"]["top_tint_alpha"]
    alpha_bottom=RESPONSIVE["bottom_panel"]["bottom_tint_alpha"]
    for py in range(max(0,panel_y),height):
        frac=(py-panel_y)/max(1,height-panel_y-1)
        a=round(alpha_top+(alpha_bottom-alpha_top)*frac)
        od.line((0,py,width,py),fill=(255,255,255,a),width=1)
    side_a=RESPONSIVE["bottom_panel"]["side_border_alpha"]
    top_a=RESPONSIVE["bottom_panel"]["top_border_alpha"]
    border=max(1,round(RESPONSIVE["bottom_panel"]["border_width_dp"]*scale))
    od.line((0,panel_y,width,panel_y),fill=(255,255,255,top_a),width=border)
    od.line((0,panel_y,0,height),fill=(255,255,255,side_a),width=border)
    od.line((width-1,panel_y,width-1,height),fill=(255,255,255,side_a),width=border)
    canvas.alpha_composite(overlay)

    draw=ImageDraw.Draw(canvas,"RGBA")
    h=g["header"]
    back=h["back_touch_target"]
    draw_icon_back(canvas,back["x"]+back["width"]/2,back["y"]+back["height"]/2,
                   RESPONSIVE["header"]["back_icon_size_dp"],scale)
    text=RESPONSIVE["copy"]
    tx=width_dp/2
    title_y=RESPONSIVE["header"]["title_center_y_dp"]
    title_font=font(RESPONSIVE["header"]["title_sp"]*scale)
    draw.text((round(tx*scale),round(title_y*scale)),text["title"],font=title_font,
              fill=rgba(COLOR_TOKENS["primary_text"]),anchor="mm",
              stroke_width=max(0,round(RESPONSIVE["header"]["title_emphasis_dp"]*scale)),
              stroke_fill=rgba(COLOR_TOKENS["primary_text"]))
    desc_y=RESPONSIVE["header"]["description_center_y_dp"]
    draw.text((round(tx*scale),round(desc_y*scale)),text["description"],
              font=font(RESPONSIVE["header"]["description_sp"]*scale),
              fill=rgba(COLOR_TOKENS["secondary_text"]),anchor="mm")

    # Camera Preview is an empty runtime slot in static renders; no fish/photo is fabricated.
    _draw_viewfinder(canvas,g["viewfinder"],scale)

    z=g["zoom_control"];zx=width_dp/2;zy=z["y"]+z["height"]/2
    zrect=(round(z["x"]*scale),round(z["y"]*scale),round((z["x"]+z["width"])*scale),round((z["y"]+z["height"])*scale))
    pill=Image.new("RGBA",canvas.size,(0,0,0,0));pd=ImageDraw.Draw(pill)
    radius=round(z["height"]*scale/2)
    pd.rounded_rectangle(zrect,radius=radius,fill=(255,255,255,82),outline=(255,255,255,210),width=max(1,round(.8*scale)))
    canvas.alpha_composite(pill)
    icon_size=RESPONSIVE["zoom_control"]["icon_size_dp"]
    group_w=RESPONSIVE["zoom_control"]["icon_size_dp"]+RESPONSIVE["zoom_control"]["content_gap_dp"]+RESPONSIVE["zoom_control"]["label_width_dp"]
    gx=zx-group_w/2+RESPONSIVE["zoom_control"]["content_offset_dp"]
    icon_cx=gx+icon_size/2;draw_zoom_icon(canvas,icon_cx,zy,icon_size,scale)
    label_x=gx+icon_size+RESPONSIVE["zoom_control"]["content_gap_dp"]
    zfont=font(RESPONSIVE["zoom_control"]["label_sp"]*scale)
    ImageDraw.Draw(canvas,"RGBA").text((round((label_x+RESPONSIVE["zoom_control"]["label_width_dp"]/2)*scale),round((zy+.5)*scale)),text["zoom"],font=zfont,
                  fill=rgba(COLOR_TOKENS["primary_text"]),anchor="mm")

    a=g["actions"]
    album=a["album"]
    _composite_asset(canvas,ALBUM,tuple(album["center_dp"]),album["thumbnail_size_dp"],scale,square_crop=True)
    label_font=font(RESPONSIVE["actions"]["label_sp"]*scale)
    draw=ImageDraw.Draw(canvas,"RGBA")
    draw.text((round(album["center_dp"][0]*scale),round(album["label_center_y_dp"]*scale)),text["album"],font=label_font,
              fill=rgba(COLOR_TOKENS["primary_text"]),anchor="mm")

    orb=a["orb"]
    _composite_asset(canvas,ORB,tuple(orb["center_dp"]),orb["image_size_dp"],scale)

    flash=a["flash"];fcx,fcy=flash["center_dp"];circle=flash["circle_size_dp"]
    flash_surface=Image.new("RGBA",canvas.size,(0,0,0,0));d=ImageDraw.Draw(flash_surface);r=circle*scale/2
    d.ellipse((round(fcx*scale-r),round(fcy*scale-r),round(fcx*scale+r),round(fcy*scale+r)),
              fill=(255,255,255,22),outline=(255,255,255,215),width=max(1,round(.8*scale)))
    canvas.alpha_composite(flash_surface)
    draw_flash_icon(canvas,fcx,fcy,RESPONSIVE["flash_icon"]["size_dp"],scale)
    draw.text((round(fcx*scale),round(flash["label_center_y_dp"]*scale)),text["flash"],font=label_font,
              fill=rgba(COLOR_TOKENS["primary_text"]),anchor="mm")

    # Static-only system gesture affordance; Android owns this in production.
    sys=g["system_gesture_indicator_preview_only"]
    sx,sy=sys["center_dp"];sw,sh=sys["size_dp"]
    rr=round(sh*scale/2)
    gesture=Image.new("RGBA",canvas.size,(0,0,0,0));gd=ImageDraw.Draw(gesture)
    gd.rounded_rectangle((round((sx-sw/2)*scale),round((sy-sh/2)*scale),round((sx+sw/2)*scale),round((sy+sh/2)*scale)),
                         radius=rr,fill=rgba(COLOR_TOKENS["system_gesture_indicator"],RESPONSIVE["system_ui"]["gesture_indicator_alpha"]))
    canvas.alpha_composite(gesture)
    g["render_scale"]=scale
    return canvas.convert("RGB"),g


def render_all(output_root: Path, scale: int = 3, include_main: bool = True) -> list[dict[str, Any]]:
    manifest=[]
    if include_main:
        image,layout=render_page(360,800,scale)
        save_png(image,output_root/"previews/KF01_CAMERA_V1_0_1080x2400.png")
        manifest.append(layout)
    for width,height in RESPONSIVE_SIZES:
        image,layout=render_page(width,height,scale)
        path=output_root/f"previews/responsive/kf01_{width}x{height}dp_{scale}x.png"
        save_png(image,path)
        layout["preview_path"]=path.relative_to(output_root).as_posix()
        manifest.append(layout)
    (output_root/"previews/responsive_layouts.json").write_text(
        json.dumps({"task_id":"YUJIAN_KF01_CAMERA_LAYERED_ASSET_RESPONSIVE_DELIVERY_V1",
                    "reference_density":"3x", "static_camera_slot":"empty; not a simulated CameraX frame",
                    "layouts":manifest},ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    _make_overview(output_root)
    return manifest


def _make_overview(output_root: Path) -> None:
    cell_w,cell_h=300,520
    margin,gap=28,20
    overview=Image.new("RGB",(margin*2+4*cell_w+3*gap,margin*2+2*(cell_h+32)+gap),(18,39,48))
    draw=ImageDraw.Draw(overview)
    label_font=font(15)
    for i,(w,h) in enumerate(RESPONSIVE_SIZES):
        path=output_root/f"previews/responsive/kf01_{w}x{h}dp_3x.png"
        im=Image.open(path).convert("RGB")
        im.thumbnail((cell_w,cell_h),Image.Resampling.LANCZOS)
        col,row=i%4,i//4
        x=margin+col*(cell_w+gap);y=margin+row*(cell_h+32+gap)
        overview.paste(im,(x+(cell_w-im.width)//2,y))
        draw.text((x+cell_w/2,y+cell_h+12),f"{w} × {h} dp",font=label_font,fill=(226,246,244),anchor="mm")
    save_png(overview,output_root/"previews/responsive_overview.png")


def main() -> None:
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--all-responsive",action="store_true",help="render the 1080x2400 master and all 8 responsive previews")
    parser.add_argument("--output-dir",type=Path,default=PKG,help="output root; defaults to this KF01 package")
    parser.add_argument("--scale",type=int,default=3,help="preview pixels per dp; default 3")
    args=parser.parse_args()
    render_all(args.output_dir,args.scale,include_main=True)
    print(f"KF01_RENDER=PASS previews=9 scale={args.scale}x output={args.output_dir}")


if __name__=="__main__":main()
