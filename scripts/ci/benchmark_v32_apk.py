#!/usr/bin/env python3
"""Prepare isolated benchmark snapshots and measure APK ZIP entries without modifying production."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import zipfile

BASE = "9d8ce133a7263a5990f241d42f406dd16019070d"
HOME_BASE = "20b7d66544d42c6592f771957dd20bb075e7f213"
HOME_UPDATE = "ea1ef6571ee82bb59e1086a0abe232a172924430"
DUPLICATES = (
    "app/src/main/assets/class_map.json.txt",
    "app/src/main/assets/detector_metadata.json.txt",
    "app/src/main/assets/fish_classifier_v0_2.metadata.json.txt",
    "app/src/main/assets/high_fidelity/high_fidelity_master_reference.png",
    "app/src/main/assets/metrics.json.txt",
    "app/src/main/assets/model.json.txt",
    "app/src/main/assets/publish_manifest.json.txt",
    "app/src/main/assets/recognition_pipeline_v1.json.txt",
)


def git(*args, **kwargs):
    return subprocess.check_output(["git", *args], **kwargs)


def prepare(stage):
    candidate = git("rev-parse", "HEAD", text=True).strip()
    if stage in ("B0", "B1"):
        git("checkout", "--detach", BASE)
        patch = git("diff", "--binary", HOME_BASE, HOME_UPDATE)
        subprocess.run(["git", "apply", "--index"], input=patch, check=True)
    elif stage == "B2":
        git("restore", "--source", BASE, "--staged", "--worktree", "--", *DUPLICATES)
    if stage in ("B0", "B1", "B2"):
        env = os.environ.copy()
        env.update(GIT_AUTHOR_NAME="APK benchmark", GIT_AUTHOR_EMAIL="benchmark@example.invalid",
                   GIT_COMMITTER_NAME="APK benchmark", GIT_COMMITTER_EMAIL="benchmark@example.invalid",
                   GIT_AUTHOR_DATE="2026-12-21T00:00:00Z", GIT_COMMITTER_DATE="2026-12-21T00:00:00Z")
        subprocess.run(["git", "commit", "-m", f"Benchmark-only snapshot {stage if stage == 'B2' else 'B0-B1'}"], env=env, check=True)
    return {"candidate_sha": candidate, "source_sha": git("rev-parse", "HEAD", text=True).strip(),
            "source_tree": git("rev-parse", "HEAD^{tree}", text=True).strip(),
            "snapshot": "isolated_reconstructed" if stage in ("B0", "B1", "B2") else "exact_candidate"}


def category(name):
    lower = name.lower()
    if lower.startswith("lib/") and lower.endswith(".so"):
        return "native"
    if lower.startswith("assets/") and (lower.endswith((".onnx", ".tflite", ".task")) or "detector_metadata.json" in lower):
        return "models"
    if lower.endswith((".ttf", ".otf", ".woff", ".woff2")):
        return "fonts"
    if lower.endswith((".png", ".jpg", ".jpeg", ".webp", ".gif", ".avif")):
        return "images"
    if lower.startswith("assets/"):
        return "other_assets"
    return "other"


def measure(stage, apk, provenance):
    totals = {k: {"raw_bytes": 0, "compressed_bytes": 0} for k in
              ("native", "models", "images", "fonts", "other_assets", "other")}
    abi = {}
    with zipfile.ZipFile(apk) as archive:
        if "AndroidManifest.xml" not in archive.namelist() or "resources.arsc" not in archive.namelist():
            raise SystemExit("Invalid APK: manifest or resource table missing")
        for entry in archive.infolist():
            if entry.is_dir():
                continue
            key = category(entry.filename)
            totals[key]["raw_bytes"] += entry.file_size
            totals[key]["compressed_bytes"] += entry.compress_size
            if key == "native":
                architecture = entry.filename.split("/")[1]
                abi[architecture] = abi.get(architecture, 0) + entry.file_size
    digest = hashlib.sha256()
    with open(apk, "rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return {"stage": stage, **provenance, "variant": "release" if stage == "B4" else "debug",
            "abi_bytes": abi, "apk_bytes": Path(apk).stat().st_size,
            "apk_sha256": digest.hexdigest(), "categories": totals}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("stage", choices=["B0", "B1", "B2", "B3", "B4", "summary"])
    parser.add_argument("--prepare", action="store_true")
    parser.add_argument("--apk")
    parser.add_argument("--provenance")
    parser.add_argument("--output", required=True)
    parser.add_argument("--results")
    args = parser.parse_args()
    if args.stage == "summary":
        records = [json.loads(p.read_text()) for p in Path(args.results).rglob("B[0-4].json")]
        records.sort(key=lambda r: r["stage"])
        if [r["stage"] for r in records] != ["B0", "B1", "B2", "B3", "B4"]:
            raise SystemExit("All five measured stages are required")
        if len({r["candidate_sha"] for r in records}) != 1:
            raise SystemExit("Candidate SHA mismatch")
        if records[0]["source_sha"] != records[1]["source_sha"]:
            raise SystemExit("B0/B1 source mismatch")
        for i, r in enumerate(records):
            r["saved_vs_previous_debug_bytes"] = (
                records[i-1]["apk_bytes"] - r["apk_bytes"] if 0 < i < 4 else None)
        result = {"measurements": records, "note": "B4 release is reported separately; reconstructed snapshots are benchmark-only."}
    elif args.prepare:
        result = prepare(args.stage)
    else:
        result = measure(args.stage, args.apk, json.loads(Path(args.provenance).read_text()))
    out = Path(args.output)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(result, indent=2, sort_keys=True) + "\n")
    print(out.read_text())


if __name__ == "__main__":
    main()
