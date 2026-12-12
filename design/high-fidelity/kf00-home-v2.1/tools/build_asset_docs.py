#!/usr/bin/env python3
"""Rebuild the KF00-only source asset manifest without touching frozen assets."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path
from PIL import Image

PKG = Path(__file__).resolve().parents[1]
REPO = PKG.parents[2]

NH07_MASTER = REPO / "design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png"
NH07_DESIGN = REPO / "design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_3x_192.png"
NH07_RUNTIME = REPO / "app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png"


def sha(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def image_info(path: Path) -> dict:
    image = Image.open(path)
    image.load()
    return {
        "size_px": list(image.size),
        "mode": image.mode,
        "channels": "RGBA_WITH_INDEXED_TRANSPARENCY" if image.mode == "P" and "transparency" in image.info else image.mode,
        "bytes": path.stat().st_size,
        "sha256": sha(path),
    }


def write_json(path: Path, value: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def main() -> None:
    logo_path = PKG / "assets/logo/yujian_logo.png"
    left_reference = PKG / "assets/catch_previews/left_side_peek.png"
    right_reference = PKG / "assets/catch_previews/right_side_peek.png"
    orb_reference = PKG / "assets/orb/water_crystal_camera_orb_derived.png"
    camera_reference = PKG / "assets/icons/camera_icon_gold_derived.png"
    outline = PKG / "assets/card/fish_card_outline.png"
    gradient = PKG / "assets/card/fish_card_gradient.png"
    chevron = PKG / "assets/icons/all_chevron.svg"
    font = PKG / "assets/fonts/NotoSansCJK-Regular.ttc"
    guest = REPO / "app/src/main/assets/normal_home_runtime_v1/avatar/guest_avatar.png"
    primary_capture = REPO / "design/system/components/primary_capture_button/assets/capture_button_main_v1.png"

    assets = {
        "background": {
            "id": "GLOBAL_WATER_BACKGROUND_V2_1",
            "asset_class": "DESIGN SOURCE",
            "master": "design/visual-system/backgrounds/global_water_background_v2_1_master.png",
            "source_sha256": "96fc73374a5cb0f4a704631e381d6bc1e4f443c4d4257b67c46c4f0083f53bea",
            "rule": "Frozen master is read-only; preserve its ratio and adapt using the registered 9-slice exports.",
        },
        "home_reference": {
            "asset_class": "REFERENCE ONLY",
            "source_sha256": "8bb3bb1b4a2303d006bd3f6dbd373a11a02997d97ca64a1d5130c9432847e37c",
            "not_packaged": True,
            "purpose": "Layout and source audit only; screenshot crops are not independent production assets.",
        },
        "logo": {
            "asset_class": "DESIGN SOURCE",
            "runtime_source": "app/src/main/res/drawable-nodpi/brand_title_primary.png",
            "design_preview": "assets/logo/yujian_logo.png",
            "design_preview_info": image_info(logo_path),
        },
        "avatar_fallback": {
            "id": "NH07_DEFAULT_AVATAR_V1",
            "authority": "UNIQUE_KF00_SIGNED_IN_DEFAULT_AVATAR",
            "states": {
                "REAL": "authenticated user profile media; takes precedence after successful decode",
                "DEFAULT": "NH07",
                "LOADING": "NH07 with a subtle loading indicator",
                "FAILURE": "NH07",
                "GUEST": "independent Guest avatar; never replaced by NH07",
            },
            "master": {
                "asset_class": "DESIGN SOURCE",
                "path": "design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_master_1254.png",
                **image_info(NH07_MASTER),
            },
            "design_export": {
                "asset_class": "DESIGN PREVIEW",
                "path": "design/pages/home/normal_home/07_avatar_states/assets/nh07_default_avatar_3x_192.png",
                **image_info(NH07_DESIGN),
            },
            "android_runtime": {
                "asset_class": "RUNTIME ASSET",
                "path": "app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png",
                **image_info(NH07_RUNTIME),
            },
            "pixel_policy": {
                "background": "TRANSPARENT",
                "shape": "CIRCULAR_ALPHA_MASK_WITH_BAKED_WHITE_RIM",
                "fit": "FIT; preserve source aspect ratio and alpha",
                "additional_mask_or_white_rim": "FORBIDDEN",
            },
            "runtime_binding": "DESIGN_HANDOFF_ONLY__ANDROID_PRODUCTION_BINDING_NOT_CHANGED",
        },
        "real_profile_avatar": {
            "asset_class": "USER MEDIA",
            "source": "authenticated profile media",
            "rule": "Use REAL media after successful decode; do not package a private profile photo.",
        },
        "guest_avatar": {
            "asset_class": "RUNTIME ASSET",
            "source": "app/src/main/assets/normal_home_runtime_v1/avatar/guest_avatar.png",
            "sha256": sha(guest),
            "rule": "Separate Guest identity; not a fallback for signed-in users and not NH07.",
        },
        "catch_photo": {
            "asset_class": "USER MEDIA",
            "source": "user-uploaded original catch photo",
            "status": "USER_PROVIDED_AT_RUNTIME",
            "runtime_field": "FishRecord.photoUri",
            "preview": "Explicit placeholder until an authorized review photo is supplied.",
            "package_copy": False,
            "fit": "Contain the complete fish; no generated or screenshot-derived substitute.",
        },
        "left_side_peek": {
            "asset_class": "USER MEDIA",
            "production_source": "photoUri of the adjacent FishRecord",
            "preview": "Explicit user-photo placeholder",
            "screenshot_crop": {
                "asset_class": "REFERENCE ONLY",
                "path": "assets/catch_previews/left_side_peek.png",
                "file": image_info(left_reference),
                "production_use": "FORBIDDEN",
            },
        },
        "right_side_peek": {
            "asset_class": "USER MEDIA",
            "production_source": "photoUri of the adjacent FishRecord",
            "preview": "Explicit user-photo placeholder",
            "screenshot_crop": {
                "asset_class": "REFERENCE ONLY",
                "path": "assets/catch_previews/right_side_peek.png",
                "file": image_info(right_reference),
                "production_use": "FORBIDDEN",
            },
        },
        "water_crystal_orb": {
            "asset_class": "RUNTIME ASSET",
            "status": "EXISTING_IMPLEMENTATION_REUSED",
            "runtime_component": "app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt",
            "renderer": "recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/aiorb/AIOrbCore.kt",
            "raster_loader": "app/src/main/java/com/yujian/ai/ui/home/CaptureButtonRasterAssets.kt",
            "design_authority": "design/system/components/ai_orb_core/README.md",
            "primary_capture_source": {
                "asset_class": "DESIGN SOURCE",
                "path": "design/system/components/primary_capture_button/assets/capture_button_main_v1.png",
                "sha256": sha(primary_capture),
            },
            "preview_asset": {
                "asset_class": "REFERENCE ONLY",
                "path": "assets/orb/water_crystal_camera_orb_derived.png",
                "file": image_info(orb_reference),
                "role": "Static screenshot-derived visual reference only; never a second production implementation.",
            },
            "production_rule": "Reuse the existing HomeCameraButton and AIOrbCore. Do not redraw or duplicate Orb code or materials.",
        },
        "camera_icon": {
            "asset_class": "RUNTIME ASSET",
            "production_source": "included in existing HomeCameraButton / Primary Capture Button V1.1",
            "rule": "Do not create a second camera-icon production asset.",
            "preview_reference": {
                "asset_class": "REFERENCE ONLY",
                "path": "assets/icons/camera_icon_gold_derived.png",
                "file": image_info(camera_reference),
            },
        },
        "card_outline": {
            "asset_class": "DESIGN SOURCE",
            "source": "app/src/main/assets/home_normal/fish_card/fish_card_outline.png",
            "classification": "REUSED_EXISTING_ASSET",
            "file": image_info(outline),
        },
        "card_gradient": {
            "asset_class": "DESIGN SOURCE",
            "source": "app/src/main/assets/home_normal/fish_card/fish_card_gradient.png",
            "classification": "REUSED_EXISTING_ASSET",
            "file": image_info(gradient),
        },
        "chevron": {
            "asset_class": "DESIGN SOURCE",
            "source": "app/src/main/assets/home_normal_v1_2/assets/icons/all_chevron.svg",
            "classification": "REUSED_EXISTING_ASSET",
            "sha256": sha(chevron),
        },
        "font": {
            "asset_class": "DESIGN SOURCE",
            "source": "Noto Sans CJK SC, TTC index 2",
            "license": "SIL Open Font License 1.1",
            "bytes": font.stat().st_size,
            "sha256": sha(font),
        },
    }
    write_json(
        PKG / "source/source_asset_manifest.json",
        {
            "id": "YUJIAN_KF00_SOURCE_AUDIT_V2",
            "repo": "pan277942135/Yujian_App_Aistudio",
            "branch": "main",
            "authority_revision": "KF00_ASSET_AUTHORITY_CORRECTION_V2",
            "asset_classes": [
                "DESIGN SOURCE",
                "DESIGN PREVIEW",
                "RUNTIME ASSET",
                "USER MEDIA",
                "REFERENCE ONLY",
            ],
            "assets": assets,
            "media_policy": {
                "catch_photo": "Original user upload mapped to FishRecord.photoUri",
                "profile_avatar": "REAL profile media overrides NH07 after successful decode",
                "default_avatar": "NH07 is the sole signed-in default avatar",
                "guest_avatar": "Independent Guest resource",
                "public_repository": "Do not commit private user media without explicit publication authorization",
            },
        },
    )
    (PKG / "assets/catch_photos/README.md").write_text(
        "# User-provided catch photos\n\n"
        "KF00 production reads the original user upload from FishRecord.photoUri. "
        "Adjacent cards read the real photos of neighboring FishRecord entries. "
        "No catch photo is bundled in this public package. The main card and side cards "
        "use clearly labeled placeholders in public previews until an authorized review photo is supplied.\n",
        encoding="utf-8",
    )
    print("KF00-only asset manifest refreshed; frozen shared backgrounds and design tokens were not written.")


if __name__ == "__main__":
    main()
