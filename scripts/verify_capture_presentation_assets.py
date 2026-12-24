#!/usr/bin/env python3
"""Decode exact capture/AI Orb/Processing raster bytes, including those inside the APK."""
import argparse
import io
import hashlib
import struct
import zipfile
import json
import zlib
from pathlib import Path

try:
    from PIL import Image
except ModuleNotFoundError:  # pragma: no cover - CI provides Pillow
    Image = None

ROOT = Path(__file__).resolve().parents[1]
CANONICAL_CAPTURE_SOURCE = ROOT / "design/system/components/primary_capture_button/assets/capture_button_main_v1.png"
CANONICAL_CAPTURE_SHA256 = "501abcc58a65263dd879ad198a0a033630ab4bdcaf945eb02599e4f1249ca327"
R212_CRYSTAL_RELATIVE = "recognition-ui/src/main/res/drawable-nodpi/r212_crystal.png"
R212_CRYSTAL_SOURCE = ROOT / R212_CRYSTAL_RELATIVE
R212_CRYSTAL_SHA256 = "cf3b45c06c49f6ded20fc26b1f715b869bcb66642017ec57a26d414dd65f7e45"
R212_CRYSTAL_BYTES = 89574
R212_CRYSTAL_SIZE = (240, 240)

ASSETS = {
    "r212_crystal": {"alpha": True, "min_dimension": 240, "exact_size": R212_CRYSTAL_SIZE},
    "capture_button_main_v1": {"alpha": True, "min_dimension": 192},
    "ai_orb_camera_activated_v1": {"alpha": True, "min_dimension": 256},
    "camera_mint_background_v2": {"alpha": False, "min_dimension": 256},
    "processing_mint_background_v1": {"alpha": False, "min_dimension": 256},
}

HOME_IDLE_LEGACY_SHA256 = "f8114d5d6d1b2211ce3527e849b07ed9434d8d102f88b247bac28aa2eaea870a"
LIBRARY_DRAWABLES = ROOT / "recognition-ui/src/main/res/drawable-nodpi"
APP_DRAWABLES = ROOT / "app/src/main/res/drawable-nodpi"
LIBRARY_ASSET_STEMS = {"r212_crystal", "capture_button_main_v1", "ai_orb_camera_activated_v1"}


def _decode_png_rgba_stdlib(data: bytes) -> tuple[int, int, int, bytes]:
    """Decode an 8-bit PNG into raw RGBA bytes using only stdlib struct+zlib."""
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("not a PNG stream")
    pos = 8
    width = height = bit_depth = color_type = 0
    saw_ihdr = saw_iend = False
    idat = bytearray()
    while pos < len(data):
        if pos + 8 > len(data):
            raise ValueError("truncated PNG chunk header")
        length = struct.unpack(">I", data[pos:pos + 4])[0]
        chunk_type = data[pos + 4:pos + 8]
        chunk_start = pos + 8
        chunk_end = chunk_start + length
        crc_end = chunk_end + 4
        if crc_end > len(data):
            raise ValueError(f"truncated PNG chunk {chunk_type!r}")
        payload = data[chunk_start:chunk_end]
        expected_crc = struct.unpack(">I", data[chunk_end:crc_end])[0]
        if (zlib.crc32(chunk_type + payload) & 0xFFFFFFFF) != expected_crc:
            raise ValueError(f"PNG CRC mismatch in {chunk_type!r}")
        if chunk_type == b"IHDR":
            if saw_ihdr or length != 13:
                raise ValueError("invalid IHDR chunk")
            width, height, bit_depth, color_type = struct.unpack(">IIBB", payload[:10])
            comp, filt, interlace = struct.unpack(">BBB", payload[10:13])
            if comp != 0 or filt != 0 or interlace != 0:
                raise ValueError("unsupported PNG encoding parameters")
            saw_ihdr = True
        elif chunk_type == b"IDAT":
            idat.extend(payload)
        elif chunk_type == b"IEND":
            if length != 0:
                raise ValueError("invalid IEND chunk")
            saw_iend = True
            pos = crc_end
            break
        pos = crc_end
    if not saw_ihdr or not saw_iend or not idat or pos != len(data):
        raise ValueError("incomplete or trailing PNG payload")
    bpp = {6: 4, 2: 3}.get(color_type)
    if bpp is None or bit_depth != 8:
        raise ValueError(f"unsupported PNG bit_depth={bit_depth} color_type={color_type}")
    raw = zlib.decompress(bytes(idat))
    stride = width * bpp
    if len(raw) != height * (1 + stride):
        raise ValueError("PNG scanline payload length mismatch")
    rows = []
    idx = 0
    for _ in range(height):
        ft = raw[idx]
        idx += 1
        row = bytearray(raw[idx:idx + stride])
        idx += stride
        prev = rows[-1] if rows else bytearray(stride)
        if ft == 1:
            for i in range(bpp, stride):
                row[i] = (row[i] + row[i - bpp]) & 0xFF
        elif ft == 2:
            for i in range(stride):
                row[i] = (row[i] + prev[i]) & 0xFF
        elif ft == 3:
            for i in range(stride):
                a = row[i - bpp] if i >= bpp else 0
                row[i] = (row[i] + ((a + prev[i]) >> 1)) & 0xFF
        elif ft == 4:
            for i in range(stride):
                a = row[i - bpp] if i >= bpp else 0
                b = prev[i]
                c = prev[i - bpp] if i >= bpp else 0
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                row[i] = (row[i] + pr) & 0xFF
        elif ft != 0:
            raise ValueError(f"unsupported PNG filter type {ft}")
        rows.append(row)
    if color_type == 6:
        rgba = b"".join(rows)
    else:
        out = bytearray(width * height * 4)
        j = 0
        for row in rows:
            for i in range(0, stride, 3):
                out[j] = row[i]
                out[j + 1] = row[i + 1]
                out[j + 2] = row[i + 2]
                out[j + 3] = 255
                j += 4
        rgba = bytes(out)
    return width, height, color_type, rgba


def _require_pillow() -> None:
    if Image is None:
        raise RuntimeError(
            "Pillow (PIL) is required for full raster/WebP/APK decoding; refusing to skip verification."
        )


def verify_home_binding(root: Path = ROOT, check_legacy_manifest: bool = True):
    # Preserve frozen historical ai_orb_core manifest provenance check.
    legacy_expected = "recognition-ui/src/main/res/drawable-nodpi/ai_orb_camera_activated_v1.webp"
    if check_legacy_manifest:
        manifest = json.loads((root / "design/system/components/ai_orb_core/manifest.json").read_text(encoding="utf-8"))
        if manifest["runtime_binding_targets"]["idle_capture_resource"] != legacy_expected:
            raise ValueError("Historical ai_orb_core manifest binding drift")
        if manifest["source_assets"][2]["path"] != legacy_expected:
            raise ValueError("Historical activated WebP path drift")
    legacy_webp = root / legacy_expected
    if not legacy_webp.is_file() or hashlib.sha256(legacy_webp.read_bytes()).hexdigest() != HOME_IDLE_LEGACY_SHA256:
        raise ValueError("Historical ai_orb_camera_activated_v1 WebP identity drift")

    # Active V8 production HOME_IDLE binding must point to r212_crystal.png.
    crystal_path = root / R212_CRYSTAL_RELATIVE
    if not crystal_path.is_file():
        raise ValueError(f"Missing V8 crystal shutter asset: {R212_CRYSTAL_RELATIVE}")
    crystal_bytes = crystal_path.read_bytes()
    verify_r212_crystal_identity(crystal_bytes, packaged=False, source_path=crystal_path)

    capture_button = (root / "recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/YuJianCaptureButton.kt").read_text(encoding="utf-8")
    home = (root / "app/src/main/java/com/yujian/ai/ui/home/HomeCameraButton.kt").read_text(encoding="utf-8")
    handoff = (root / "app/src/main/java/com/yujian/ai/ui/home/CaptureEntryButtonHandoff.kt").read_text(encoding="utf-8")
    if "val HOME_IDLE: Int get() = R.drawable.ai_orb_camera_activated_v1" in capture_button:
        raise ValueError("Home idle resource must not revert to legacy ai_orb_camera_activated_v1")
    if "val HOME_IDLE: Int get() = R.drawable.r212_crystal" not in capture_button:
        raise ValueError("Home idle resource identity drift: expected R.drawable.r212_crystal")
    if "frozenVisualResource: Int = R.drawable.r212_crystal" not in capture_button:
        raise ValueError("YuJianCaptureButton default frozenVisualResource drift: expected R.drawable.r212_crystal")
    for name, source in (("HomeCameraButton", home), ("CaptureEntryButtonHandoff", handoff)):
        if "frozenVisualResource = YuJianCaptureButtonAssets.HOME_IDLE" not in source:
            raise ValueError(f"{name}: home/handoff resource binding drift")
    print("HOME_IDLE_RESOURCE_IDENTITY=PASS (r212_crystal)")


def verify(name, data, requirements):
    _require_pillow()
    with Image.open(io.BytesIO(data)) as image:
        image.verify()
    with Image.open(io.BytesIO(data)) as image:
        image.load()
        if min(image.size) < requirements["min_dimension"]:
            raise ValueError(f"{name}: raster too small: {image.size}")
        exact_size = requirements.get("exact_size")
        if exact_size is not None and image.size != exact_size:
            raise ValueError(f"{name}: raster size mismatch: {image.size} != {exact_size}")
        alpha_required = requirements["alpha"]
        if alpha_required:
            if "A" not in image.getbands():
                raise ValueError(f"{name}: missing alpha channel")
            alpha = image.getchannel("A")
            for point in [(0, 0), (image.width - 1, 0), (0, image.height - 1), (image.width - 1, image.height - 1)]:
                if alpha.getpixel(point) != 0:
                    raise ValueError(f"{name}: opaque outer corner at {point}")
        print(f"DECODE_PASS {name} {image.format} {image.width}x{image.height} alpha={alpha_required}")


def verify_canonical_capture_identity(runtime_bytes, packaged=False):
    _require_pillow()
    source_bytes = CANONICAL_CAPTURE_SOURCE.read_bytes()
    source_sha = hashlib.sha256(source_bytes).hexdigest()
    if source_sha != CANONICAL_CAPTURE_SHA256:
        raise ValueError(f"Frozen Primary Capture Button source SHA mismatch: {source_sha}")
    runtime_sha = hashlib.sha256(runtime_bytes).hexdigest()
    if packaged:
        with Image.open(io.BytesIO(source_bytes)) as source_image, Image.open(io.BytesIO(runtime_bytes)) as runtime_image:
            source_image.load()
            runtime_image.load()
            if source_image.size != runtime_image.size or source_image.convert("RGBA").tobytes() != runtime_image.convert("RGBA").tobytes():
                raise ValueError(f"Packaged Primary Capture Button pixels differ from frozen source: {runtime_sha}")
        print(f"CANONICAL_CAPTURE_PIXEL_IDENTITY=PASS source_sha256={source_sha} packaged_sha256={runtime_sha}")
    else:
        if runtime_bytes != source_bytes:
            raise ValueError(f"Runtime Primary Capture Button is not byte-identical to frozen source: {runtime_sha}")
        print(f"CANONICAL_CAPTURE_BYTE_IDENTITY=PASS sha256={runtime_sha}")


def verify_r212_crystal_identity(runtime_bytes: bytes, packaged: bool = False, source_path: Path = R212_CRYSTAL_SOURCE):
    runtime_sha = hashlib.sha256(runtime_bytes).hexdigest()
    if not packaged:
        if len(runtime_bytes) != R212_CRYSTAL_BYTES:
            raise ValueError(f"R212 crystal byte size mismatch: {len(runtime_bytes)} != {R212_CRYSTAL_BYTES}")
        if runtime_sha != R212_CRYSTAL_SHA256:
            raise ValueError(f"R212 crystal SHA256 mismatch: {runtime_sha} != {R212_CRYSTAL_SHA256}")
        width, height, color_type, rgba = _decode_png_rgba_stdlib(runtime_bytes)
        if (width, height) != R212_CRYSTAL_SIZE or color_type != 6:
            raise ValueError(f"R212 crystal must be 240x240 RGBA PNG, got {width}x{height} color_type={color_type}")
        for x, y in ((0, 0), (width - 1, 0), (0, height - 1), (width - 1, height - 1)):
            alpha = rgba[(y * width + x) * 4 + 3]
            if alpha != 0:
                raise ValueError(f"R212 crystal outer corner ({x},{y}) is not transparent (alpha={alpha})")
        print(f"R212_CRYSTAL_BYTE_IDENTITY=PASS sha256={runtime_sha} size={width}x{height}")
        return

    source_bytes = source_path.read_bytes()
    source_sha = hashlib.sha256(source_bytes).hexdigest()
    if source_sha != R212_CRYSTAL_SHA256:
        raise ValueError(f"Frozen R212 crystal source SHA mismatch: {source_sha}")
    if Image is not None:
        with Image.open(io.BytesIO(source_bytes)) as src_img, Image.open(io.BytesIO(runtime_bytes)) as pkg_img:
            src_img.load()
            pkg_img.load()
            if pkg_img.size != R212_CRYSTAL_SIZE or "A" not in pkg_img.getbands():
                raise ValueError(f"Packaged R212 crystal must be 240x240 RGBA, got {pkg_img.size} bands={pkg_img.getbands()}")
            pkg_rgba = pkg_img.convert("RGBA").tobytes()
            src_rgba = src_img.convert("RGBA").tobytes()
    else:
        sw, sh, sct, src_rgba = _decode_png_rgba_stdlib(source_bytes)
        pw, ph, pct, pkg_rgba = _decode_png_rgba_stdlib(runtime_bytes)
        if (sw, sh) != R212_CRYSTAL_SIZE or sct != 6 or (pw, ph) != R212_CRYSTAL_SIZE or pct != 6:
            raise ValueError(f"Packaged R212 crystal must be 240x240 RGBA PNG, got {pw}x{ph} color_type={pct}")
    w, h = R212_CRYSTAL_SIZE
    for x, y in ((0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1)):
        alpha = pkg_rgba[(y * w + x) * 4 + 3]
        if alpha != 0:
            raise ValueError(f"Packaged R212 crystal outer corner ({x},{y}) is not transparent (alpha={alpha})")
    if src_rgba != pkg_rgba:
        raise ValueError(f"Packaged R212 crystal pixels differ from frozen source: {runtime_sha}")
    print(f"R212_CRYSTAL_PIXEL_IDENTITY=PASS source_sha256={source_sha} packaged_sha256={runtime_sha}")


def verify_apk_r212_crystal(apk_path: Path, source_path: Path = R212_CRYSTAL_SOURCE) -> None:
    """Standalone helper checking r212_crystal inside an APK archive."""
    with zipfile.ZipFile(apk_path) as archive:
        paths = [p for p in archive.namelist() if p.startswith("res/drawable") and Path(p).stem == "r212_crystal"]
        if len(paths) != 1:
            raise ValueError(f"r212_crystal: expected one packaged raster, got {paths}")
        verify_r212_crystal_identity(archive.read(paths[0]), packaged=True, source_path=source_path)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", type=Path)
    parser.add_argument(
        "--bindings-only",
        action="store_true",
        help="Verify active V8 HOME_IDLE Kotlin binding and r212_crystal.png stdlib integrity only.",
    )
    args = parser.parse_args()
    verify_home_binding(ROOT, check_legacy_manifest=not args.bindings_only)
    if args.bindings_only:
        print("CAPTURE_PRESENTATION_BINDINGS=PASS (full WebP/canonical decode requires Pillow)")
        return
    if args.apk:
        with zipfile.ZipFile(args.apk) as archive:
            for stem, requirements in ASSETS.items():
                paths = [p for p in archive.namelist() if p.startswith("res/drawable") and Path(p).stem == stem]
                if len(paths) != 1:
                    raise ValueError(f"{stem}: expected one packaged raster, got {paths}")
                data = archive.read(paths[0])
                verify(paths[0], data, requirements)
                if stem == "capture_button_main_v1":
                    verify_canonical_capture_identity(data, packaged=True)
                elif stem == "r212_crystal":
                    verify_r212_crystal_identity(data, packaged=True)
    else:
        for stem, requirements in ASSETS.items():
            resource_root = LIBRARY_DRAWABLES if stem in LIBRARY_ASSET_STEMS else APP_DRAWABLES
            paths = list(resource_root.glob(stem + ".*"))
            if len(paths) != 1:
                raise ValueError(f"{stem}: expected one source raster, got {paths}")
            data = paths[0].read_bytes()
            verify(paths[0].name, data, requirements)
            if stem == "capture_button_main_v1":
                verify_canonical_capture_identity(data)
            elif stem == "r212_crystal":
                verify_r212_crystal_identity(data)
    print("CAPTURE_PRESENTATION_RASTER_DECODE=PASS")


if __name__ == "__main__":
    main()
