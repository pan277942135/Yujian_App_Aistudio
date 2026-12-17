#!/usr/bin/env python3
"""Verify legacy Orb owners are absent from the exact production APK."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import zipfile
from datetime import datetime, timezone
from pathlib import Path


FORBIDDEN_DEX_MARKERS = {
    "legacy duplicate Orb package": b"com/yujian/ai/waterlight/orbv3/",
    "legacy AI Orb scene package": b"com/example/orb/scene/",
    "legacy Orb V3 package": b"com/example/orb/v3/",
    "legacy AI Orb config": b"com/example/orb/config/AIOrbConfig",
    "legacy Orb fluid shader": b"com/example/orb/gl/CoreFluidShaders",
    "legacy Orb ribbon shader": b"com/example/orb/gl/RibbonOpticsShaders",
    "capture-button AIOrbCore": b"com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore",
    "capture-button AIOrbMotion": b"com/yujian/ai/ui/designsystem/components/aiorb/AIOrbMotion",
    "recognition ProcessingWaterOrb": b"com/yujian/ai/ui/recognition/ProcessingWaterOrb",
    "recognition photo Orb overlay": b"com/yujian/ai/ui/recognition/OrbV3PhotoCompositeOverlay",
    "Result optical Orb renderer": b"com/yujian/ai/ui/recognition/reveal/RecognitionRevealOpticalRenderer",
    "debug Orb probe activity": b"com/yujian/ai/orbv3probe/OrbV3ProbeActivity",
    "debug Orb runtime lab": b"com/yujian/ai/ui/designsystem/components/aiorb/AIOrbRuntimeLabActivity",
    "legacy Orb caustics renderer": b"com/yujian/ai/ui/waterlight/renderer/OrbCausticsAdapter",
    "legacy Orb crystal renderer": b"com/yujian/ai/ui/waterlight/renderer/OrbCrystalWakeGlOverlay",
    "legacy Orb droplet renderer": b"com/yujian/ai/ui/waterlight/renderer/OrbDropletRenderer",
    "legacy Orb filament renderer": b"com/yujian/ai/ui/waterlight/renderer/OrbFilamentRenderer",
    "legacy Orb fluid renderer": b"com/yujian/ai/ui/waterlight/renderer/OrbFluidRefractionProgramV1",
    "legacy Orb grass renderer": b"com/yujian/ai/ui/waterlight/renderer/OrbGrassWarpProgramV11",
    "legacy Orb grass motion profile": b"com/yujian/ai/ui/waterlight/renderer/OrbGrassMotionProfileV11",
    "legacy Orb grass shared current": b"com/yujian/ai/ui/waterlight/renderer/OrbGrassSharedCurrentV12",
    "legacy Orb grass v1.2 renderer": b"com/yujian/ai/ui/waterlight/renderer/OrbGrassWarpProgramV12",
    "legacy Orb crystal result": b"com/yujian/ai/ui/waterlight/renderer/OrbCrystalRenderResult",
    "legacy Orb filament path math": b"com/yujian/ai/ui/waterlight/renderer/OrbFilamentPathMathV1",
    "legacy Orb optical profile": b"com/yujian/ai/ui/waterlight/renderer/OrbFluidOpticalProfileV1",
    "legacy Orb Resident systems": b"com/yujian/ai/ui/waterlight/renderer/OrbResidentSystemsV1",
    "legacy Orb runtime profile models": b"com/yujian/ai/ui/waterlight/renderer/OrbRuntimeProfileModels",
    "legacy Orb runtime profile": b"com/yujian/ai/ui/waterlight/renderer/OrbRuntimeProfileV1",
    "legacy Orb stage renderer": b"com/yujian/ai/ui/waterlight/renderer/OrbStage02MaxVisualProfile",
    "legacy Orb stage trace": b"com/yujian/ai/ui/waterlight/renderer/OrbStage02RenderTrace",
    "legacy Orb wake renderer": b"com/yujian/ai/ui/waterlight/renderer/OrbWakeBreathReleaseV11",
}
FORBIDDEN_ASSET_NAMES = (
    "orb_r01b_v1_1/",
    "orb_r01b_v1_2/",
    "orb_fluid_v1/",
    "processing_water_core_v1.webp",
)
REQUIRED_DEX_MARKERS = {
    "WaterWorldProductionOrb": b"WaterWorldProductionOrb",
    "OrbGlyphTransitionRenderer": b"OrbGlyphTransitionRenderer",
}


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def inspect_apk(apk: Path, source_sha: str) -> dict[str, object]:
    if not apk.is_file() or apk.stat().st_size == 0:
        raise ValueError(f"APK is missing or empty: {apk}")
    if re.fullmatch(r"[0-9a-f]{40}", source_sha) is None:
        raise ValueError("source SHA must be a full 40-character lowercase Git commit")

    try:
        with zipfile.ZipFile(apk) as archive:
            names = archive.namelist()
            dex_names = sorted(name for name in names if re.fullmatch(r"classes(?:[0-9]+)?\.dex", name))
            if not dex_names:
                raise ValueError("APK contains no classes*.dex payload")
            dex = b"\n".join(archive.read(name) for name in dex_names)
            forbidden_classes = [label for label, marker in FORBIDDEN_DEX_MARKERS.items() if marker in dex]
            required_owners = [label for label, marker in REQUIRED_DEX_MARKERS.items() if marker not in dex]
            forbidden_assets = sorted(
                name for name in names
                if any(marker in name for marker in FORBIDDEN_ASSET_NAMES)
            )
    except zipfile.BadZipFile as error:
        raise ValueError("APK is not a readable ZIP archive") from error

    if forbidden_classes:
        raise ValueError("legacy Orb DEX owners remain: " + ", ".join(forbidden_classes))
    if forbidden_assets:
        raise ValueError("legacy Orb resources remain: " + ", ".join(forbidden_assets))
    if required_owners:
        raise ValueError("production Tab3 DEX owners are missing: " + ", ".join(required_owners))

    return {
        "status": "PASS",
        "schemaVersion": 1,
        "sourceCommitSha": source_sha,
        "apkSha256": sha256_file(apk),
        "apkBytes": apk.stat().st_size,
        "dexEntries": dex_names,
        "forbiddenLegacyDexMarkersChecked": sorted(FORBIDDEN_DEX_MARKERS),
        "forbiddenLegacyAssetNamesChecked": list(FORBIDDEN_ASSET_NAMES),
        "requiredProductionDexMarkersPresent": sorted(REQUIRED_DEX_MARKERS),
        "generatedAtUtc": datetime.now(timezone.utc).isoformat(),
    }


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--source-sha", required=True)
    parser.add_argument("--report", required=True, type=Path)
    args = parser.parse_args()
    try:
        report = inspect_apk(args.apk, args.source_sha)
    except (OSError, ValueError) as error:
        raise SystemExit(f"V21_PRODUCTION_ORB_APK_FAIL: {error}") from error
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("V21_PRODUCTION_ORB_APK_PASS")
    print(json.dumps(report, ensure_ascii=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
