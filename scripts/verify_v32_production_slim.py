#!/usr/bin/env python3
"""Check the production source boundaries retained by the V3.2 slim build."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
CONTRACT = json.loads((ROOT / "scripts/ci/acceptance_apk_contract.json").read_text())
for item in CONTRACT["required_assets"]:
    path = item["path"].removeprefix("assets/")
    candidates = [ASSETS / path, ROOT / "waterlight-renderer/src/main/assets" / path]
    file = next((p for p in candidates if p.is_file()), None)
    # The task bundle is materialized from pinned parts before this check.
    if file is None or hashlib.sha256(file.read_bytes()).hexdigest() != item["sha256"]:
        raise SystemExit(f"SLIM_SOURCE=FAIL required asset {path}")
for prefix in CONTRACT["forbidden_asset_prefixes"]:
    path = prefix.removeprefix("assets/").rstrip("/")
    for candidate in (ASSETS / path, ROOT / "waterlight-renderer/src/main/assets" / path):
        if candidate.is_file() or (candidate.is_dir() and any(p.is_file() for p in candidate.rglob("*"))):
            raise SystemExit(f"SLIM_SOURCE=FAIL legacy asset {path}")
app = (ROOT / "app/src/main/java/com/yujian/ai/YujianApp.kt").read_text()
if "first_capture_guide" in app or "WaterWorldProductionOrb(" in app:
    raise SystemExit("SLIM_SOURCE=FAIL legacy production entry")
print("SLIM_SOURCE=PASS")
