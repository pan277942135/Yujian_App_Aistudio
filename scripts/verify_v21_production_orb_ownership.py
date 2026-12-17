#!/usr/bin/env python3
"""Check the V2.1 production visual owner and its frozen contracts."""
from __future__ import annotations

import hashlib
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def read(relative: str) -> str:
    return (ROOT / relative).read_text(encoding="utf-8")


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit(f"V21_PRODUCTION_OWNERSHIP=FAIL {message}")


app = read("app/src/main/java/com/yujian/ai/YujianApp.kt")
recognition = read("recognition-ui/src/main/java/com/yujian/ai/ui/screens/RecognizingScreen.kt")
host = read("waterlight-renderer/src/main/java/com/example/waterworld/host/WaterWorldProductionOrb.kt")
scene = read("recognition-runtime/src/main/java/com/yujian/ai/ui/waterlight/core/RecognitionSceneFrame.kt")
result_overlay = read("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/reveal/RecognitionResultPhotoEnergyOverlay.kt")
capture = read("recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/YuJianCaptureButton.kt")
home = read("app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt")
shared_gl = read("waterlight-renderer/src/main/java/com/example/graphics/gl/SharedGlSurfaceHost.kt")
shader = read("waterlight-renderer/src/main/java/com/example/waterworld/host/ProductionShaderSource.kt")

require("WaterWorldProductionOrb(" in app, "App root must mount the Tab3 production renderer")
require("WaterWorldProductionOrbHostState" in recognition, "recognition must publish the single scene host state")
require("onWaterWorldOrbPresented" in recognition, "scene advancement must use a real Tab3 presentation callback")
require("AIOrbCore(" not in recognition and "ProcessingWaterOrb" not in recognition,
        "old recognition-page Orb path remains active")
require("TAB3_ORB_LEGACY_RESTORED" not in recognition + host,
        "legacy Orb restore route remains in production")
require("check(readiness.fishObjectCount == 4 && readiness.fishMeshCount == 4" in host,
        "production must validate all four Tab3 fish meshes")
require("check(readiness.renderPassCount == 11)" in host,
        "production must validate the Water World render graph")
require("OrbGlyphTransitionRenderer" in host and "PixelCopy" in host,
        "Tab3 Glyph transition and Android surface proof must stay connected")
require("fun RecognitionResultPhotoEnergyOverlay(" in result_overlay,
        "Result must use the photo and energy continuation overlay")
require("AIOrbCore" not in result_overlay and "AIOrbVisualState" not in result_overlay,
        "Result photo continuation must not draw a competing Orb")
require("orbToGlyph" not in result_overlay and "ORB_TO_NAME" not in result_overlay,
        "generic Result Orb-to-name drawing must stay removed")
require("onOrbReturnRenderComplete" in result_overlay and "onResidueRenderComplete" in result_overlay,
        "Result photo continuation must preserve FishPath and residue render receipts")

stages_block = scene.split("enum class RecognitionSceneStage", 1)[1].split("\n}\n", 1)[0]
stages = re.findall(r"^\s{4}([A-Z][A-Z0-9_]*)\(", stages_block, flags=re.MULTILINE)
expected_stages = [
    "PHOTO_STABLE", "ORB_WAKE", "ORB_RELEASE", "PERIMETER_ARRIVAL", "PATH_TO_FISH",
    "CONTOUR_A", "CONTOUR_B", "CONTOUR_C", "FISH_GOLD_PEAK", "ORB_RETURN",
    "ORB_TO_NAME", "SPECIES_NAME_REVEAL", "RESIDUE_SETTLE",
]
require(stages == expected_stages, f"13-stage production contract drifted: {stages}")

require("val HOME_IDLE: Int get() = R.drawable.ai_orb_camera_activated_v1" in capture,
        "frozen home capture artwork must stay owned by the business button")
require("frozenVisualResource = YuJianCaptureButtonAssets.HOME_IDLE" in home,
        "home camera button lost the frozen CTA raster")
require("vUv = p;" in shader and "vUv = p * 0.5;" not in shader,
        "production composite must map the full texture over its oversized triangle")
require("package com.example.graphics.gl" in shared_gl,
        "shared Stage045 GL host must live under the neutral graphics package")

for obsolete in (
    "recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore.kt",
    "recognition-ui/src/main/java/com/yujian/ai/ui/recognition/ProcessingWaterOrb.kt",
    "recognition-ui/src/main/java/com/yujian/ai/ui/recognition/OrbV3PhotoCompositeOverlay.kt",
    "waterlight-renderer/src/main/java/com/yujian/ai/ui/waterlight/renderer/OrbCrystalWakeGlOverlay.kt",
):
    require(not (ROOT / obsolete).exists(), f"retired Orb renderer remains: {obsolete}")

frozen_resources = {
    "recognition-ui/src/main/res/drawable-nodpi/capture_button_main_v1.png":
        "501abcc58a65263dd879ad198a0a033630ab4bdcaf945eb02599e4f1249ca327",
    "recognition-ui/src/main/res/drawable-nodpi/ai_orb_camera_activated_v1.webp":
        "f8114d5d6d1b2211ce3527e849b07ed9434d8d102f88b247bac28aa2eaea870a",
}
for relative, expected_sha in frozen_resources.items():
    actual = hashlib.sha256((ROOT / relative).read_bytes()).hexdigest()
    require(actual == expected_sha, f"frozen capture visual changed: {relative} {actual}")

print("V21_PRODUCTION_OWNERSHIP=PASS tab3-four-fish stages=13 shared-gl=neutral capture-cta=frozen")
