#!/usr/bin/env python3
"""Local single-operator timing and comparison viewer. Python 3.10+, Linux."""

import argparse
import fcntl
import hashlib
import http.server
import json
import os
import pathlib
import re
import secrets
import subprocess
import sys
import time
from datetime import datetime, timezone

P = pathlib.Path
os.umask(0o077)
root = P(os.environ.get("PILOT_DATA", "~/.local/state/yujian-visual")).expanduser().resolve()
view = P(__file__).resolve().with_name("index.html")
imgs = ["reference.png", "before.png", "current.png", "diff.png"]
valid = re.compile(r"[a-zA-Z0-9_-]{1,70}")
now = time.monotonic_ns


def write(p, d):
    tmp = p.with_suffix("." + secrets.token_hex(6) + ".tmp")
    tmp.write_text(json.dumps(d, ensure_ascii=False, indent=2))
    tmp.replace(p)


def read(p):
    return json.loads(p.read_text())


def stamp():
    return datetime.now(timezone.utc).isoformat()


def serve(port, stop=None):
    class Handler(http.server.BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def send(self, b, m):
            self.send_response(200)
            self.send_header("Content-Type", m)
            self.send_header("Content-Length", str(len(b)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.end_headers()
            self.wfile.write(b)

        def allowed(self):
            host = self.headers.get("Host")
            origin = self.headers.get("Origin")
            ok = (
                host in ("127.0.0.1:" + str(port), "localhost:" + str(port))
                and origin in (None, "http://" + host)
                and self.headers.get("Sec-Fetch-Site") in (None, "same-origin", "none")
            )
            if not ok:
                self.send_error(403)
            return ok

        def do_GET(self):
            if not self.allowed():
                return
            if self.path == "/":
                return self.send(view.read_bytes(), "text/html; charset=utf-8")
            if self.path == "/latest":
                f = root / "latest.json"
                return self.send(f.read_bytes() if f.exists() else b"{}", "application/json")
            p = self.path.split("/")
            if len(p) == 3 and valid.fullmatch(p[1]) and p[2] in imgs:
                f = root / p[1] / p[2]
                if f.is_file() and not f.is_symlink():
                    return self.send(f.read_bytes(), "image/png")
            self.send_error(404)

        def do_POST(self):
            if not self.allowed():
                return
            p = self.path.split("/")
            f = root / "latest.json"
            if len(p) == 4 and p[1] == "visible" and f.exists():
                j = read(f)
                if j.get("state") == "ready" and p[2:] == [j["id"], j["nonce"]]:
                    ack = root / j["id"] / "visible.ns"
                    try:
                        with ack.open("x") as out:
                            out.write(str(now()))
                    except FileExistsError:
                        pass
                    return self.send(b"ok", "text/plain")
            self.send_error(404)

    print("http://127.0.0.1:" + str(port), flush=True)
    with http.server.HTTPServer(("127.0.0.1", port), Handler) as server:
        server.timeout = 0.3
        while stop is None or not stop.exists():
            server.handle_request()


def mark(stage):
    t = now()
    if not valid.fullmatch(stage):
        raise ValueError("invalid stage")
    with (P(os.environ["PILOT_OUT"]) / "stages.jsonl").open("a") as out:
        print(json.dumps(dict(stage=stage, ns=t)), file=out)


def run(a):
    if not valid.fullmatch(a.id) or not a.command:
        raise ValueError("use a unique ASCII run ID and adapter command")
    with (root / "lock").open("w") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        if a.id in ("lock", "sessions"):
            raise ValueError("reserved id")
        client = os.environ.get("PILOT_CLIENT", "cloud")
        series = os.environ.get("PILOT_SERIES", "default")
        retry = os.environ.get("PILOT_RETRY_OF")
        if client not in ("cloud", "phone", "offline") or not valid.fullmatch(series):
            raise ValueError("invalid timing group")
        if retry and (not valid.fullmatch(retry) or not (root / retry / "result.json").exists()):
            raise ValueError("unknown retry")
        d = root / a.id
        d.mkdir()
        j = dict(
            id=a.id,
            mode=a.mode,
            series=series,
            client=client,
            retry_of=retry,
            scene=a.scene,
            start_utc=stamp(),
            status="INCOMPLETE",
        )
        write(d / "result.json", j)
        write(root / "latest.json", dict(state="busy", id=a.id))
        env = dict(
            os.environ, PILOT_OUT=str(d), PILOT_MODE=a.mode, PILOT_ID=a.id, PILOT_SCENE=a.scene
        )
        t = now()
        j["start_ns"] = t
        write(d / "result.json", j)
        try:
            with (d / "adapter.log").open("wb") as out:
                subprocess.run(a.command, env=env, stdout=out, stderr=subprocess.STDOUT, check=True)
            m = read(d / "meta.json")
            if m["id"] != a.id or m["scene"] != a.scene or m["verified"] is not True:
                raise ValueError("adapter did not verify the intended frame")
            if not all(
                m.get(k)
                for k in ("source", "profile", "path", "sample", "frame", "metrics", "params")
            ):
                raise ValueError("metadata incomplete")
            sizes = set()
            for name in imgs:
                f = d / name
                if f.is_symlink():
                    raise ValueError("copy images into the run directory")
                b = f.read_bytes()
                from PIL import Image

                with Image.open(f) as im:
                    if im.format != "PNG":
                        raise ValueError(name)
                    im.load()
                if not b.startswith(b"\x89PNG\r\n\x1a\n") or len(b) < 44:
                    raise ValueError(name)
                sizes.add(b[16:24])
                j[name] = hashlib.sha256(b).hexdigest()
            if len(sizes) != 1:
                raise ValueError("panels require common geometry")
            j["cohort"] = m.get("cohort", "legacy")
            j.update(profile=m["profile"], path=m["path"], sample=m["sample"], source=m["source"])
            nonce = secrets.token_hex(12)
            info = dict(m, state="ready", mode=a.mode, nonce=nonce)
            if client == "offline":
                info["state"] = "offline"
            write(root / "latest.json", info)
            pub = now()
            j["published_ms"] = round((pub - t) / 1e6, 3)
            while now() - pub < 15_000_000_000:
                if client == "offline":
                    j["status"] = "OFFLINE"
                    break
                f = d / "visible.ns"
                if f.exists() and (s := f.read_text()).strip():
                    j["visible_ms"] = round((int(s) - t) / 1e6, 3)
                    j["status"] = "OK"
                    break
                time.sleep(0.025)
            else:
                j["status"] = "NO_ACK"
        except Exception as e:
            j.update(status="FAILED", error=str(e)[:400])
            write(root / "latest.json", dict(state="failed", id=a.id))
        finally:
            j.update(end_utc=stamp(), wall_ms=round((now() - t) / 1e6, 3))
            write(d / "result.json", j)
            if j["status"] == "OK":
                info["visible_ms"] = j["visible_ms"]
                write(root / "latest.json", info)
            print(json.dumps(j, ensure_ascii=False))
        return 0 if j["status"] in ("OK", "OFFLINE") else 1


def summarize(setup_ms=None):
    from report import generate

    generate(root, setup_ms)


if __name__ == "__main__":
    sys.modules["visual"] = sys.modules[__name__]
    import cli

    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="op", required=True)
    cli.add_commands(sub)
    srv = sub.add_parser("serve")
    srv.add_argument("--port", type=int, default=8765)
    srv.add_argument("--reserve", type=P)
    sub.add_parser("mark").add_argument("stage")
    sub.add_parser("summary", aliases=["report"]).add_argument("--setup-ms", type=float)
    r = sub.add_parser("run")
    r.add_argument(
        "mode", choices=["warmup", "baseline", "code", "hot", "reset", "confirm", "cold", "trial"]
    )
    r.add_argument("id")
    r.add_argument("scene")
    r.add_argument("command", nargs=argparse.REMAINDER)
    a = parser.parse_args()
    if any((p / ".git").exists() for p in [root, *root.parents]):
        parser.error("PILOT_DATA must be outside Git")
    root.mkdir(parents=True, exist_ok=True)
    if root.stat().st_mode & 0o077:
        parser.error("use a private directory (0700)")
    if a.op == "serve":
        if a.reserve:
            from session import reserve

            with reserve(root, cli.device.Device(read(a.reserve))) as stop:
                serve(a.port, stop)
        else:
            serve(a.port)
        sys.exit(0)
    if a.op == "mark":
        sys.exit(mark(a.stage))
    if a.op in ("summary", "report"):
        sys.exit(summarize(a.setup_ms))
    if a.op == "run":
        sys.exit(run(a))
    sys.exit(cli.dispatch(a, root))
