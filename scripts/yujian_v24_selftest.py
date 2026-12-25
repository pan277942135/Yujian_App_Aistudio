"""Generate and check a local evidence ledger. Never certifies an Android run."""
import argparse
import csv
import hashlib
import io
import re
import sys
from collections import Counter
from pathlib import Path
from zipfile import BadZipFile, ZipFile

DESIGN = Path(__file__).resolve().parents[1] / "docs/design"
CONTRACT = DESIGN / "Yujian_V24_Demo_R1_R16_Acceptance_Contract.md"
HEADERS = ["ID", "基准", "项目与输入", "判据与证据要求", "状态", "层级", "源码SHA",
           "APK_SHA256", "设备", "运行编号", "观察或阻断原因", "证据路径"]
GROUPS = dict(SYS=9, HOME=9, CARD=9, SHUTTER=10, WAIT=10, SCAN=10, FISH=10,
              REALM=11, GLYPH=9, CELEB=8, RESULT=16, SAVE=12, NAV=13, X=16, R205=16)
PACKS = [
    ("Yujian_R8_Codex_Cloud.zip", "Acceptance.csv",
     "8adf55bdbfbc5104d779a05a58950bd02a6b57b9b61421d61010c34aed503df1"),
    ("Yujian_R9_R14_Codex_DELTA.zip", "Acceptance_Delta.csv",
     "79851adf6eb9f76d541beb69360a43ede6a3182c65cd392ca88d04bb92ff3db1"),
]


def read_pack(filename, table, digest):
    raw = (DESIGN / filename).read_bytes()
    if hashlib.sha256(raw).hexdigest() != digest:
        raise ValueError(f"{filename} SHA256 mismatch")
    with ZipFile(io.BytesIO(raw)) as archive:
        for line in archive.read("SHA256SUMS.txt").decode("utf-8-sig").splitlines():
            checksum, name = line.split(maxsplit=1)
            if hashlib.sha256(archive.read(name)).hexdigest() != checksum:
                raise ValueError(f"{filename}/{name} SHA256 mismatch")
        return list(csv.reader(io.StringIO(archive.read(table).decode("utf-8-sig"))))[1:]


def reference(case):
    if case.startswith(("REALM-", "P5-")):
        return "R20.5 · R14 鱼境兼容性"
    if case in {"GLYPH-01", "CELEB-07", "X-16"}:
        return "R20.5 冻结"
    if case in {"X-04", "X-05", "R8-25"} or case.startswith("P0-F"):
        return "构图 P0"
    return "R20.5 冻结 · 保留 R8 与构图 P0"


def catalog():
    result = {}

    def add(case, action, expected):
        if case in result:
            raise ValueError(f"duplicate ID {case}")
        if case.startswith(("R8-", "P1-", "P2-", "P3-", "P4-", "P5-")):
            expected = "视觉冲突以 R20.5 §00、§09.2 为准。原包回归项 " + expected
        result[case] = [case, reference(case), action, expected]

    for path in (CONTRACT, DESIGN / "Yujian_R8_Framing_P0.md"):
        for line in path.read_text(encoding="utf-8").splitlines():
            if not re.match(r"^\| (?:[A-Z]+-|R205-|P0-F)\d{2} \|", line):
                continue
            case, *cells = [v.strip() for v in line.strip("|").split("|")]
            if case.startswith("P0-F"):
                add(case, cells[0], "逐项核对 Yujian_R8_Framing_P0.md §02–07")
            else:
                add(case, " · ".join(cells[:-1]), cells[-1])
    for row in read_pack(*PACKS[0]):
        case, _, priority, name, action, expected, evidence = row[:7]
        if case == "R8-19":
            expected = "按 R205-12，36/52/64/0，g=830ms 时已退净，关闭时零发射"
        elif case == "R8-25":
            action = "按 X-05，两入口分别验证安全通宽与保守投影"
        elif case == "R8-47":
            evidence = "新构图实绘与 P0 对照，旧 compare.py 仅限历史隔离"
        add(case, f"{priority} {name} · {action}", f"{expected} / {evidence}")
    for row in read_pack(*PACKS[1]):
        case, group, related, action, expected, evidence = row[:6]
        add(case, f"{group} · {related} · {action}", f"{expected} / {evidence}")
    counts = {**GROUPS, "R8": 74, "P1": 11, "P2": 6, "P3": 7, "P4": 8, "P5": 16}
    required = {f"{key}-{i:02}" for key, n in counts.items() for i in range(1, n+1)}
    required.update(f"P0-F{i:02}" for i in range(1, 7))
    if set(result) != required:
        raise ValueError(f"contract ID mismatch: {sorted(required ^ set(result))}")
    return result


def init(path, cases):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("x", encoding="utf-8-sig", newline="") as f:
        out = csv.writer(f)
        out.writerow(HEADERS)
        for fields in cases.values():
            out.writerow(fields + ["NOT_RUN"] + [""] * (len(HEADERS) - 5))
    print(f"{len(cases)} rows, all NOT_RUN: {path}")


def check(path, cases):
    remaining = cases.copy()
    summary = Counter()
    run = None
    root = path.resolve().parent
    with path.open(encoding="utf-8-sig", newline="") as f:
        rows = csv.reader(f, strict=True)
        if next(rows, None) != HEADERS:
            raise ValueError("header mismatch")
        for row in rows:
            if len(row) != len(HEADERS) or remaining.pop(row[0], None) != row[:4]:
                raise ValueError(f"line {rows.line_num}: invalid, duplicate or modified case")
            case = row[0]
            status, layer, sha, apk, device, run_id, note, files = map(str.strip, row[4:])
            summary[status] += 1
            if status == "NOT_RUN":
                continue
            if not note:
                raise ValueError(f"{case}: observation or reason required")
            if status in {"NOT_REACHED", "BLOCKED"}:
                continue
            if status not in {"PASS", "FAIL", "VISUAL_FAIL"}:
                raise ValueError(f"{case}: invalid status")
            if layer not in {"HOST", "EMULATOR", "DEVICE", "DEMO"} or not re.fullmatch("[0-9a-f]{40}", sha):
                raise ValueError(f"{case}: missing layer or full source SHA")
            if layer in {"EMULATOR", "DEVICE"}:
                if not device or not run_id or not re.fullmatch("[0-9a-f]{64}", apk):
                    raise ValueError(f"{case}: missing device, run ID or APK SHA256")
            identity = (layer, sha, apk, device, run_id)
            if run is not None and identity != run:
                raise ValueError(f"{case}: mixed runs, use separate ledgers")
            run = identity
            for token in files.split("|"):
                rel = Path(token.strip())
                item = (root / rel).resolve()
                if (rel.is_absolute() or root not in item.parents or item == path.resolve()
                        or not item.is_file() or item.stat().st_size == 0):
                    raise ValueError(f"{case}: missing or invalid local evidence: {rel}")
    if remaining:
        raise ValueError(f"missing IDs: {sorted(remaining)}")
    print("Ledger only / 仅核对台账，不代表验收通过", dict(summary))
    return int(bool(summary["FAIL"] or summary["VISUAL_FAIL"]))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=["init", "check"])
    parser.add_argument("csv_path", type=Path)
    args = parser.parse_args()
    try:
        cases = catalog()
        if args.operation == "init":
            init(args.csv_path, cases)
            return 0
        return check(args.csv_path, cases)
    except (OSError, ValueError, KeyError, BadZipFile, csv.Error) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
