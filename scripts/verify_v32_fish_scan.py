#!/usr/bin/env python3
"""Check the V3.2 production entry, handoff contract and packaged assets."""
import argparse
import hashlib
import json
import re
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = {
    "fish_realm/brook.webp": "c38fb96815e5b6e99f103d2bd8e370aa1695d675bf94a93e978510cc53a3ce3f",
    "fish_realm/r24/valley.png": "9900a7a18173dfb264e9d1a83e820a3cf7317a4575063dbf8752703ef62f767c",
    "fish_realm/r24/alpine.png": "31077aee443050b863045026f351b9035d7832147f05a30c5d975ca19d4ef59d",
    "fish_realm/r24/reeds.png": "c4fa3e7d869c9f936d57f1fb6bce51ef914777966793bac1770c2d629bfc74db",
    "fish_realm/r24/lotus.png": "58e5c236338f2cd6ead23e4b04d6ad700de3c48c1909a95882e28a7e1992c1a7",
    "fish_realm/r24/moon.png": "37d8ea59f45767d6e9ea789b5cc2f66b91ddf23fb56c85c29849f9cf6b49e86d",
    "fish_realm/fish_realm.json": "0c92833e29cba4dd659130cb36177fa11a98d5300fc0146cbc3c61f8cd670e56",
    "fish_realm/assets/deep_v1.webp": "4bf193a7d7223c3a6e8cacec337f845bb7588664832b3127dc3677c92bcd4c2d",
    "fish_realm/assets/shallows_v1.webp": "b101869495d4e939399c7841e27b82dbd4caa54d1a804257a881d708544ba348",
    "shutter_ink/atlas.png": "c454bb3ad966e4dd2e5f2c3ef9a0bcac2eafde62c7ec6ad4d97873e2ff2918cf",
    "shutter_ink/particles.json": "23a4bb6911cf3353db522640f4120bb375f27f8757084b67d0dd7fdbbc78d775",
}

def require(condition, message):
    if not condition:
        raise SystemExit("V32_FISH_SCAN=FAIL " + message)

def source(path):
    return (ROOT / path).read_text(encoding="utf-8")

def digest(data):
    return hashlib.sha256(data).hexdigest()

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", type=Path)
    parser.add_argument("--source-sha")
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    ui = "recognition-ui/src/main/java/com/yujian/ai/ui/"
    entry = source(ui + "screens/RecognizingScreen.kt").split("fun RecognizingScreen(", 1)[1].split("internal const val GENERIC_RECOGNITION_FAILURE_MESSAGE", 1)[0]
    app = source("app/src/main/java/com/yujian/ai/YujianApp.kt")
    startup = source("app/src/main/java/com/yujian/ai/YujianApplication.kt")
    overlay = source(ui + "recognition/v3/FishScanRevealOverlay.kt")
    ink = source(ui + "recognition/v3/FishScanV32Elements.kt")
    require("FishScanRevealScene(" in entry and "RecognitionProcessingScene(" not in entry, "legacy entry")
    require("WaterWorldProductionOrb(" not in app, "legacy root mount")
    require("WaterWorldProductionPreloader.startPreload(" not in startup, "legacy preload")
    require("4f * cardEase * (1f - cardEase)" in overlay, "ink halo")
    require("FishScanHandoffTrack.ease(0f to 36f, hMs)" in overlay, "water exit")
    require(overlay.count("drawInkName(") == 1, "single ink draw")
    require("Stroke(width = 0.085f" in ink and "Stroke(width = 0.030f" in ink, "halo widths")
    for path, sha in ASSETS.items():
        require(digest((ROOT / "app/src/main/assets" / path).read_bytes()) == sha, "source asset " + path)
    report = {"status": "PASS", "sourceSha": args.source_sha, "assets": ASSETS, "apkVerified": False}
    if args.apk:
        require(bool(args.source_sha and re.fullmatch("[0-9a-f]{40}", args.source_sha)), "source SHA")
        with zipfile.ZipFile(args.apk) as archive:
            require("AndroidManifest.xml" in archive.namelist(), "APK manifest missing")
            require("resources.arsc" in archive.namelist(), "APK resource table missing")
            dex = b"".join(archive.read(n) for n in archive.namelist() if re.fullmatch(r"classes(?:[0-9]+)?\.dex", n))
            for marker in (b"FishScanRevealScene", b"FishScanRevealController", b"FishScanV32Elements"):
                require(marker in dex, "missing DEX marker " + marker.decode())
            for path, sha in ASSETS.items():
                require(digest(archive.read("assets/" + path)) == sha, "packaged asset " + path)
            for name in archive.namelist():
                require(not name.endswith((".pth", ".pt")), "training model " + name)
        report.update(apkVerified=True, apkSha256=digest(args.apk.read_bytes()), apkBytes=args.apk.stat().st_size)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(json.dumps(report, indent=2) + "\n")
    print("V32_FISH_SCAN=PASS", json.dumps(report))

if __name__ == "__main__":
    main()
