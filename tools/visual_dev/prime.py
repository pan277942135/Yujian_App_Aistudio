"""Build a pinned ordinary/probe pair, outside the timed loop, under the same lease."""

import fcntl
import os
import shutil
import subprocess
import time
from pathlib import Path

from device import adapter_for, digest
from imaging import require
from visual import write

import build


def prime(cfg, config, root):
    adapter = adapter_for(cfg)
    require(adapter is not None, "choose an instrumented adapter")
    adapter.validate(cfg)
    require(
        subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip() == cfg["source"],
        "source changed",
    )
    require(
        not subprocess.check_output(["git", "status", "--porcelain"]), "use a clean source checkout"
    )
    target = root / ("packages-" + cfg["scene"])
    with (root / "lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        target.mkdir()
        start = time.monotonic_ns()
        cfg["reference"] = str((config.parent / cfg["reference"]).resolve())
        for name, cwd in [("ordinary", Path.cwd()), ("probe", adapter.verify_source(cfg))]:
            folder = target / name
            folder.mkdir()
            os.environ["PILOT_OUT"] = str(folder)
            apk = build.build(cwd, cfg, folder, require_change=False)
            build.verify(apk, cfg)
            dest = folder / "app-debug.apk"
            shutil.copyfile(apk, dest)
            cfg[name] = dict(path=str(dest), sha256=digest(dest))
        write(target / "setup.json", dict(build_ms=(time.monotonic_ns() - start) / 1e6))
        write(target / "scene.json", cfg)
        print(target / "scene.json")
