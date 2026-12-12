#!/usr/bin/env python3
"""Validate KF01 provenance, editable SVG, responsive geometry and sums."""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image

PKG=Path(__file__).resolve().parents[1]
REPO=PKG.parents[2]
sys.path.insert(0,str(PKG/"tools"))
import render_kf01

EXPECTED={
 "source/KF01_V2_3_frozen_master.png":"ed53faec1441e63fc417695eb8a6813e3b8cc7ec67dff47dfdb425828328cd8c",
 "source/reference/03 Camera Runtime\t真实取景、操作区、变焦.png":"4d10908b2215a24b1bf3098a67576e223e6891a37705c7d95840c58332b809a9",
 "assets/orb/capture_orb_v2_3_master.png":"9c24d789078a83e9cf3eb16aa7e558eac8f23e4fd8de14ea0ab3116e427dbe13",
 "assets/album/album_thumbnail_preview.png":"a680657e98cd130c25fc17786bab3d8e60813b4b180636ac0ca3a64def8508fb",
}
BACKGROUND_HASHES={
 "design/visual-system/backgrounds/global_water_background_v2_1_master.png":"96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea",
 "design/visual-system/backgrounds/global_water_background_v2_1_9x20.png":"d249ba5be781394e357446191b5ff96fe9b22200d86cd26d9904ef6eaa0cd6cb",
}
SIZES=[(320,568),(360,640),(360,720),(360,800),(393,873),(412,915),(480,960),(600,960)]

def sha(p:Path)->str:return hashlib.sha256(p.read_bytes()).hexdigest()
def fail(msg:str)->None:raise SystemExit("KF01_VERIFY=FAIL "+msg)

def verify_checksums(write:bool)->int:
    sums=PKG/"SHA256SUMS.txt"
    files=sorted(p for p in PKG.rglob("*") if p.is_file() and p!=sums)
    rows=[f"{sha(p)}  {p.relative_to(PKG).as_posix()}" for p in files]
    if write:
        sums.write_text("\n".join(rows)+"\n",encoding="utf-8")
    elif not sums.exists():fail("SHA256SUMS.txt missing; run with --write-sha256")
    else:
        actual=sums.read_text(encoding="utf-8").splitlines()
        if actual!=rows:
            fail("SHA256SUMS.txt mismatch (file set, order or hash changed)")
    return len(rows)

def verify_svg_paths()->int:
    count=0
    files=[PKG/"design/KF01_CAMERA_V1_0.svg",*sorted((PKG/"assets/icons").glob("*.svg"))]
    for svg in files:
        try:root=ET.parse(svg).getroot()
        except Exception as e:fail(f"invalid SVG {svg.relative_to(PKG)}: {e}")
        for node in root.iter():
            href=node.attrib.get("href") or node.attrib.get("{http://www.w3.org/1999/xlink}href")
            if not href or href.startswith("#") or ":" in href:continue
            target=href.split("#",1)[0]
            if not target:continue
            resolved=(svg.parent/target).resolve()
            if not resolved.is_file():fail(f"broken SVG resource {svg.relative_to(PKG)} -> {target}")
        count+=1
    return count

def verify_responsive()->int:
    manifest=PKG/"previews/responsive_layouts.json"
    if not manifest.exists():fail("responsive_layouts.json missing; render all sizes first")
    data=json.loads(manifest.read_text(encoding="utf-8"))
    layouts=data["layouts"]
    responsive=[x for x in layouts if x.get("preview_path")]
    if len(responsive)!=8:fail(f"expected 8 responsive layouts, got {len(responsive)}")
    if data.get("static_camera_slot")!="empty; not a simulated CameraX frame":fail("static camera slot contract mismatch")
    for item,(w,h) in zip(responsive,SIZES):
        if item["screen_dp"]!={"width":w,"height":h}:fail(f"responsive order/dim mismatch: expected {w}x{h}")
        p=PKG/item["preview_path"]
        if not p.is_file():fail(f"missing preview {item['preview_path']}")
        with Image.open(p) as im:
            if im.size!=(w*3,h*3):fail(f"preview {p.name} size {im.size} != {(w*3,h*3)}")
        slot=item["camera_preview_slot"];frame=item["viewfinder"];zoom=item["zoom_control"];panel=item["bottom_panel"]
        if not slot["runtime_only"] or slot["static_preview_content"].startswith("image"):fail(f"fake camera content metadata in {p.name}")
        if any(abs(slot[k]-frame[k])>.01 for k in ("x","y","width","height")):fail(f"preview slot/frame diverged in {w}x{h}")
        if frame["x"]<0 or frame["x"]+frame["width"]>w+.01:fail(f"viewfinder offscreen in {w}x{h}")
        if frame["y"]<0 or frame["y"]+frame["height"]>zoom["y"]+.01:fail(f"viewfinder overlaps zoom in {w}x{h}")
        if zoom["y"]+zoom["height"]>panel["y"]+.01:fail(f"zoom overlaps bottom panel in {w}x{h}")
        if panel["corner_radius_top_dp"]!=0:fail(f"non-square panel corners in {w}x{h}")
        for key in ("album","orb","flash"):
            a=item["actions"][key]
            if min(a["touch_target_dp"])<48:fail(f"touch target below 48dp: {key} {w}x{h}")
            cx,cy=a["center_dp"];tw,th=a["touch_target_dp"]
            if cx-tw/2<0 or cx+tw/2>w or cy-th/2<0 or cy+th/2>h-24+.01:
                fail(f"touch target outside safe bounds: {key} {w}x{h}")
    if not (PKG/"previews/responsive_overview.png").is_file():fail("responsive overview missing")
    return len(responsive)

def verify_repeatability()->None:
    # Compare raw RGBA/RGB pixel bytes for every target size without writing output.
    for w,h in [(360,800),*SIZES]:
        first,_=render_kf01.render_page(w,h,3)
        second,_=render_kf01.render_page(w,h,3)
        if first.size!=second.size or first.tobytes()!=second.tobytes():fail(f"non-deterministic render at {w}x{h}")

def main()->None:
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--write-sha256",action="store_true",help="rebuild the complete package SHA256SUMS.txt")
    ap.add_argument("--skip-repeatability",action="store_true",help="skip double-render comparison")
    args=ap.parse_args()
    for rel,expected in EXPECTED.items():
        p=PKG/rel
        if not p.is_file():fail(f"missing source asset {rel}")
        if sha(p)!=expected:fail(f"source hash mismatch {rel}")
    for rel,expected in BACKGROUND_HASHES.items():
        p=REPO/rel
        if not p.is_file() or sha(p)!=expected:fail(f"shared background hash mismatch {rel}")
    orb=Image.open(PKG/"assets/orb/capture_orb_v2_3_master.png")
    if orb.size!=(1254,1254) or orb.mode!="RGBA" or orb.getchannel("A").getextrema()!=(0,255):fail("Orb dimensions/alpha contract failed")
    master=Image.open(PKG/"source/KF01_V2_3_frozen_master.png")
    if master.size!=(841,1870):fail("frozen master dimensions mismatch")
    if (REPO/"design/high-fidelity/kf00-home-v2.1/assets/fonts/NotoSansCJK-Regular.ttc").is_file() is False:fail("shared font missing")
    if (PKG/"source/KF01_V2_3_frozen_master.png").stat().st_size<1_000_000:fail("frozen source was unexpectedly truncated")
    source_manifest=json.loads((PKG/"source/source_asset_manifest.json").read_text(encoding="utf-8"))
    if source_manifest["runtime_audit"]["runtime_acceptance"]!="NOT_PROVEN_BY_THIS_ASSET_DELIVERY":fail("runtime evidence overclaim in manifest")
    if source_manifest["asset_records"][2]["sha256"]!=EXPECTED["assets/orb/capture_orb_v2_3_master.png"]:fail("Orb source manifest mismatch")
    layer=json.loads((PKG/"design/kf01_layer_manifest.json").read_text(encoding="utf-8"))
    if any(x["id"]=="L02" and x.get("static_preview")!="empty slot; background visible; no simulated image" for x in layer["layers_back_to_front"]):fail("Camera Preview static slot contract mismatch")
    xml_count=verify_svg_paths()
    responsive_count=verify_responsive()
    if not args.skip_repeatability:verify_repeatability()
    file_count=verify_checksums(args.write_sha256)
    print(f"KF01_VERIFY=PASS source_hashes={len(EXPECTED)+len(BACKGROUND_HASHES)} svg_files={xml_count} responsive={responsive_count} repeatability={'SKIPPED' if args.skip_repeatability else 'PASS'} sha256_files={file_count}")

if __name__=="__main__":main()
