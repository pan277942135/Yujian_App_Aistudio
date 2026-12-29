"""Match monotonic diagnostic events to native recording PTS. These are estimates, not presentation callbacks."""

from pathlib import Path
import csv, sys, os, re, json
kit = Path(os.environ['K'])
tracks = {r['track']: [float(z) for z in r['targets_ms'].split()] for r in csv.DictReader((kit / 'motion.csv').open())}
out = csv.writer(open('motion.csv', 'w'))
out.writerow('clip track sequence basis zero_ms target_ms previous frame next actual_ms delta_ms left_gap right_gap flags'.split())
for p in sorted(Path().glob('*.frames.csv')):
    name = p.name.removesuffix('.frames.csv')
    rows = list(csv.DictReader(p.open()))
    ts = [float(r['ms']) for r in rows]
    if not ts or not Path(name + '.log').exists():
        continue
    log = Path(name + '.log').read_text()
    cfg = Path(name + '.cfg').read_text().splitlines()
    z = float(cfg[0]) * 1000.0 - float(cfg[1].split()[0]) * 1000.0
    shift = float(rows[0]['epoch_ms'] or float(cfg[0]) * 1000.0)

    def targets(track, seq, zero, basis):
        used = set()
        for ms in tracks[track]:
            i = min(range(len(ts)), key=lambda j: abs(ts[j] - zero - ms))
            t = ts[i] - zero
            left = ts[i] - ts[i - 1] if i else 0
            right = ts[i + 1] - ts[i] if i + 1 < len(ts) else 0
            flags = []
            if not rows[0]['epoch_ms']:
                flags.append('ESTIMATE_ONLY')
            if i in used:
                flags.append('SHARED')
            if zero + ms < 0 or zero + ms > ts[-1]:
                flags.append('OUTSIDE')
            if max(left, right) > 33.334:
                flags.append('GAP')
            if abs(t - ms) > 16.667:
                flags.append('DELTA')
            if int(rows[i]['same']):
                flags.append('REPEAT')
            used.add(i)
            out.writerow([name, track, seq, basis, round(zero, 2), ms, i - 1 if i else '', i, i + 1 if i + 1 < len(ts) else '', round(t, 2), round(t - ms, 2), round(left, 2), round(right, 2), '+'.join(flags)])
    for l in log.splitlines():
        m = re.match('\\s*([0-9.]+) .*? (HomeGold|YujianR4Event|HomeFocus)\\s*:\\s*(.+)', l)
        if not m:
            continue
        t = float(m[1]) * 1000.0 + z - shift
        if t < 0 or t > ts[-1]:
            continue
        if m[2] == 'HomeGold' and ' ms=0.0 ' in l:
            targets('gold', re.search('seq=(\\d+)', l)[1], t, 'draw-log')
        if 'PHOTO_CLOCK_START' in l:
            targets('first' if name == 'intro' else 'next', '-', t, 'clock')
        if 'PHOTO_HOME_DRAW' in l:
            targets('home', '-', t, 'draw-log')
    for l in Path('actions').read_text().splitlines():
        if l.startswith(name + ' ') and 'input tap 360 1394' in l:
            targets('shutter', '-', float(l.split()[1]) * 1000.0 - shift, 'adb-dispatch')
