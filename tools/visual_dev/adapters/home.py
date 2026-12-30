"""R3 adapter. Keep the production photo receipt, C0 and AGSL in the same draw."""

import math
import re
import secrets
import time
from contextlib import contextmanager
from pathlib import Path

from imaging import require
from stage_home import SOURCE, fingerprints
from visual import mark, read, write


def validate(cfg):
    item = cfg["target"]
    require(cfg["state"] == "home_center_zero" and item["angle"] == 0, "rest only")
    require(cfg["path"] == "AGSL" and item["component"] == "home_glass", "unsupported path")
    for key, size in [("record", 12), ("plan", 64), ("stored", 64)]:
        require(re.fullmatch("[a-f0-9]{%d}" % size, item[key]), "invalid " + key)
    require(
        re.fullmatch(r"files/guest_catches/[A-Za-z0-9_.-]+", item["file"]), "guest fixture only"
    )
    x, y, r, b = cfg["registration"]["screen_box"]
    require(
        item["w"] == r - x and item["h"] == b - y and 0 < item["panel"] < b - y, "card geometry"
    )


def verify_source(cfg):
    export = Path(cfg["export"]).resolve()
    info = read(export / "visual-stage.json")
    require(
        info["debug_only"]
        and info["source"] == cfg["source"]
        and fingerprints(export) == info["files"],
        "foreign or modified diagnostic source",
    )
    return export


@contextmanager
def edit(cfg, value, out):
    export = verify_source(cfg)
    path = export / SOURCE
    original = path.read_text()
    key = "val factor = pilot?.scale ?: 1.00f"
    require(original.count(key) == 1 and value != 1, "no Kotlin edit")
    changed = original.replace(key, key.replace("1.00", str(value)))
    path.write_text(changed)
    try:
        mark("changed")
        write(out / "edit.json", dict(file=str(SOURCE), old=1, new=value, source=cfg["source"]))
        yield export
    finally:
        require(path.read_text() == changed, "concurrent source change; preserve export")
        path.write_text(original)


def values(scale):
    require(
        type(scale) in (int, float) and math.isfinite(scale) and 0.75 <= scale <= 1.25,
        "unsafe scale",
    )
    return float(scale)


def clear(device):
    device.shell(f"run-as {device.package} rm -f files/yj-visual.tmp files/yj-visual.in")


def frame_done(stats, ns):
    # R1 synclive.py: DrawStart <= draw receipt <= SyncQueued, with CPU/GPU completion.
    frames = [line.split(",") for line in stats.splitlines() if re.match(r"^\d+,", line)]
    return [
        f
        for f in frames
        if len(f) > 20
        and 0 < int(f[8]) <= ns <= int(f[13])
        and ns < int(f[17]) < 2**62
        and ns < int(f[20]) < 2**62
    ]


def verify_row(row, target, key, gain):
    require(
        row["id"] == key and row["component"] == target["component"] and row["path"] == "AGSL",
        "wrong render receipt",
    )
    for k in ["page", "record", "plan", "w", "h"]:
        require(row[k] == str(target[k]), "wrong " + k)
    require(
        row["hash"] == target["stored"]
        and float(row["angle"]) == 0
        and abs(float(row["panel"]) - target["panel"]) < 0.001,
        "wrong sample or geometry",
    )
    require(
        abs(float(row["scale"]) - gain) < 1e-5
        and abs(float(row["power"]) - 0.86 * gain) < 1e-4
        and row["layers"] == "3"
        and row["text"] == "true"
        and row["group"] == "NONE",
        "wrong value or layers",
    )


def wait_draw(device, cfg, pid, out, gain, diagnostic, use_default):
    target = cfg["target"]
    key = secrets.token_hex(12)
    if diagnostic:
        packet = f"{pid} 1 {key} {'default' if use_default else values(gain)}"
        (out / "snapshot").write_text(packet + "\n")
        device.shell(
            f"run-as {device.package} sh -c 'echo {packet} >files/yj-visual.tmp && "
            "mv files/yj-visual.tmp files/yj-visual.in'"
        )
        mark("sent")
    else:
        photo = device.shell(f"run-as {device.package} sha256sum {target['file']}")
        require(photo.split()[0] == target["stored"], "wrong stored photo")
    deadline = time.monotonic() + 35
    while True:
        log = device.log(pid, ["VisualHome:I", "KF00AquaGlass:I", "YujianR4Event:I", "HomeFocus:I"])
        (out / "draw.log").write_text(log)
        if diagnostic:
            line = next(
                (
                    s
                    for s in reversed(log.splitlines())
                    if "VisualHome" in s and "id=" + key + " " in s
                ),
                None,
            )
            if line:
                row = dict(re.findall(r"(\w+)=([^\s]+)", line))
                verify_row(row, target, key, gain)
                break
        else:
            plan = target["plan"][:12]
            checks = [
                f"entry page={target['page']} record={target['record']}",
                f"photo_plan_draw record={target['record']} planHash={plan} ",
                f"PHOTO_HOME_DRAW page={target['page']} ",
                "material_c0_ready plan=" + plan,
                f"bind=true c0=true geometry={target['w']}x{target['h']}@{target['panel']}",
                "material_draw=AGSL panel=true",
            ]
            if all(t in log for t in checks):
                mark("drawn")
                return dict(ordinary=True, proof=checks)
        if time.monotonic() > deadline:
            raise TimeoutError("missing photo or AGSL draw receipt")
        time.sleep(0.055)
    mark("drawn")
    end = time.monotonic() + 4
    while True:
        stats = device.shell("dumpsys gfxinfo " + device.package + " framestats")
        done = frame_done(stats, int(row["ns"]))
        if done:
            write(out / "completed.json", done)
            mark("frame_committed")
            return row
        if time.monotonic() > end:
            (out / "miss.log").write_text(stats)
            raise TimeoutError("frame not submitted")
