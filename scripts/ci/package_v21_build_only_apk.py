#!/usr/bin/env python3
"""Stage one exact-source ARM64 acceptance Debug APK behind a hard content contract.

The gate is deliberately fail-closed: ABI scope, forbidden training artifacts,
required runtime model/asset digests, zip compression rules, signature identity,
package identity and source SHA are all verified before anything is staged.
Any violation aborts the run, so a universal (four-ABI) APK or an APK that still
carries `.pth`/`.pt` training weights can never be published as acceptance.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

CONTRACT_PATH = Path(__file__).resolve().parent / "acceptance_apk_contract.json"
EXPECTED_APPLICATION_ID = "com.yujian.ai.uiv2"


def sha256_stream(handle) -> str:
    digest = hashlib.sha256()
    for block in iter(lambda: handle.read(1024 * 1024), b""):
        digest.update(block)
    return digest.hexdigest()


def file_sha256(path: Path) -> str:
    with Path(path).open("rb") as handle:
        return sha256_stream(handle)


def load_contract(path: Path = CONTRACT_PATH) -> dict:
    return json.loads(Path(path).read_text(encoding="utf-8"))


def run(command: list[str]) -> str:
    completed = subprocess.run(command, capture_output=True, text=True)
    if completed.returncode:
        raise RuntimeError(f"{command[0]} failed ({completed.returncode}): {completed.stderr.strip()}")
    return completed.stdout + completed.stderr


def parse_badging(badging: str) -> tuple[str | None, str | None, str | None]:
    match = re.search(
        r"(?m)^package: name='([^']+)' versionCode='([^']+)' versionName='([^']*)'",
        badging,
    )
    if match is None:
        return None, None, None
    return match.group(1), match.group(2), match.group(3)


def parse_signer_certs(signature: str) -> list[str]:
    return re.findall(
        r"(?mi)^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-f]{64})\s*$",
        signature,
    )


def packaged_abis(names: list[str]) -> list[str]:
    abis: set[str] = set()
    for entry in names:
        parts = entry.split("/")
        if len(parts) >= 3 and parts[0] == "lib" and entry.endswith(".so"):
            abis.add(parts[1])
    return sorted(abis)


def build_report(
    apk_path: Path,
    *,
    contract: dict,
    application_id: str | None,
    version_code: str | None,
    version_name: str | None,
    signer_certs: list[str],
    source_sha: str,
    expected_source_sha: str,
) -> tuple[dict, list[str]]:
    """Return (report, violations) for one APK. Pure inspection, no staging."""

    violations: list[str] = []
    required = {item["path"]: item["sha256"] for item in contract["required_assets"]}
    forbidden_ext = {ext.lower() for ext in contract.get("forbidden_extensions", [])}
    forbidden_prefixes = tuple(contract.get("forbidden_asset_prefixes", []))
    forbidden_markers = [marker.lower() for marker in contract.get("forbidden_name_markers", [])]
    uncompressed_suffixes = tuple(contract.get("uncompressed_required_suffixes", []))
    model_ext = {ext.lower() for ext in contract.get("model_binary_extensions", [])}

    with zipfile.ZipFile(apk_path) as apk:
        infos = apk.infolist()
        names = [info.filename for info in infos]
        by_name = {info.filename: info for info in infos}

        abis = packaged_abis(names)
        required_abis = list(contract["required_abis"])
        if abis != sorted(required_abis):
            violations.append(f"packaged ABIs must be exactly {sorted(required_abis)}; found {abis}")
        if not any(entry.startswith(f"lib/{required_abis[0]}/") for entry in names):
            violations.append(f"no {required_abis[0]} native library is packaged")

        forbidden_seen: set[str] = set()
        for info in infos:
            name = info.filename
            lowered = name.lower()
            reasons = []
            if Path(lowered).suffix in forbidden_ext:
                reasons.append("training artifact extension")
            if name.startswith("assets/") and forbidden_prefixes and name.startswith(forbidden_prefixes):
                reasons.append("forbidden legacy asset prefix")
            if name.startswith("assets/") and any(marker in lowered for marker in forbidden_markers):
                reasons.append("training artifact name marker")
            if reasons:
                forbidden_seen.add(name)
                violations.append(f"forbidden packaged file: {name} ({'; '.join(reasons)})")

        digests: dict[str, str] = {}
        for path, expected_sha in required.items():
            info = by_name.get(path)
            if info is None:
                violations.append(f"required runtime asset missing: {path}")
                continue
            actual = sha256_stream(apk.open(info))
            digests[path] = actual
            if actual != expected_sha:
                violations.append(f"required asset digest mismatch: {path} {actual} != {expected_sha}")
            if path.endswith(uncompressed_suffixes) and info.compress_type != zipfile.ZIP_STORED:
                violations.append(f"required asset must stay uncompressed for mmap: {path}")

        duplicates: dict[str, list[str]] = {}
        for path in required:
            info = by_name.get(path)
            if info is None or not path.lower().endswith(tuple(model_ext)):
                continue
            duplicates.setdefault(digests.get(path) or sha256_stream(apk.open(info)), []).append(path)
        for digest, paths in duplicates.items():
            if len(paths) > 1:
                violations.append(f"duplicate model copies packaged ({digest}): {', '.join(paths)}")

        packaged_models = sorted(
            entry for entry in names
            if entry.startswith("assets/") and entry.lower().endswith(tuple(model_ext))
        )
        unexpected = sorted(set(packaged_models) - set(required) - forbidden_seen)
        if unexpected:
            violations.append(f"unexpected model binaries packaged: {', '.join(unexpected)}")

        asset_bytes: dict[str, dict[str, int]] = {}
        for info in infos:
            name = info.filename.lower()
            if info.is_dir() or not name.startswith("assets/"):
                continue
            suffix = Path(name).suffix
            category = ("models" if suffix in model_ext else
                        "images" if suffix in {".png", ".jpg", ".jpeg", ".webp", ".gif"} else
                        "fonts" if suffix in {".ttf", ".otf"} else "other")
            bucket = asset_bytes.setdefault(category, {"compressed": 0, "uncompressed": 0, "entries": 0})
            bucket["compressed"] += info.compress_size
            bucket["uncompressed"] += info.file_size
            bucket["entries"] += 1

        abi_bytes: dict[str, dict[str, int]] = {}
        for info in infos:
            parts = info.filename.split("/")
            if info.filename.startswith("lib/") and len(parts) >= 3:
                bucket = abi_bytes.setdefault(parts[1], {"compressed": 0, "uncompressed": 0, "entries": 0})
                bucket["compressed"] += info.compress_size
                bucket["uncompressed"] += info.file_size
                bucket["entries"] += 1

    if application_id != contract.get("application_id", EXPECTED_APPLICATION_ID):
        violations.append(f"unexpected application id: {application_id}")
    if version_code is None or version_name is None:
        violations.append("aapt did not return the APK version identity")
    if len(signer_certs) != 1:
        violations.append(f"expected exactly one verified signing certificate, found {len(signer_certs)}")
    if not re.fullmatch(r"[0-9a-f]{40}", source_sha):
        violations.append("source SHA must be a full lowercase Git SHA")
    if source_sha != expected_source_sha:
        violations.append(f"APK source SHA {source_sha} does not match checked-out HEAD {expected_source_sha}")

    report = {
        "source_sha": source_sha,
        "apk_file": apk_path.name,
        "apk_size_bytes": apk_path.stat().st_size,
        "apk_sha256": file_sha256(apk_path),
        "application_id": application_id,
        "version_code": int(version_code) if version_code and version_code.isdigit() else version_code,
        "version_name": version_name,
        "signing_certificate_sha256": signer_certs[0] if signer_certs else None,
        "packaged_abis": abis,
        "native_library_bytes_by_abi": abi_bytes,
        "asset_bytes_by_category": asset_bytes,
        "required_asset_count": len(required),
        "build_variant": "debug",
        "acceptance_contract": "PASS" if not violations else "FAIL",
        "violations": violations,
    }
    return report, violations


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--source-sha", required=True)
    parser.add_argument("--output-dir", required=True, type=Path)
    parser.add_argument("--aapt", type=Path)
    parser.add_argument("--apkanalyzer", type=Path)
    parser.add_argument("--apksigner", required=True, type=Path)
    parser.add_argument("--contract", type=Path, default=CONTRACT_PATH)
    parser.add_argument("--variant", choices=("debug", "release"), default="debug")
    args = parser.parse_args()
    # Android SDK manifest tools require a fully qualified APK path.
    args.apk = args.apk.resolve()

    if not re.fullmatch(r"[0-9a-f]{40}", args.source_sha):
        raise SystemExit("SOURCE_SHA must be a full lowercase Git SHA")
    if not args.apk.is_file() or args.apk.stat().st_size == 0:
        raise SystemExit(f"Debug APK is missing or empty: {args.apk}")

    expected_source_sha = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    if expected_source_sha != args.source_sha:
        raise SystemExit(
            f"checked-out source SHA {expected_source_sha} does not match requested {args.source_sha}"
        )

    contract = load_contract(args.contract)
    if args.apkanalyzer:
        manifest = ET.fromstring(run([str(args.apkanalyzer), "manifest", "print", str(args.apk)]))
        android = "{http://schemas.android.com/apk/res/android}"
        application_id = manifest.get("package")
        version_code = manifest.get(android + "versionCode")
        version_name = manifest.get(android + "versionName")
    elif args.aapt:
        application_id, version_code, version_name = parse_badging(
            run([str(args.aapt), "dump", "badging", str(args.apk)])
        )
    else:
        parser.error("provide --aapt or --apkanalyzer")
    signer_certs = parse_signer_certs(
        run([str(args.apksigner), "verify", "--verbose", "--print-certs", str(args.apk)])
    )

    report, violations = build_report(
        args.apk,
        contract=contract,
        application_id=application_id,
        version_code=version_code,
        version_name=version_name,
        signer_certs=signer_certs,
        source_sha=args.source_sha,
        expected_source_sha=expected_source_sha,
    )
    if violations:
        for violation in violations:
            print(f"ACCEPTANCE_APK_CONTRACT_VIOLATION: {violation}")
        print("ACCEPTANCE_APK_CONTRACT=FAIL")
        raise SystemExit(1)

    report["build_variant"] = args.variant
    report["closure_state"] = "BUILD_PASS / DEVICE_QA_PENDING"
    args.output_dir.mkdir(parents=True, exist_ok=True)
    apk_name = f"YuJian_V32_arm64_{args.variant}_{args.source_sha[:12]}.apk"
    staged_apk = args.output_dir / apk_name
    shutil.copyfile(args.apk, staged_apk)
    report["apk_file"] = apk_name
    report["apk_size_bytes"] = staged_apk.stat().st_size
    report["apk_sha256"] = file_sha256(staged_apk)

    metadata_path = args.output_dir / "apk-provenance.json"
    metadata_path.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    metadata_sha256 = hashlib.sha256(metadata_path.read_bytes()).hexdigest()
    (args.output_dir / "SHA256SUMS").write_text(
        f"{report['apk_sha256']}  {apk_name}\n{metadata_sha256}  apk-provenance.json\n",
        encoding="utf-8",
    )
    print("ACCEPTANCE_APK_CONTRACT=PASS")
    print(json.dumps(report, sort_keys=True))


if __name__ == "__main__":
    main()
