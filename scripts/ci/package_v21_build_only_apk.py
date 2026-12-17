#!/usr/bin/env python3
"""Stage one exact-source ARM64-compatible Debug APK with verifiable metadata."""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import zipfile
from pathlib import Path


EXPECTED_APPLICATION_ID = "com.yujian.ai.uiv2"


def run(command: list[str]) -> str:
    completed = subprocess.run(command, check=True, capture_output=True, text=True)
    return completed.stdout + completed.stderr


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--source-sha", required=True)
    parser.add_argument("--output-dir", required=True, type=Path)
    parser.add_argument("--aapt", required=True, type=Path)
    parser.add_argument("--apksigner", required=True, type=Path)
    args = parser.parse_args()

    if not re.fullmatch(r"[0-9a-f]{40}", args.source_sha):
        raise SystemExit("SOURCE_SHA must be a full lowercase Git SHA")
    if not args.apk.is_file() or args.apk.stat().st_size == 0:
        raise SystemExit(f"Debug APK is missing or empty: {args.apk}")
    if subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip() != args.source_sha:
        raise SystemExit("checked-out source SHA does not match the requested artifact SHA")

    badging = run([str(args.aapt), "dump", "badging", str(args.apk)])
    package = re.search(
        r"(?m)^package: name='([^']+)' versionCode='([^']+)' versionName='([^']*)'",
        badging,
    )
    if package is None:
        raise SystemExit("aapt did not return the APK package/version identity")
    application_id, version_code, version_name = package.groups()
    if application_id != EXPECTED_APPLICATION_ID:
        raise SystemExit(f"unexpected application id: {application_id}")

    signature = run([str(args.apksigner), "verify", "--verbose", "--print-certs", str(args.apk)])
    certs = re.findall(
        r"(?mi)^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-f]{64})\s*$",
        signature,
    )
    if len(certs) != 1:
        raise SystemExit(f"expected one verified signing certificate, found {len(certs)}")

    with zipfile.ZipFile(args.apk) as apk:
        abis = sorted({
            entry.split("/")[1]
            for entry in apk.namelist()
            if entry.startswith("lib/") and entry.count("/") >= 2 and entry.endswith(".so")
        })
    if "arm64-v8a" not in abis:
        raise SystemExit(f"APK is not ARM64-compatible; packaged ABIs: {abis}")

    args.output_dir.mkdir(parents=True, exist_ok=True)
    apk_name = f"YuJian_V21_Debug_{args.source_sha[:12]}.apk"
    staged_apk = args.output_dir / apk_name
    shutil.copyfile(args.apk, staged_apk)
    apk_bytes = staged_apk.read_bytes()
    apk_sha256 = hashlib.sha256(apk_bytes).hexdigest()
    metadata = {
        "source_sha": args.source_sha,
        "apk_file": apk_name,
        "apk_size_bytes": len(apk_bytes),
        "apk_sha256": apk_sha256,
        "application_id": application_id,
        "version_code": int(version_code),
        "version_name": version_name,
        "signing_certificate_sha256": certs[0],
        "packaged_abis": abis,
        "build_variant": "debug",
        "closure_state": "BUILD_PASS / DEVICE_QA_PENDING",
    }
    metadata_path = args.output_dir / "apk-provenance.json"
    metadata_path.write_text(json.dumps(metadata, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    metadata_sha256 = hashlib.sha256(metadata_path.read_bytes()).hexdigest()
    (args.output_dir / "SHA256SUMS").write_text(
        f"{apk_sha256}  {apk_name}\n{metadata_sha256}  apk-provenance.json\n",
        encoding="utf-8",
    )
    print(json.dumps(metadata, sort_keys=True))


if __name__ == "__main__":
    main()
