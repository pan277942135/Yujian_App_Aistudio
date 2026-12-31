"""Trusted Main APK checks. All command output stays private on errors."""
import base64
import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile

env = os.environ
apk = Path("app/build/outputs/apk")
debug = apk / "debug/app-debug.apk"
tests = apk / "androidTest/debug/app-debug-androidTest.apk"


def require(value, code):
    if not value:
        raise SystemExit("BLOCKED_CONFIG " + code)


def output(*args):
    return subprocess.check_output(args, stderr=subprocess.DEVNULL, timeout=90)


def fingerprint(value):
    return value.strip().lower().replace(":", "")


def sha(file):
    with file.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def prepare(directory):
    values = {}
    for name in ("AMAP_ANDROID_KEY", "QA_KEYSTORE_B64", "QA_STORE_PASSWORD", "QA_KEY_ALIAS",
                 "QA_KEY_PASSWORD", "QA_CERT_SHA1", "QA_CERT_SHA256"):
        values[name] = env.get("YUJIAN_" + name, "")
    missing = [k for k, v in values.items() if not v.strip()]
    require(not missing, "MISSING " + ",".join(missing))
    require(re.fullmatch("[A-Za-z0-9]{32}", values["AMAP_ANDROID_KEY"]), "INVALID_ANDROID_KEY")
    directory.mkdir(mode=0o700)
    store = directory / "qa.store"
    store.write_bytes(base64.b64decode(values["QA_KEYSTORE_B64"].strip(), validate=True))
    cert = output("keytool", "-exportcert", "-keystore", store, "-storepass:env",
                  "YUJIAN_QA_STORE_PASSWORD", "-alias", values["QA_KEY_ALIAS"])
    for alg in ("sha1", "sha256"):
        digest = hashlib.new(alg, cert).hexdigest()
        require(digest == fingerprint(values["QA_CERT_" + alg.upper()]), "WRONG_CERT_" + alg)
        (directory / alg).write_text(digest)
    for field, name in zip(("android", "store", "alias", "entry"),
                           ("AMAP_ANDROID_KEY", "QA_STORE_PASSWORD", "QA_KEY_ALIAS", "QA_KEY_PASSWORD")):
        (directory / field).write_text(values[name])
    arm = "[yujian-v32-arm64]" in __import__("json").loads(Path(env["GITHUB_EVENT_PATH"]).read_text())["head_commit"]["message"]
    with Path(env["GITHUB_ENV"]).open("a") as conf:
        print("YUJIAN_MAP_QA_DIR=" + str(directory), file=conf)
        print("MAP_BUILD_ARGS=-Pyujian.amap=enabled --no-build-cache :app:verifyLocationDebug" +
              (" -PyujianAcceptanceAbi=arm64-v8a" if arm else ""), file=conf)
        print("MAP_RELEASE_CHECK=:app:verifyLocationRelease", file=conf)
    (directory / "abi").write_text("arm64-v8a" if arm else "arm64-v8a x86_64")


def verify(directory, file, instrument=False):
    tools = Path(env["ANDROID_HOME"]) / "build-tools/35.0.0"
    sig = output(tools / "apksigner", "verify", "--print-certs", file).decode()
    for alg in ("SHA-1", "SHA-256"):
        values = re.findall(r"(?mi)^Signer #\d+ certificate " + alg + r" digest: ([a-f0-9:]+)$", sig)
        expected = (directory / alg.lower().replace("-", "")).read_text()
        require(len(values) == 1 and fingerprint(values[0]) == expected, "APK_CERT_MISMATCH")
    manifest = output(tools / "aapt", "dump", "badging", file)
    identity = b"com.yujian.ai.uiv2" + (b".test" if instrument else b"")
    require(b"package: name='" + identity + b"'" in manifest, "BAD_ID")
    if not instrument:
        for permission in (b"ACCESS_COARSE_LOCATION", b"ACCESS_FINE_LOCATION", b"INTERNET"):
            require(b"android.permission." + permission + b"'" in manifest, "PERMISSION")
        require(b"ACCESS_BACKGROUND_LOCATION" not in manifest, "BACKGROUND")
        abis = (directory / "abi").read_text().split()
        library = "libAMapSDK_MAP_v" + ("11_3_300" if len(abis) == 1 else "9_8_3") + ".so"
        with zipfile.ZipFile(file) as z:
            for abi in abis:
                require(z.namelist().count(f"lib/{abi}/{library}") == 1, "MAP_ABI_" + abi)
            key = (directory / "android").read_bytes()
            require(any(key in z.read(n) for n in z.namelist() if re.fullmatch(r"classes\d*\.dex", n)), "NOT_ENABLED")
    digest = sha(file)
    (directory / file.name).write_text(digest)
    print("APK_STATIC", env["SOURCE_SHA"], file.name, digest)


def copies(directory, original, files):
    require(files, "NO_COPY")
    for copy in files:
        require(sha(copy) == (directory / original.name).read_text(), "APK_CHANGED")


def main(mode):
    os.umask(0o077)
    require(env.get("GITHUB_REPOSITORY") == "pan277942135/Yujian_App_Aistudio" and
            env.get("GITHUB_REF") == "refs/heads/main" and env.get("GITHUB_EVENT_NAME") == "push" and
            env["SOURCE_SHA"] == env["GITHUB_SHA"] == output("git", "rev-parse", "HEAD").decode().strip(), "UNTRUSTED")
    root = Path(env["RUNNER_TEMP"]) / "map-qa"
    if mode == "prepare":
        prepare(root)
    elif mode == "debug":
        verify(root, debug)
        verify(root, tests, True)
    elif mode == "release":
        verify(root, apk / "release/app-release.apk")
    elif mode == "runtime":
        for source in (debug, tests):
            copies(root, source, [Path("build/runtime-apks") / source.name])
    elif mode == "aliases":
        copies(root, debug, [debug.parent / "YuJian-debug.apk"])
        copies(root, debug, list(debug.parent.glob("YuJian_Recognition_*.apk")))
    elif mode == "full":
        copies(root, debug, list(Path("build/full-surface-apk").glob("*.apk")))
    elif mode == "trimmed":
        copies(root, debug, list(Path("build/v21-build-only-delivery").rglob("*.apk")))
    elif mode == "qa":
        copies(root, apk / "release/app-release.apk", list(Path("build/v32-qa-delivery").rglob("*.apk")))
    else:
        raise SystemExit("UNKNOWN_MODE")


if __name__ == "__main__":
    try:
        main(sys.argv[1])
    except Exception:
        raise SystemExit("BLOCKED_CONFIG QA_MATERIAL_OR_TOOL_ERROR") from None
