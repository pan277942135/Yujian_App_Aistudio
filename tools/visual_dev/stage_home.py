"""Export tracked HEAD and instrument the real R3 components outside the checkout."""

import argparse
import hashlib
import json
import os
import subprocess
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
PKG = Path("com/yujian/ai/ui/home/aquaglass")
SOURCE = Path("app/src/main/java") / PKG / "AquaGlassUnifiedMaterial.kt"
HERO = SOURCE.with_name("AquaGlassHeroCard.kt")
HELPER = Path("app/src/debug/java") / PKG / "HomeProbe.kt"


def inject(target):
    for rel in (SOURCE, HERO, HELPER):
        if not (target / rel).resolve().is_relative_to(target):
            raise ValueError("unsafe export")
    for rel, key in [(SOURCE, "program.setR3Light(light)"), (HERO, "AquaGlassUnifiedMaterial(")]:
        if (target / rel).read_text().count(key) != 1:
            raise ValueError("review changed production symbol " + key)
    patch = HERE / "adapters/home.patch.in"
    for opts in (["--check"], []):
        subprocess.run(["git", "apply", "--no-index", *opts, str(patch)], cwd=target, check=True)
    helper = target / HELPER
    helper.parent.mkdir(parents=True, exist_ok=True)
    with helper.open("x") as out:
        out.write((HERE / "HomeProbe.kt.in").read_text())


def fingerprints(target):
    return {
        str(p): hashlib.sha256((target / p).read_bytes()).hexdigest()
        for p in (SOURCE, HERO, HELPER)
    }


def stage(target):
    target = target.resolve()
    if target.exists() or any((p / ".git").exists() for p in target.parents):
        raise ValueError("use a new directory outside Git")
    sha = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    target.mkdir(mode=0o700, parents=True)
    with tempfile.TemporaryFile() as archive:
        subprocess.run(["git", "archive", sha], stdout=archive, check=True)
        archive.seek(0)
        subprocess.run(["tar", "-xf", "-", "-C", target], stdin=archive, check=True)
    signing = Path("debug.keystore").resolve()
    if signing.is_file():
        (target / "debug.keystore").symlink_to(signing)
    inject(target)
    record = dict(source=sha, debug_only=True, files=fingerprints(target))
    (target / "visual-stage.json").write_text(json.dumps(record, indent=2))
    print(json.dumps(record))


if __name__ == "__main__":
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument("export", type=Path)
    stage(parser.parse_args().export)
