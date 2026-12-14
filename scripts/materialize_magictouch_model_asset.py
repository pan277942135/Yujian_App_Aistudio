#!/usr/bin/env python3
"""Reassemble the pinned raw MagicTouch V2 task bundle for Android builds."""

from __future__ import annotations

import hashlib
import os
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE_DIR = ROOT / "build-support/magictouch-assets"
OUTPUT = ROOT / "app/src/main/assets/models/magic_touch_v2_int8.task"
EXPECTED_BYTES = 30_525_312
EXPECTED_SHA256 = "38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03"
PART_SIZES = (8_000_000, 8_000_000, 8_000_000, 6_525_312)


def materialize() -> Path:
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    digest = hashlib.sha256()
    total = 0
    descriptor, temp_name = tempfile.mkstemp(prefix="magic-touch-v2-", dir=OUTPUT.parent)
    try:
        with os.fdopen(descriptor, "wb") as target:
            for index, expected_size in enumerate(PART_SIZES):
                source = SOURCE_DIR / f"magic_touch_v2_int8.task.part-{index:02d}"
                data = source.read_bytes()
                if len(data) != expected_size:
                    raise ValueError(f"unexpected part size for {source.name}: {len(data)}")
                target.write(data)
                digest.update(data)
                total += len(data)
            target.flush()
            os.fsync(target.fileno())
        actual_sha = digest.hexdigest()
        if total != EXPECTED_BYTES or actual_sha != EXPECTED_SHA256:
            raise ValueError(f"assembled model mismatch: bytes={total}, sha256={actual_sha}")
        os.replace(temp_name, OUTPUT)
    except Exception:
        try:
            os.unlink(temp_name)
        except FileNotFoundError:
            pass
        raise
    return OUTPUT


if __name__ == "__main__":
    try:
        result = materialize()
    except (OSError, ValueError) as error:
        raise SystemExit(f"MAGICTOUCH_MODEL_MATERIALIZE=FAIL: {error}") from error
    print("MAGICTOUCH_MODEL_MATERIALIZE=PASS")
    print(f"path={result.relative_to(ROOT)}")
    print(f"bytes={EXPECTED_BYTES}")
    print(f"sha256={EXPECTED_SHA256}")
