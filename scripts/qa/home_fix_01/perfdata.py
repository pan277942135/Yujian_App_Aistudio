"""Align HWUI, SurfaceFlinger and app signals in one clock domain. Retain flags and attribution limits."""

from pathlib import Path
import csv, sys, re, json, statistics, math
for p in sorted(Path('pf').glob('*')):
    if not (p / 'out/summary.json').exists():
        continue
    lo = int((p / 'lo').read_text())
    hi = int((p / 'hi').read_text())
    sf = set()
    for f in [*p.glob('sf[0-9]*'), *p.parent.glob('s[0-9]*')]:
        for line in f.read_text().splitlines():
            match = re.match('^(\\d+)\\s+(\\d+)\\s+(\\d+)', line)
            if match and lo <= int(match[2]) <= hi:
                sf.add(int(match[2]))
    times = sorted(sf)
    gaps = [(b - a) * 1e-06 for a, b in zip(times, times[1:])]
    (p / 'surface.json').write_text(json.dumps(times))
    data = json.loads((p / 'out/summary.json').read_text())
    seq = []
    gold = []
    toggles = []
    for l in (p / 'log').read_text().splitlines():
        m = re.search('^(\\s*[0-9.]+).*? (HomeFocus|HomeGold|HG22)\\s*:\\s*(.+)', l)
        if not m or not lo <= float(m[1]) * 1000000000.0 <= hi:
            continue
        t = round(float(m[1]) - lo * 1e-09, 3)
        if 'settle page=' in m[3]:
            seq.append((t, int(re.search('page=(\\d+)', m[3])[1])))
        if m[2] == 'HomeGold':
            gold.append((t, m[3]))
        if 'distance=' in m[3]:
            toggles.append(t)
    mem = {}
    for g in ('before', 'after', 'rest'):
        v = p / g
        if v.exists():
            r = re.search('TOTAL PSS:\\s+(\\d+)|TOTAL\\s+(\\d+)', v.read_text())
            if r:
                mem[g] = int(r[1] or r[2])
    detail = {}
    for f in sorted(p.glob('f[0-9]*')):
        fields = []
        for row in f.read_text().splitlines():
            if row.startswith('Flags,'):
                fields = row.strip(',').split(',')
                continue
            if not row.startswith('0,') or not fields:
                continue
            try:
                d = {k: int(v) for k, v in zip(fields, row.strip(',').split(','))}
                t = d['IntendedVsync']
            except:
                continue
            if not lo <= t <= hi:
                continue
            keys = ['IntendedVsync', 'Vsync', 'DrawStart', 'SyncQueued', 'SyncStart', 'IssueDrawCommandsStart', 'SwapBuffers', 'FrameCompleted']
            if all((k in d for k in keys)):
                detail[t] = [round((d[y] - d[x]) * 1e-06, 2) for x, y in zip(keys, keys[1:])]
    frames = sorted([(float(x['frame_completed_minus_intended_ms']), int(x['intended_vsync_ns'])) for x in csv.DictReader((p / 'out/framestats.csv').open())], reverse=True)
    worst = []
    for ms, t in frames:
        if len(worst) >= 5 and ms < 100:
            break
        dt = (t - lo) / 1000000000.0
        phase = 'idle'
        if any((0 <= dt - q < 0.55 for q in toggles)):
            phase = 'drag/settle'
        elif any((abs(dt - q[0]) < 0.14 for q in gold)):
            phase = 'gold'
        worst.append([round(dt, 3), round(ms, 2), phase, detail.get(t)])
    data.update(settles=seq, touches=len(toggles), swaps=sum((a[1] != b[1] for a, b in zip(seq, seq[1:]))) + int(bool(seq)), completed=sum(('COMPLETE' in m for _, m in gold)), mem=mem, sf=len(sf), gap95=sorted(gaps)[math.ceil(len(gaps) * 0.95) - 1] if gaps else None, maxGap=max(gaps, default=None), missed=sum((max(0, round(x / 16.66667) - 1) for x in gaps)), worst5=worst[:5])
    (p / 'worst.json').write_text(json.dumps(worst))
    (p / 'summary').write_text(json.dumps(data, indent=2))
    print(p.name, *[data[k] for k in ['n', 'p50', 'p95', 'worst', 'swaps', 'completed', 'sf', 'gap95', 'mem']])
