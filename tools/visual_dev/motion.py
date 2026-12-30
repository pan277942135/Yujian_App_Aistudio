"""Extract a bounded window from a real clip, retaining source frame timestamps."""

import argparse
import csv
import json
import math
import os
import subprocess
from pathlib import Path

from device import digest, require
from visual import write


def analyze(track, rows, threshold):
    """Measured and frozen coordinates in the same normalized local frame."""
    require(math.isfinite(threshold) and threshold > 0, "positive tolerance required")
    with track.open(newline="") as file:
        samples = list(csv.DictReader(file))
    require(len({(r.get("clip"), r.get("card")) for r in samples}) == 1, "mixed tracks")
    indexed = {int(r["frame"]): r for r in samples}
    require(len(samples) == len(indexed), "duplicate observation")
    origin = previous = None
    direction = 0
    turns, missing = [], []
    first = None
    for row in rows:
        i = row["frame"]
        r = indexed[i]
        require(abs(float(r["pts_ms"]) - 1000 * float(row["pts_seconds"])) <= 1, "PTS mismatch")
        if r.get("flags") in ("OCCLUDED", "UNRESOLVED") or any(
            not r[k] for k in ("u", "v", "u_ref", "v_ref")
        ):
            missing.append(i)
            row.update(missing=r.get("flags") or "UNRESOLVED")
            previous, direction = None, 0
            continue
        u, v, a, b = (float(r[k]) for k in ("u", "v", "u_ref", "v_ref"))
        require(all(map(math.isfinite, (u, v, a, b))), "invalid observation")
        position = (u, v)
        if i == rows[0]["frame"]:
            origin = position
        row["error"] = math.dist(position, (a, b))
        if first is None and row["error"] > threshold:
            first = i
        if previous is not None and abs(u - previous) > threshold / 10:
            sign = 1 if u > previous else -1
            if direction and direction != sign:
                turns.append(i)
            direction = sign
        previous = u
        if origin is not None:
            row["return_distance"] = math.dist(position, origin)
    return dict(
        first_divergence=first if not missing or first is not None and first < missing[0] else None,
        first_observed_divergence=first,
        missing_frames=missing,
        reversals_u=turns,
        threshold=threshold,
        final_drift=rows[-1].get("return_distance"),
        track_sha256=digest(track),
    )


def extract(clip, out, first, last, track=None, threshold=0.04):
    require(0 <= first <= last and last - first < 240, "choose up to 240 consecutive frames")
    out = out.resolve()
    require(not any((p / ".git").exists() for p in [out, *out.parents]), "use private output")
    info = json.loads(
        subprocess.check_output(
            [
                "ffprobe",
                "-v",
                "error",
                "-select_streams",
                "v:0",
                "-show_frames",
                "-show_entries",
                "frame=best_effort_timestamp_time",
                "-of",
                "json",
                str(clip.resolve()),
            ]
        )
    )
    require(last < len(info["frames"]), "window exceeds clip")
    out.mkdir(mode=0o700, parents=True)
    subprocess.run(
        [
            "ffmpeg",
            "-v",
            "error",
            "-nostdin",
            "-i",
            str(clip.resolve()),
            "-map",
            "0:v:0",
            "-vf",
            f"select='between(n,{first},{last})'",
            "-vsync",
            "0",
            "-enc_time_base",
            "1:1000000",
            "-start_number",
            str(first),
            "-frames:v",
            str(last - first + 1),
            str(out / "%06d.png"),
        ],
        check=True,
    )
    rows = []
    for i in range(first, last + 1):
        file = out / f"{i:06d}.png"
        rows.append(
            dict(
                frame=i,
                pts_seconds=info["frames"][i]["best_effort_timestamp_time"],
                file=file.name,
                sha256=digest(file),
            )
        )
    info = analyze(track, rows, threshold) if track else dict(first_divergence=None)
    write(
        out / "keyframes.json",
        dict(clip_sha256=digest(clip), frames=rows, review="PENDING", **info),
    )


if __name__ == "__main__":
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument("clip", type=Path)
    parser.add_argument("out", type=Path)
    parser.add_argument("first", type=int)
    parser.add_argument("last", type=int)
    args = parser.parse_args()
    extract(args.clip, args.out, args.first, args.last)
