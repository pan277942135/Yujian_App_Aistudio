"""Single capture pipeline for the CLI and the legacy run protocol."""

import argparse
import fcntl
import os
import re
import shutil
import struct
import subprocess
from hashlib import sha256
from pathlib import Path

from imaging import compare, mean, pixels, render, require
from PIL import Image, ImageChops
from session import check_lease, fingerprint
from visual import mark, read, valid, write

import build


def digest(path):
    with path.open("rb") as stream:
        h = sha256()
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(chunk)
        return h.hexdigest()


def command(argv, timeout=20, **kwargs):
    require(
        isinstance(argv, list) and argv and all(isinstance(x, str) for x in argv),
        "expected a non-empty argument list",
    )
    return subprocess.run(argv, check=True, timeout=timeout, **kwargs)


def raw_screen(data):
    # Android screencap without -p. Accept only an exact sRGB RGBA_8888 buffer.
    require(len(data) >= 16, "short frame")
    w, h, fmt, space = struct.unpack_from("<4I", data)
    require(
        0 < w <= 8192 and 0 < h <= 8192 and (fmt, space) == (1, 1) and len(data) == 16 + 4 * w * h,
        f"unsupported raw frame {w}x{h} {fmt}/{space}",
    )
    return Image.frombytes("RGBA", (w, h), data[16:])


class Device:
    def __init__(self, cfg):
        self.fast_capture = cfg.get("adapter") is not None and cfg.get("raw_hot", True)
        self.serial = cfg["serial"]
        self.package = cfg["package"]
        require(re.fullmatch(r"emulator-[0-9]+", self.serial), "select an existing local AVD")
        require(
            re.fullmatch(r"[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+", self.package),
            "invalid package",
        )
        self.base = ["adb", "-s", self.serial]

    def shell(self, cmd):
        return command(self.base + ["shell", cmd], stdout=subprocess.PIPE).stdout.decode().strip()

    def identity(self):
        values = self.shell(
            "cat /proc/sys/kernel/random/boot_id; getprop sys.boot_completed; "
            "getprop ro.build.version.sdk; settings get system font_scale; "
            "wm size; wm density; cmd uimode night; settings get secure navigation_mode; "
            "settings get system system_locales"
        ).splitlines()
        require(
            len(values) >= 8 and values[1] == "1" and re.fullmatch("[0-9a-f-]{36}", values[0]),
            "AVD unavailable",
        )
        return values

    def foreground(self):
        raw = self.shell("dumpsys window | grep 'mCurrentFocus='; pidof " + self.package)
        pid = raw.splitlines()[-1]
        require(" " + self.package + "/" in raw and pid.isdigit(), "wrong foreground or process")
        return pid

    def log(self, pid, tags):
        return command(
            self.base + ["logcat", "-d", "--pid=" + pid, "-s", *tags, "*:S"], stdout=subprocess.PIPE
        ).stdout.decode(errors="replace")

    def snap(self, path):
        if os.environ["PILOT_MODE"] in ("hot", "warmup") and self.fast_capture:
            data = command(self.base + ["exec-out", "screencap"], stdout=subprocess.PIPE).stdout
            raw_screen(data).save(path, compress_level=1)
            return
        data = command(self.base + ["exec-out", "screencap", "-p"], stdout=subprocess.PIPE).stdout
        path.write_bytes(data)
        with Image.open(path) as image:
            require(image.format == "PNG", "screencap must be PNG")
            image.verify()

    def install(self, apk, cfg, out):
        build.verify(apk, cfg)
        tag = digest(apk)
        result = command(
            self.base + ["install", "-r", str(apk)], timeout=180, stdout=subprocess.PIPE
        )
        require(b"Success" in result.stdout, "install failed")
        mark("installed")
        write(out / "package.json", dict(sha256=tag, size=apk.stat().st_size, serial=self.serial))
        return tag

    def launch(self, cfg, out, diagnostic):
        activity = cfg["activity"]
        require(re.fullmatch(r"[A-Za-z0-9_.]+", activity), "invalid activity")
        extra = " --ez visual_dev true" if diagnostic else ""
        log = self.shell(
            "am start -S -W -a android.intent.action.MAIN "
            "-c android.intent.category.LAUNCHER -n " + self.package + "/" + activity + extra
        )
        (out / "launcher.log").write_text(log)
        require("Status: ok" in log, "launcher failed")
        mark("restored")


def adapter_for(cfg):
    if cfg.get("adapter") == "home_glass":
        from adapters import home

        return home
    require(cfg.get("adapter", "screen") == "screen", "unknown adapter")
    return None


def checked_apk(cfg, name):
    item = cfg[name]
    path = Path(item["path"]).resolve()
    require(path.suffix == ".apk" and digest(path) == item["sha256"], "wrong " + name)
    return path


def last_frame(root, state):
    source = root / state["before"] / "current.png"
    last = root / state["last"] / "current.png"
    require(
        digest(source) == state["before_hash"] and digest(last) == state["last_hash"],
        "evidence changed",
    )
    return source, last


def generic_restore(device, cfg, out):
    if cfg["restore"] == "launcher":
        device.launch(cfg, out, False)
    else:
        command(cfg["restore"], timeout=120)
        entry = read(out / "entry.json")
        require(
            entry["ordinary"] is True
            and entry["sample"] == cfg["sample"]
            and entry["state"] == cfg["state"]
            and entry["evidence"],
            "route not confirmed",
        )
        mark("restored")


def tracked(cfg, mode, out):
    """V1.0 trusted edit command for pages without a parameter bridge."""

    def diff():
        return subprocess.check_output(["git", "diff", "--binary", "HEAD"])

    before = diff()
    if mode == "code":
        command(cfg["edit"], timeout=90)
        require(before != diff(), "no tracked source change")
        mark("changed")
    else:
        require(not before, "confirm requires clean ordinary candidate")
    require(
        not subprocess.check_output(["git", "ls-files", "--others", "--exclude-standard"]),
        "record untracked build inputs first",
    )
    patch = diff()
    (out / "candidate.patch").write_bytes(patch)
    apk = build.build(Path.cwd(), cfg, out, require_change=False)
    require(
        diff() == patch
        and not subprocess.check_output(["git", "ls-files", "--others", "--exclude-standard"]),
        "build inputs changed",
    )
    return apk


def capture(config, scale=None):
    cfg = read(config)
    scene, mode = os.environ["PILOT_SCENE"], os.environ["PILOT_MODE"]
    out = Path(os.environ["PILOT_OUT"])
    require(valid.fullmatch(scene) and scene == cfg["scene"], "wrong scene")
    require(
        mode in ("baseline", "trial", "hot", "warmup", "reset", "code", "confirm"),
        "unsupported mode",
    )
    require(
        all(cfg[k] for k in ("sample", "state", "profile", "reference", "source", "path")),
        "metadata",
    )
    require(re.fullmatch("[0-9a-f]{40}", cfg["source"]), "expected exact revision")
    device = Device(cfg)
    locks = Path.home() / ".local/state/yujian-visual-locks"
    locks.mkdir(parents=True, exist_ok=True, mode=0o700)
    with (locks / device.serial).open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        collect(cfg, device, mode, out, config, scale)


def collect(cfg, device, mode, out, config, scale):
    root, scene = out.parent, cfg["scene"]
    adapter = adapter_for(cfg)
    identity = device.identity()
    if adapter or cfg.get("lease"):
        check_lease(root, device, identity)
    require(
        subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip() == cfg["source"],
        "source changed",
    )
    if adapter:
        adapter.validate(cfg)
    reference = (config.parent / cfg["reference"]).resolve()
    cohort = fingerprint([identity, cfg, digest(reference)])
    if adapter:
        require(
            read(root / ("prepared-" + scene + ".json"))["cohort"] == cohort, "prepare this scene"
        )
    session = root / "sessions" / (scene + ".json")
    session.parent.mkdir(exist_ok=True)
    baseline = mode == "baseline"
    hot = mode in ("hot", "warmup", "reset")
    require(
        (scale is not None) == (mode in ("hot", "warmup") or (mode == "code" and bool(adapter))),
        "scale required only for a parameter change",
    )
    if baseline:
        require(not session.exists(), "preserve baseline; use a new scene")
        state = dict(cohort=cohort, before=out.name, identity=identity, scale=1.0)
    else:
        state = read(session)
        require(state["cohort"] == cohort, "boot, sample or geometry changed")
        before, last = last_frame(root, state)
    if hot and mode != "reset":
        previous = root / state["last"] / "result.json"
        if previous.exists():
            require(read(previous)["status"] in ("OK", "OFFLINE"), "missing display; restore trial")
    if mode not in ("reset", "trial", "confirm"):
        require(not state.get("pending"), "inspect failure and restore trial first")
    diagnostic = bool(adapter) and mode not in ("baseline", "confirm")
    value = adapter.values(scale) if scale is not None and adapter else 1.0
    old = state["scale"]
    apk = state.get("apk")
    if hot:
        require(
            adapter and state.get("diagnostic") and state["pid"] == device.foreground(),
            "take a default diagnostic trial first",
        )
        require(mode == "reset" or value != old, "unchanged value")
    if adapter and mode == "code":
        require(old == 1 and value != old, "reset to baseline before source change")
    if not baseline:
        state["pending"] = out.name
        write(session, state)
    if adapter and not hot:
        if mode == "trial":
            adapter.verify_source(cfg)
            file = checked_apk(cfg, "probe")
        elif mode == "code":
            with adapter.edit(cfg, value, out) as cwd:
                file = build.build(cwd, cfg, out)
        else:
            file = checked_apk(cfg, "ordinary")
        apk = device.install(file, cfg, out)
        adapter.clear(device)
        device.launch(cfg, out, diagnostic)
    elif not adapter and mode in ("code", "confirm"):
        apk = device.install(tracked(cfg, mode, out), cfg, out)
        generic_restore(device, cfg, out)
    pid = device.foreground()
    frame = "foreground screenshot"
    if adapter:
        frame = adapter.wait_draw(device, cfg, pid, out, value, diagnostic, mode == "code")
    if baseline:
        shutil.copyfile(reference, out / "original-reference.png")
        render(reference, out / "reference.png", cfg, True)
    else:
        r = root / state["before"] / "reference.png"
        require(digest(r) == state["ref_hash"], "registered reference changed")
        shutil.copyfile(r, out / "reference.png")
        shutil.copyfile(before, out / "before.png")
    changed = diagnostic and value != old and mode != "trial"
    for attempt in range(4 if adapter else 1):
        device.snap(out / "raw.png")
        mark("captured")
        render(out / "raw.png", out / "current.png", cfg)
        if baseline:
            last = out / "current.png"
            shutil.copyfile(last, out / "before.png")
        try:
            metrics = compare(out, cfg, last, changed, 1 if value > old else -1)
            if (adapter and value == 1) or mode == "trial":
                with Image.open(out / "before.png") as a, Image.open(out / "current.png") as b:
                    drift = mean(pixels(ImageChops.difference(a, b), cfg["roi"]))
                    require(drift <= cfg["default_max_mae"], "default diagnostic mismatch")
                    metrics["默认值偏差"] = round(drift, 5)
            metrics["重采次数"] = attempt
            break
        except ValueError as err:
            # Draw completion can precede SurfaceFlinger or the end of the entrance animation.
            if (
                not adapter
                or attempt == 3
                or str(err)
                not in (
                    "wrong sample, crop or state",
                    "unchanged frame or signal below noise",
                    "opposite brightness response",
                    "default diagnostic mismatch",
                )
            ):
                raise
            (out / "raw.png").rename(out / f"rejected-{attempt}.png")
            (out / f"rejected-{attempt}.txt").write_text(str(err))
            mark("rejected")
    require(device.identity() == identity and device.foreground() == pid, "device changed")
    mark("compared")
    state.pop("pending", None)
    state.update(
        last=out.name,
        pid=pid,
        mode=mode,
        scale=value,
        diagnostic=diagnostic,
        apk=apk,
        last_hash=digest(out / "current.png"),
        before_hash=digest(out / "before.png"),
        ref_hash=digest(out / "reference.png"),
    )
    source = cfg["source"]
    if not adapter and mode == "code":
        source += "+" + digest(out / "candidate.patch")
    params = dict(roi=cfg["roi"], anchor=cfg["anchor"], state=cfg["state"], old=old, new=value)
    write(
        out / "meta.json",
        dict(
            id=out.name,
            scene=scene,
            profile=cfg["profile"],
            source=source,
            apk_sha256=apk,
            sample=cfg["sample"],
            frame=frame,
            cohort=cohort,
            path=cfg["path"],
            identity=identity,
            pid=pid,
            params=params,
            metrics=metrics,
            verified=True,
            acceptance="REVIEW_REQUIRED",
        ),
    )
    write(session, state)


if __name__ == "__main__":
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument("config", type=Path)
    parser.add_argument("--scale", type=float)
    args = parser.parse_args()
    capture(args.config, args.scale)
