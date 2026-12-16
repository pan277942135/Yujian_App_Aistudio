#!/usr/bin/env python3
"""Verify frozen Water World V2.1 Glyph assets in source and the final APK."""

from __future__ import annotations

import argparse
import hashlib
import json
import struct
import sys
import zipfile
from pathlib import Path
from typing import Any


ROOT = Path(__file__).resolve().parents[1]
ASSET_ROOT = ROOT / "waterlight-renderer/src/main/assets"
EXECUTION_ROOT = ASSET_ROOT / "transition_visual_execution/v1_1"
SOURCE_CONTRACT = ROOT / "build-support/water-world-v21-source/OBJECT_DISSOLVE_BEHAVIOR_CONTRACT.json"
MANIFEST = EXECUTION_ROOT / "PRODUCTION_ASSET_MANIFEST.json"
CLASS_MAP = ROOT / "app/src/main/assets/class_map.json"
GLYPH_COVERAGE = ASSET_ROOT / "transition_contracts/glyph_coverage_matrix.json"
GLYPH_RUNTIME_CONTRACT = ASSET_ROOT / "transition_contracts/orb_glyph_runtime_contract_v2.json"
EXPECTED_SOURCE_SHA256 = "a2eed256b018235c77712ff9d4ad61cc13a8d6966297a9f061cbe667f7762c3b"
EXPECTED_SOURCE_COMMIT = "16a1105362936244c812aa861aacec27f41fd699"
PRODUCTION_OBJECT_PATH = "transition_visual_execution/v1_1/OBJECT_BEHAVIOR.json"
PRIMARY_GLYPH_FONT = "MaShanZheng-Regular.ttf"
FALLBACK_GLYPH_FONT = "NotoSansSC-variable.ttf"


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def fail(message: str) -> None:
    raise SystemExit(f"WATER_WORLD_VISUAL_ASSET_CHECK_FAIL {message}")


def load_json(data: bytes, label: str) -> Any:
    try:
        return json.loads(data.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError) as error:
        fail(f"{label} invalid JSON/UTF-8: {error}")


def font_has_codepoint(font_bytes: bytes, codepoint: int) -> bool:
    """Read TrueType cmap format 4/12 with stdlib only, matching runtime glyph checks."""
    if len(font_bytes) < 12:
        return False
    table_count = struct.unpack_from(">H", font_bytes, 4)[0]
    cmap_offset = cmap_length = None
    for index in range(table_count):
        record = 12 + index * 16
        if record + 16 > len(font_bytes):
            return False
        if font_bytes[record : record + 4] == b"cmap":
            cmap_offset, cmap_length = struct.unpack_from(">II", font_bytes, record + 8)
            break
    if cmap_offset is None or cmap_length is None or cmap_offset + cmap_length > len(font_bytes):
        return False
    cmap = font_bytes[cmap_offset : cmap_offset + cmap_length]
    if len(cmap) < 4:
        return False
    subtable_count = struct.unpack_from(">H", cmap, 2)[0]
    for index in range(subtable_count):
        record = 4 + index * 8
        if record + 8 > len(cmap):
            return False
        relative_offset = struct.unpack_from(">I", cmap, record + 4)[0]
        if relative_offset + 2 > len(cmap):
            continue
        subtable = cmap[relative_offset:]
        format_id = struct.unpack_from(">H", subtable, 0)[0]
        if format_id == 4 and codepoint <= 0xFFFF and len(subtable) >= 16:
            length = struct.unpack_from(">H", subtable, 2)[0]
            if length > len(subtable) or length < 16:
                continue
            segment_count = struct.unpack_from(">H", subtable, 6)[0] // 2
            end_codes = 14
            start_codes = end_codes + segment_count * 2 + 2
            deltas = start_codes + segment_count * 2
            range_offsets = deltas + segment_count * 2
            for segment in range(segment_count):
                end = struct.unpack_from(">H", subtable, end_codes + segment * 2)[0]
                start = struct.unpack_from(">H", subtable, start_codes + segment * 2)[0]
                if not start <= codepoint <= end:
                    continue
                delta = struct.unpack_from(">h", subtable, deltas + segment * 2)[0]
                range_position = range_offsets + segment * 2
                range_offset = struct.unpack_from(">H", subtable, range_position)[0]
                if range_offset == 0:
                    return ((codepoint + delta) & 0xFFFF) != 0
                glyph_position = range_position + range_offset + 2 * (codepoint - start)
                if glyph_position + 2 > length:
                    return False
                glyph = struct.unpack_from(">H", subtable, glyph_position)[0]
                return glyph != 0 and ((glyph + delta) & 0xFFFF) != 0
        elif format_id == 12 and len(subtable) >= 16:
            length = struct.unpack_from(">I", subtable, 4)[0]
            group_count = struct.unpack_from(">I", subtable, 12)[0]
            if length > len(subtable) or 16 + group_count * 12 > length:
                continue
            for group in range(group_count):
                entry = 16 + group * 12
                start, end, first_glyph = struct.unpack_from(">III", subtable, entry)
                if start <= codepoint <= end:
                    return first_glyph + codepoint - start != 0
    return False


def validate_class_map_and_coverage(
    class_map_bytes: bytes,
    coverage_bytes: bytes,
    contract_bytes: bytes,
    font_bytes_by_name: dict[str, bytes],
    label: str,
) -> dict[str, Any]:
    class_map = load_json(class_map_bytes, f"{label} class_map.json")
    classes = class_map.get("classes", [])
    if len(classes) != 15 or [row.get("class_index") for row in classes] != list(range(15)):
        fail(f"{label} class_map must contain ordered class_index 0..14")
    if len({row.get("species_key") for row in classes}) != 15 or any(
        not row.get("species_key") or not row.get("common_name_zh") for row in classes
    ):
        fail(f"{label} class_map has missing or duplicate production species identities")

    coverage = load_json(coverage_bytes, f"{label} Glyph coverage matrix")
    source_class_map = coverage.get("sourceClassMap", {})
    if source_class_map.get("assetPath") != "class_map.json":
        fail(f"{label} Glyph coverage matrix is not bound to class_map.json")
    if source_class_map.get("datasetVersion") != class_map.get("dataset_version"):
        fail(f"{label} Glyph coverage dataset version differs from classifier class map")
    class_map_sha = sha256(class_map_bytes)
    if source_class_map.get("sha256") != class_map_sha:
        fail(f"{label} Glyph coverage class_map SHA mismatch expected={source_class_map.get('sha256')} actual={class_map_sha}")

    rows = coverage.get("species", [])
    if len(rows) != len(classes):
        fail(f"{label} Glyph coverage must contain all 15 production species")
    contract = load_json(contract_bytes, f"{label} Glyph runtime contract")
    glyph_contract = contract.get("glyph", {})
    expected_hashes = glyph_contract.get("fontAssetSha256", {})
    overrides = glyph_contract.get("characterFontOverride", {})
    if not expected_hashes or set(expected_hashes) != set(font_bytes_by_name):
        fail(f"{label} Glyph contract font list differs from packaged font assets")
    for font_name, payload in font_bytes_by_name.items():
        actual_sha = sha256(payload)
        if expected_hashes.get(font_name) != actual_sha:
            fail(f"{label} Glyph font SHA mismatch font={font_name} expected={expected_hashes.get(font_name)} actual={actual_sha}")

    font_mapping: dict[str, str] = {}
    for class_index, (classifier, species) in enumerate(zip(classes, rows)):
        expected_name = classifier["common_name_zh"]
        if (
            species.get("classIndex") != class_index
            or species.get("speciesKey") != classifier.get("species_key")
            or species.get("displayNameZh") != expected_name
        ):
            fail(
                f"{label} Glyph species identity mismatch classIndex={class_index} "
                f"expected=({classifier.get('species_key')},{expected_name}) "
                f"actual=({species.get('speciesKey')},{species.get('displayNameZh')})"
            )
        characters = species.get("characters", [])
        if "".join(item.get("character", "") for item in characters) != expected_name:
            fail(f"{label} Glyph character list does not cover exact classifier name at classIndex={class_index}")
        if species.get("complete") is not True:
            fail(f"{label} Glyph coverage row is not marked complete at classIndex={class_index}")
        for item in characters:
            character = item.get("character", "")
            if len(character) != 1:
                fail(f"{label} Glyph coverage has invalid character at classIndex={class_index}")
            codepoint = ord(character)
            expected_codepoint = f"U+{codepoint:04X}"
            if item.get("codepoint") != expected_codepoint:
                fail(f"{label} Glyph codepoint mismatch for {character!r}: expected={expected_codepoint}")
            primary_coverage = font_has_codepoint(font_bytes_by_name.get(PRIMARY_GLYPH_FONT, b""), codepoint)
            fallback_coverage = font_has_codepoint(font_bytes_by_name.get(FALLBACK_GLYPH_FONT, b""), codepoint)
            if item.get("primaryMaShanZheng") is not primary_coverage:
                fail(f"{label} primary font coverage flag is wrong for {character!r}")
            if item.get("fallbackNotoSansSC") is not fallback_coverage:
                fail(f"{label} fallback font coverage flag is wrong for {character!r}")
            selected_font = item.get("selectedFont")
            expected_font = overrides.get(character, PRIMARY_GLYPH_FONT if primary_coverage else FALLBACK_GLYPH_FONT)
            if selected_font != expected_font:
                fail(f"{label} selected Glyph font mismatch for {character!r}: expected={expected_font} actual={selected_font}")
            if selected_font not in font_bytes_by_name or not font_has_codepoint(font_bytes_by_name[selected_font], codepoint):
                fail(f"{label} selected Glyph font does not contain {character!r}: {selected_font}")
            existing = font_mapping.setdefault(character, selected_font)
            if existing != selected_font:
                fail(f"{label} has conflicting font mappings for {character!r}")

    return {
        "class_count": len(classes),
        "species_key_count": len({row["species_key"] for row in classes}),
        "species_name_count": len(classes),
        "coverage_character_count": len(font_mapping),
        "font_count": len(font_bytes_by_name),
        "class_map_sha256": class_map_sha,
    }


def production_projection(source: dict[str, Any], source_sha: str) -> bytes:
    objects = []
    retained_fields = (
        "objectId",
        "behaviorType",
        "sourceGroupId",
        "releaseStartMs",
        "releaseEndMs",
        "residualVisibility",
        "dissolveFrontDirection",
        "shapeRetentionCurve",
        "particleReleaseCurve",
        "flowTargetId",
        "depthPolicy",
    )
    for item in source.get("objects", []):
        projected = {field: item[field] for field in retained_fields if field in item}
        mask = item.get("sourceMaskIdentity")
        if not isinstance(mask, dict):
            fail(f"source object {item.get('objectId')} lacks sourceMaskIdentity")
        projected["maskType"] = mask.get("maskType")
        projected["sourceMaskSha256"] = mask.get("sha256")
        objects.append(projected)
    runtime = {
        "schema": "water-world-v21-p0-02-object-behavior/1.0",
        "sourceSchema": source.get("schema"),
        "sourceSha256": source_sha,
        "coordinateSpace": "SCENE_CANVAS_PX_TOP_LEFT",
        "objects": objects,
    }
    return (json.dumps(runtime, indent=2, ensure_ascii=False) + "\n").encode("utf-8")


def verify_optical_textures(read_asset, label: str) -> None:
    root = "water_world_v2_1/"
    config = load_json(read_asset(root + "02_SUPPLEMENTED_ASSETS/materials/optical_config.json"), label)
    textures = config.get("auxiliary_textures", {})
    if set(textures) != {"water_normal", "water_depth", "caustics_height", "glass_shell_mask", "cavity_alpha", "sphere_outer_mask"}:
        fail(f"{label} optical texture set is incomplete")
    for key, item in textures.items():
        path = item.get("path", "")
        if not path.startswith("01_REUSED_ASSETS/") or ".." in Path(path).parts:
            fail(f"{label} invalid optical texture path: {path}")
        try:
            actual = sha256(read_asset(root + path))
        except (OSError, KeyError) as error:
            fail(f"{label} missing optical texture {key}: {path}: {error}")
        if actual != item.get("sha256"):
            fail(f"{label} optical texture SHA mismatch {key}: {path}")


def verify_source_assets() -> dict[str, Any]:
    verify_optical_textures(lambda path: (ASSET_ROOT / path).read_bytes(), "source")
    class_map_bytes = CLASS_MAP.read_bytes()
    coverage_bytes = GLYPH_COVERAGE.read_bytes()
    runtime_contract_bytes = GLYPH_RUNTIME_CONTRACT.read_bytes()
    runtime_contract = load_json(runtime_contract_bytes, str(GLYPH_RUNTIME_CONTRACT))
    font_hashes = runtime_contract.get("glyph", {}).get("fontAssetSha256", {})
    source_fonts = {
        name: (ASSET_ROOT / "fonts" / name).read_bytes()
        for name in font_hashes
    }
    species_report = validate_class_map_and_coverage(
        class_map_bytes,
        coverage_bytes,
        runtime_contract_bytes,
        source_fonts,
        "source",
    )

    source_bytes = SOURCE_CONTRACT.read_bytes()
    source_sha = sha256(source_bytes)
    if source_sha != EXPECTED_SOURCE_SHA256:
        fail(f"pinned source SHA mismatch expected={EXPECTED_SOURCE_SHA256} actual={source_sha}")
    source = load_json(source_bytes, str(SOURCE_CONTRACT))
    if source.get("objectCount") != 46 or len(source.get("objects", [])) != 46:
        fail("frozen source object count is not 46")
    source_ids = [item.get("objectId") for item in source["objects"]]
    if len(set(source_ids)) != 46:
        fail("frozen source has duplicate objectId entries")

    manifest_bytes = MANIFEST.read_bytes()
    manifest = load_json(manifest_bytes, str(MANIFEST))
    manifest_assets = manifest.get("assets", [])
    by_id = {item.get("resourceId"): item for item in manifest_assets}
    if len(by_id) != len(manifest_assets) or len(by_id) != manifest.get("assetCount"):
        fail("production manifest asset count or IDs are not unique")
    object_entry = by_id.get("object_dissolve_behavior")
    if not isinstance(object_entry, dict):
        fail("object_dissolve_behavior is absent from production manifest")
    source_rows = object_entry.get("sourceFiles", [])
    if not source_rows or source_rows[0].get("sha256") != source_sha:
        fail("object_dissolve_behavior provenance does not bind to the frozen source SHA")
    if object_entry.get("sourceSha256") != source_sha:
        fail("object_dissolve_behavior sourceSha256 differs from frozen source")

    expected_object_bytes = production_projection(source, source_sha)
    object_path = ASSET_ROOT / object_entry["productionPath"]
    actual_object_bytes = object_path.read_bytes()
    if actual_object_bytes != expected_object_bytes:
        mismatch_at = next(
            (index for index, (left, right) in enumerate(zip(expected_object_bytes, actual_object_bytes)) if left != right),
            min(len(expected_object_bytes), len(actual_object_bytes)),
        )
        fail(
            "object_dissolve_behavior source projection mismatch "
            f"expectedSha256={sha256(expected_object_bytes)} actualSha256={sha256(actual_object_bytes)} "
            f"expectedBytes={len(expected_object_bytes)} actualBytes={len(actual_object_bytes)} "
            f"firstDifferenceByte={mismatch_at}"
        )

    verified: dict[str, tuple[bytes, str]] = {}
    production_paths: set[str] = set()
    for item in manifest_assets:
        path = item.get("productionPath", "")
        if path in production_paths or not path.startswith("transition_visual_execution/v1_1/"):
            fail(f"duplicate or out-of-root production asset path: {path}")
        production_paths.add(path)
        payload = (ASSET_ROOT / path).read_bytes()
        actual_sha = sha256(payload)
        if not payload or actual_sha != item.get("productionSha256") or len(payload) != item.get("bytes"):
            fail(
                f"manifest raw-byte mismatch id={item.get('resourceId')} path={path} "
                f"expectedSha256={item.get('productionSha256')} actualSha256={actual_sha} "
                f"expectedBytes={item.get('bytes')} actualBytes={len(payload)}"
            )
        verified[path] = (payload, actual_sha)

    return {
        "source_repository": "pan277942135/AI-Orb-Demo",
        "source_commit": EXPECTED_SOURCE_COMMIT,
        "source_path": "releases/water-world-v2-v21/tab3_visual_execution_resources_v1_1/03_OBJECT_DISSOLVE/OBJECT_DISSOLVE_BEHAVIOR_CONTRACT.json",
        "source_sha256": source_sha,
        "source_bytes": len(source_bytes),
        "projected_object_sha256": sha256(expected_object_bytes),
        "projected_object_bytes": len(expected_object_bytes),
        "manifest_sha256": sha256(manifest_bytes),
        "asset_count": len(verified),
        "assets": {path: {"sha256": digest, "bytes": len(data)} for path, (data, digest) in sorted(verified.items())},
        "classifier_class_map_sha256": species_report["class_map_sha256"],
        "classifier_class_count": species_report["class_count"],
        "glyph_coverage_character_count": species_report["coverage_character_count"],
        "glyph_font_count": species_report["font_count"],
    }


def verify_apk(apk_path: Path, report: dict[str, Any]) -> None:
    with zipfile.ZipFile(apk_path) as apk:
        names = apk.namelist()
        counts: dict[str, int] = {}
        for name in names:
            counts[name] = counts.get(name, 0) + 1
        def read_apk_asset(path: str) -> bytes:
            name = "assets/" + path
            if counts.get(name) != 1:
                fail(f"APK optical asset must exist once: {name} count={counts.get(name, 0)}")
            return apk.read(name)
        verify_optical_textures(read_apk_asset, "APK")
        manifest = load_json(MANIFEST.read_bytes(), str(MANIFEST))
        for item in manifest["assets"]:
            apk_path_name = "assets/" + item["productionPath"]
            if counts.get(apk_path_name) != 1:
                fail(f"APK entry must exist once: {apk_path_name} count={counts.get(apk_path_name, 0)}")
            payload = apk.read(apk_path_name)
            actual_sha = sha256(payload)
            if actual_sha != item["productionSha256"] or len(payload) != item["bytes"]:
                fail(
                    f"APK raw-byte mismatch id={item['resourceId']} path={apk_path_name} "
                    f"expectedSha256={item['productionSha256']} actualSha256={actual_sha} "
                    f"expectedBytes={item['bytes']} actualBytes={len(payload)}"
                )
        for required in (
            "assets/transition_visual_execution/v1_1/PRODUCTION_ASSET_MANIFEST.json",
            "assets/class_map.json",
            "assets/transition_contracts/glyph_coverage_matrix.json",
            "assets/transition_contracts/orb_glyph_runtime_contract_v2.json",
        ):
            if counts.get(required) != 1:
                fail(f"APK required Glyph resource must exist once: {required} count={counts.get(required, 0)}")
        contract_bytes = apk.read("assets/transition_contracts/orb_glyph_runtime_contract_v2.json")
        font_contract = load_json(contract_bytes, "APK Glyph runtime contract")
        font_hashes = font_contract.get("glyph", {}).get("fontAssetSha256", {})
        font_bytes: dict[str, bytes] = {}
        for font, expected_sha in font_hashes.items():
            font_path = f"assets/fonts/{font}"
            if counts.get(font_path) != 1:
                fail(f"APK Glyph font must exist once: {font_path} count={counts.get(font_path, 0)}")
            payload = apk.read(font_path)
            actual_sha = sha256(payload)
            if actual_sha != expected_sha:
                fail(f"APK Glyph font SHA mismatch font={font} expected={expected_sha} actual={actual_sha}")
            font_bytes[font] = payload
        species_report = validate_class_map_and_coverage(
            apk.read("assets/class_map.json"),
            apk.read("assets/transition_contracts/glyph_coverage_matrix.json"),
            contract_bytes,
            font_bytes,
            "APK",
        )
        report["apk_glyph_resource_check"] = {
            "apk": str(apk_path),
            "class_count": species_report["class_count"],
            "species_key_count": species_report["species_key_count"],
            "species_name_count": species_report["species_name_count"],
            "coverage_character_count": species_report["coverage_character_count"],
            "verified_font_count": species_report["font_count"],
            "class_map_sha256": species_report["class_map_sha256"],
            "asset_entry_count": len(manifest["assets"]),
            "object_dissolve_behavior_sha256": report["projected_object_sha256"],
            "object_dissolve_behavior_bytes": report["projected_object_bytes"],
        }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", type=Path)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    report = verify_source_assets()
    if args.apk:
        verify_apk(args.apk, report)
    serialized = json.dumps(report, indent=2, ensure_ascii=False) + "\n"
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(serialized, encoding="utf-8")
    print("WATER_WORLD_VISUAL_ASSET_CHECK_PASS")
    print(f"SOURCE_COMMIT={EXPECTED_SOURCE_COMMIT}")
    print(f"SOURCE_SHA256={report['source_sha256']}")
    print(f"OBJECT_DISSOLVE_SHA256={report['projected_object_sha256']}")
    print(f"OBJECT_DISSOLVE_BYTES={report['projected_object_bytes']}")
    print(f"MANIFEST_ASSET_COUNT={report['asset_count']}")
    if args.apk:
        apk_check = report["apk_glyph_resource_check"]
        print(f"APK_GLYPH_CLASS_COUNT={apk_check['class_count']}")
        print(f"APK_GLYPH_FONT_COUNT={apk_check['verified_font_count']}")
        print(f"APK_GLYPH_RESOURCE_COUNT={apk_check['asset_entry_count']}")


if __name__ == "__main__":
    main()
