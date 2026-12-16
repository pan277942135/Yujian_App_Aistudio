#!/usr/bin/env python3
"""Verify the V1.2 production APK contract without booting an emulator."""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import zipfile
from pathlib import Path


def run(command: list[str]) -> str:
    result = subprocess.run(command, check=True, text=True, capture_output=True)
    return result.stdout + result.stderr


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--aapt", required=True)
    parser.add_argument("--apksigner", required=True)
    parser.add_argument("--native-report", required=True, type=Path)
    parser.add_argument("--verification-report", required=True, type=Path)
    args = parser.parse_args()

    badging = run([args.aapt, "dump", "badging", str(args.apk)])
    if not re.search(r"sdkVersion:'24'", badging):
        raise ValueError("APK manifest must declare minSdkVersion 24")
    signature = run([args.apksigner, "verify", "--verbose", str(args.apk)])
    if "Verifies" not in signature:
        raise ValueError("apksigner did not report a verified signature")

    with zipfile.ZipFile(args.apk) as apk:
        names = apk.namelist()
        arm64 = sorted(name for name in names if name.startswith("lib/arm64-v8a/") and name.endswith(".so"))
        if not arm64:
            raise ValueError("APK has no arm64-v8a native libraries")
        if not any("mediapipe" in Path(name).name.lower() for name in arm64):
            raise ValueError("APK is missing MediaPipe ARM64 native libraries")
        retired_assets = [name for name in names if re.search(r"slim[._-]?sam", name, re.IGNORECASE)]
        if retired_assets:
            raise ValueError(f"APK contains retired segmentation files: {retired_assets}")
        dex_names = [name for name in names if re.fullmatch(r"classes(?:\d+)?\.dex", name)]
        for name in dex_names:
            if re.search(rb"slim[\W_]?sam", apk.read(name), re.IGNORECASE):
                raise ValueError(f"APK DEX {name} still contains the retired engine name")
        if not any(name.startswith("assets/models/") and name.endswith(".task") for name in names):
            raise ValueError("APK is missing the packaged MagicTouch .task asset")

    args.native_report.parent.mkdir(parents=True, exist_ok=True)
    args.native_report.write_text("\n".join(arm64) + "\n", encoding="utf-8")
    report = {
        "status": "PASS",
        "minSdkVersion": 24,
        "signature": "VERIFIED",
        "arm64NativeLibraryCount": len(arm64),
        "arm64NativeLibraries": arm64,
        "magicTouchTaskPresent": True,
        "slimSamAssetsOrDexStrings": False,
        "apkBytes": args.apk.stat().st_size,
    }
    args.verification_report.parent.mkdir(parents=True, exist_ok=True)
    args.verification_report.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print("MAGICTOUCH_PRODUCTION_APK_VERIFY=PASS")
    print(f"minSdkVersion=24")
    print(f"arm64NativeLibraryCount={len(arm64)}")
    print(f"apkBytes={args.apk.stat().st_size}")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, ValueError, subprocess.CalledProcessError, zipfile.BadZipFile) as error:
        raise SystemExit(f"MAGICTOUCH_PRODUCTION_APK_VERIFY=FAIL: {error}") from error
