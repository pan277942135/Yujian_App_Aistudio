"""Build only the frozen local achievement assets. No discovery or network."""
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

PIN = "d95634a8736b7c73bc8a781760f6b5fc3d7a2f09d02cbd1280d99d5b6ddb0545"


def generate(src: Path, output: Path, high: bool):
    kit = src / "AC_V1.zip"
    if hashlib.sha256(kit.read_bytes()).hexdigest() != PIN:
        raise ValueError("Untrusted achievement catalog")
    output.parent.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as work:
        tmp = Path(work)
        with zipfile.ZipFile(kit) as z:
            for name in z.namelist():
                if name == "check.py" or name.startswith(("spec/", "fixtures/")):
                    z.extract(name, tmp)
        # Pinned upstream verifier checks all parts, the assembled archive, PNG
        # structure, CRC, file digests, file counts and the frozen mapping.
        subprocess.run([sys.executable, "-I", tmp / "check.py", src, tmp / "art"], check=True)
        root = tmp / "assets/achievements/r22"
        root.mkdir(parents=True)
        for size in (["96", "512"] if high else ["96"]):
            folder = "mark" + size
            (tmp / "art" / folder).rename(root / folder)
        manifest = json.loads((tmp / "spec/badge_asset_manifest.json").read_text(encoding="utf8"))
        manifest["sizes"] = [96, 512] if high else [96]
        for item in manifest["assets"].values():
            if not high:
                del item["files"]["512"]
        (root / "catalog.json").write_text(
            json.dumps(manifest, ensure_ascii=False, separators=(",", ":")), encoding="utf8")
        if output.exists():
            shutil.rmtree(output)
        (tmp / "assets").rename(output)


if __name__ == "__main__":
    if sys.argv[3] not in ("debug", "release"):
        raise ValueError("Invalid variant")
    generate(Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3] == "debug")
