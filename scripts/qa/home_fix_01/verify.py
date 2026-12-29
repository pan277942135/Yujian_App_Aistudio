"""Run with the frozen HOME_FIX_01 kit outside the checkout. No adb or network access."""
import argparse
import csv
import hashlib
import json
import subprocess
import sys
import tempfile
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("kit", type=Path)
parser.add_argument("--trace", type=Path)
args = parser.parse_args()
kit = args.kit.resolve()
for row in (kit / "SHA256SUMS").read_text().splitlines():
    digest, name = row.split(maxsplit=1)
    path = (kit / name.lstrip("*")).resolve()
    if not path.is_relative_to(kit) or hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError(name)

with tempfile.TemporaryDirectory() as temp:
    work = Path(temp)
    def run(name, *params, accept=True):
        proc = subprocess.run([sys.executable, kit / "tools" / name, *params], capture_output=True)
        if (proc.returncode == 0) != accept:
            raise ValueError(name, proc.stderr.decode())
    run("glass.py", work / "pair")
    pair = json.loads((work / "pair/metrics.json").read_text())
    if pair["old-D"]["centre_raw"]["mean_Y"] <= pair["R3"]["centre_raw"]["mean_Y"]:
        raise ValueError("calibration")
    ref = kit / "frozen/r3/01_Frozen/01_Home_R3_Rest.png"
    geo = json.loads((kit / "forms/geometry.example.json").read_text())
    geo.update(stable=True, validated_srgb=True)
    for i, (image, change) in enumerate([
        (ref, {"panel_y": -1}), (ref, {"validated_srgb": False}),
        (ref, {"stable": False}), (kit / "history/thumbs/D.jpg", {"ltrb": [87,432,634,1179], "panel_y": 1068}),
    ]):
        (work / "geom").write_text(json.dumps(geo | change))
        run("glass.py", work / str(i), "--image", image, "--geometry", work / "geom", accept=False)
    with (work / "pts").open("w") as file:
        file.write((kit / "forms/landmarks.csv").read_text().strip() + "\n")
        writer = csv.writer(file)
        for i in range(2):
            writer.writerow(["test", "test", i, 12, 0, 0, 30, 0, 0, 30, "", "", "MISSING", ""])
    run("track.py", work / "pts", work / "bad", accept=False)
    print("Calibration and negative checks OK")
if args.trace:
    subprocess.run([sys.executable, kit / "frozen/hg22/tools/check.py", "--trace", args.trace], check=True)
