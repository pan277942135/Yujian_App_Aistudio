"""One record per attempt. Missing stages remain empty, including on an interrupted run."""

import csv
import json
import math
from statistics import median

from visual import read, write

CLOCKS = ["T0", "T1", "T2", "T3", "restore", "draw", "T4", "T5", "compare", "T6", "T7"]


def timeline(root, row):
    d = root / row.get("id", "")
    stages = d / "stages.jsonl"
    events = [json.loads(s) for s in stages.read_text().splitlines()] if stages.exists() else []
    times = {e["stage"]: round((e["ns"] - row["start_ns"]) / 1e6, 3) for e in events}
    row["captures"] = sum(e["stage"] == "captured" for e in events)
    row["rejected"] = sum(e["stage"] == "rejected" for e in events)
    row.setdefault("client", "cloud")
    row.setdefault("series", "default")
    if (d / "meta.json").exists():
        meta = read(d / "meta.json")
        row.update(pid=meta.get("pid"), apk=meta.get("apk_sha256"))
        params = meta.get("params")
        if isinstance(params, dict):
            row.update(old=params.get("old"), new=params.get("new"))
    row.update(
        zip(
            CLOCKS,
            [
                0,
                times.get("changed", times.get("sent")),
                times.get("built"),
                times.get("installed"),
                times.get("restored"),
                times.get("drawn"),
                times.get("frame_committed", times.get("drawn")),
                times.get("captured"),
                times.get("compared"),
                row.get("published_ms"),
                row.get("visible_ms"),
            ],
        )
    )


def matched_savings(cold, measured, setup_ms):
    # A forward change and a reset have different costs. Pair identical actions only.
    def group(rows):
        by_action = {}
        for r in rows:
            action = (r.get("old"), r.get("new"))
            if None not in action:
                by_action.setdefault(action, []).append(r["visible_ms"])
        return by_action

    before, after = group(cold), group(measured)
    pairs = [
        (median(before[k]), median(after[k]))
        for k in before.keys() & after.keys()
        if median(before[k]) > 0
    ]
    if not pairs:
        return {}
    saved = median(b - a for b, a in pairs)
    return dict(
        matched_actions=len(pairs),
        baseline_p50_ms=median(b for b, a in pairs),
        saved_ms=round(saved, 3),
        saved_pct=round(median(100 * (b - a) / b for b, a in pairs), 2),
        breakeven=math.ceil(setup_ms / saved) if saved > 0 and setup_ms is not None else None,
    )


def generate(root, setup_ms):
    if setup_ms is not None and (not math.isfinite(setup_ms) or setup_ms < 0):
        raise ValueError("invalid setup time")
    rows = sorted((read(p) for p in root.glob("*/result.json")), key=lambda j: j["start_utc"])
    for r in rows:
        timeline(root, r)
    names = (
        "id mode scene series client retry_of start_utc status profile path sample source "
        "cohort apk pid old new captures rejected published_ms visible_ms wall_ms error"
    ).split()
    with (root / "timing.csv").open("w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=names + CLOCKS, extrasaction="ignore")
        w.writeheader()
        w.writerows(rows)

    def key(r):
        return r["mode"], r["scene"], r["series"], r["client"]

    reports = []
    for group in sorted({key(r) for r in rows}):
        mode, scene, series, client = group
        z = [r for r in rows if key(r) == group]
        good = [r for r in z if r["status"] == "OK" and client != "offline"]
        x = sorted(r["visible_ms"] for r in good)
        settings = {(r["profile"], r["path"], r["sample"], r.get("cohort")) for r in good}
        o = dict(
            mode=mode,
            scene=scene,
            series=series,
            client=client,
            attempts=len(z),
            valid=len(x),
            other=len(z) - len(x),
            valid_pct=round(len(x) * 100 / len(z), 2),
            setup_ms=setup_ms,
            decision="DESCRIPTIVE",
        )
        if x:
            o.update(p50_ms=median(x), p95_ms=x[math.ceil(0.95 * len(x)) - 1], max_ms=max(x))
        if mode in ("hot", "code") and client != "offline":
            n, lim = (10, 5000) if mode == "hot" else (5, 120000)
            o.update(required=n, limit_ms=lim)
            mixed = mode == "hot" and len({(r.get("apk"), r.get("pid")) for r in good}) > 1
            if len(settings) > 1 or mixed:
                o["decision"] = "MIXED"
            elif len(z) < n:
                o["decision"] = "PENDING"
            elif len(x) != len(z) or o["p95_ms"] > lim:
                o["decision"] = "MISS"
            else:
                o["decision"] = "TIME_ONLY_OK"
            if len(settings) == 1 and not mixed and good[0].get("cohort") not in (None, "legacy"):
                base = [
                    r
                    for r in rows
                    if key(r) == ("cold", scene, series, client)
                    and r["status"] == "OK"
                    and r.get("cohort") == good[0]["cohort"]
                ]
                o.update(matched_savings(base, good, setup_ms))
        reports.append(o)
    write(root / "summary.json", reports)
    print(json.dumps(reports, ensure_ascii=False, indent=2))
