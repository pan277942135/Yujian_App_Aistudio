"""A live, cooperative lease for a single workstation and Android resource window."""

import fcntl
import hashlib
import json
import os
import secrets
import time
from contextlib import contextmanager
from pathlib import Path

from visual import read, write


def fingerprint(value):
    return hashlib.sha256(json.dumps(value, sort_keys=True, allow_nan=False).encode()).hexdigest()


def check_host(device):
    if not os.access("/dev/kvm", os.R_OK | os.W_OK):
        raise RuntimeError("NOT_RUN_INFRA_UNAVAILABLE: KVM")
    identity = device.identity()
    if device.shell("getprop ro.kernel.qemu") != "1":
        raise RuntimeError("not an emulator")
    return identity


def birth(pid):
    return Path(f"/proc/{pid}/stat").read_text().split(") ", 1)[1].split()[19]


@contextmanager
def reserve(root, device):
    lock = Path.home() / ".local/state/yujian-qa/android-heavy.lock"
    lock.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    with lock.open("a") as heavy:
        fcntl.flock(heavy, fcntl.LOCK_EX | fcntl.LOCK_NB)
        identity = check_host(device)
        path = root / "lease.json"
        lease = dict(
            serial=device.serial,
            identity=identity,
            pid=os.getpid(),
            born=birth(os.getpid()),
            token=secrets.token_hex(16),
            at=time.time(),
        )
        write(path, lease)
        try:
            yield root / ("stop-" + lease["token"])
        finally:
            if path.exists() and read(path) == lease:
                path.unlink()


def check_lease(root, device, identity):
    lease = read(root / "lease.json")
    if (
        lease["serial"] != device.serial
        or lease["identity"] != identity
        or birth(lease["pid"]) != lease["born"]
    ):
        raise RuntimeError("device, boot or lease owner changed")
    return lease
