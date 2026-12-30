"""Build only the debug APK. Never clear app state or download a CI artifact."""

import os
import re
import subprocess
import zipfile
from pathlib import Path

from imaging import require
from visual import mark


def build(cwd, cfg, out, require_change=True):
    args = cfg.get("gradle_args", [])
    require(isinstance(args, list) and all(isinstance(v, str) for v in args), "gradle_args")
    options = iter(args)
    for option in options:
        if option == "-I":
            script = Path(next(options, ""))
            require(
                script.is_absolute() and script.is_file() and script.suffix == ".gradle",
                "use only an audited local init script",
            )
        else:
            require(option in ("--offline", "--build-cache"), "debug only")
    argv = [
        "./gradlew",
        ":app:assembleDebug",
        "--daemon",
        "--max-workers=3",
        "-Pkotlin.compiler.execution.strategy=daemon",
        "-Pkotlin.incremental=true",
        "-Pkotlin.daemon.jvmargs=-Xmx3584m",
        "--console=plain",
        "-PyujianAcceptanceAbi=x86_64",
        *args,
    ]
    env = dict(os.environ, SOURCE_SHA=cfg["source"], BUILD_SHA=cfg["source"])
    log = out / "build.log"
    with log.open("wb") as f:
        subprocess.run(
            argv, cwd=cwd, env=env, check=True, stdout=f, stderr=subprocess.STDOUT, timeout=900
        )
    mark("built")
    require(
        not require_change
        or re.search(r"^> Task :app:compileDebugKotlin\s*$", log.read_text(), re.M),
        "Kotlin change was not compiled",
    )
    return cwd / "app/build/outputs/apk/debug/app-debug.apk"


def verify(apk, cfg):
    version = cfg.get("build_tools", "35.0.0")
    require(re.fullmatch(r"\d+\.\d+\.\d+", version), "invalid build tools")
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools" / version
    cert = subprocess.check_output(
        [tools / "apksigner", "verify", "--print-certs", apk], text=True, timeout=45
    )
    require(
        "certificate SHA-256 digest: " + cfg["cert_sha256"] + "\n" in cert
        and re.fullmatch("[0-9a-f]{64}", cfg["cert_sha256"]),
        "signer mismatch",
    )
    badge = subprocess.check_output([tools / "aapt", "dump", "badging", apk], text=True, timeout=30)
    require(
        "package: name='" + cfg["package"] + "'" in badge and "application-debuggable" in badge,
        "wrong app or not debuggable",
    )
    with zipfile.ZipFile(apk) as z:
        require(
            {v.split("/")[1] for v in z.namelist() if v.startswith("lib/")} == {"x86_64"},
            "wrong ABI",
        )
