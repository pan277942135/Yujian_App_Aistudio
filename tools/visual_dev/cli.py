"""High-level commands share visual.run with V1 command adapters."""

import argparse
import fcntl
import sys
from pathlib import Path

import device
from imaging import compare, render, require
from session import check_host, check_lease
from visual import read, run, valid, write

MODES = ["baseline", "trial", "warmup", "hot", "code", "reset", "confirm"]


def add_commands(sub):
    for op in [*MODES, "doctor", "prime", "prepare", "exit"]:
        p = sub.add_parser(op)
        p.add_argument("config", type=Path)
        if op in MODES:
            p.add_argument("id")
            p.add_argument("--scale", type=float)
    sub.add_parser("stage").add_argument("export", type=Path)
    p = sub.add_parser("compare")
    for k in ("config", "before", "current", "out"):
        p.add_argument(k, type=Path)
    p = sub.add_parser("frames")
    for k in ("clip", "out"):
        p.add_argument(k, type=Path)
    for k in ("first", "last"):
        p.add_argument(k, type=int)
    p.add_argument("--track", type=Path)
    p.add_argument("--threshold", type=float, default=0.04)


def private(path):
    require(
        not any((p / ".git").exists() for p in [path.resolve(), *path.resolve().parents]),
        "store outside Git",
    )


def dispatch(a, root):
    if a.op == "stage":
        from stage_home import stage

        stage(a.export)
        return
    if a.op == "frames":
        from motion import extract

        extract(a.clip, a.out, a.first, a.last, a.track, a.threshold)
        return
    cfg = read(a.config)
    require(valid.fullmatch(cfg["scene"]), "invalid scene")
    if a.op == "compare":
        private(a.out)
        a.out.mkdir(parents=True, mode=0o700)
        for src, name in [
            (a.config.parent / cfg["reference"], "reference"),
            (a.before, "before"),
            (a.current, "current"),
        ]:
            render(src, a.out / (name + ".png"), cfg, name == "reference")
        write(a.out / "metrics.json", compare(a.out, cfg, a.out / "before.png"))
        return
    if a.op in MODES:
        cmd = [sys.executable, str(Path(__file__).with_name("device.py")), str(a.config)]
        if a.scale is not None:
            cmd.extend(["--scale", str(a.scale)])
        return run(argparse.Namespace(command=cmd, mode=a.op, scene=cfg["scene"], id=a.id))
    phone = device.Device(cfg)
    identity = check_host(phone)
    if a.op == "doctor":
        print(
            dict(
                serial=phone.serial,
                boot=identity,
                lease=(root / "lease.json").exists(),
                foreground=phone.shell("dumpsys window | grep 'mCurrentFocus='"),
                app_pid=phone.shell("pidof " + phone.package + " || true"),
            )
        )
        return
    lease = check_lease(root, phone, identity)
    adapter = device.adapter_for(cfg)
    if a.op == "prime":
        from prime import prime

        return prime(cfg, a.config, root)
    if a.op == "prepare":
        if adapter:
            adapter.validate(cfg)
            adapter.verify_source(cfg)
            for name in ("probe", "ordinary"):
                device.build.verify(device.checked_apk(cfg, name), cfg)
        ref = a.config.parent / cfg["reference"]
        f = root / ("prepared-" + cfg["scene"] + ".json")
        data = dict(
            identity=identity, cohort=device.fingerprint([identity, cfg, device.digest(ref)])
        )
        if f.exists():
            require(read(f) == data, "changed scene; use a new scene ID")
        else:
            write(f, data)
        print("prepared", cfg["scene"])
        return
    with (root / "lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        for p in (root / "sessions").glob("*.json"):
            state = read(p)
            require(
                not state.get("diagnostic") and not state.get("pending"),
                "confirm ordinary entry before exit: " + p.stem,
            )
        if adapter:
            adapter.clear(phone)
        (root / ("stop-" + lease["token"])).touch()
