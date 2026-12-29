"""Segment by settle and retain unknown and interrupted sessions alongside end-of-clock receipts."""

from pathlib import Path
import csv, sys, re, collections
for mode in sys.argv[1:]:
    p = Path(mode)
    lo = 0
    hi = float('inf')
    if p.is_dir():
        log = p / 'log'
        lo = int((p / 'lo').read_text()) / 1000000000.0
        hi = int((p / 'hi').read_text()) / 1000000000.0
    else:
        log = Path(mode + '.log')
        z = Path(mode + '.cfg').read_text().splitlines()
        lo = float(z[1].split()[0])
        hi = float(z[-1].split()[0])
    sessions = []
    last = None
    for line in log.read_text().splitlines():
        m = re.search('^\\s*([0-9.]+).*? (HomeFocus|HomeGold|HG22)\\s*:\\s*(.+)', line)
        if not m or not lo <= float(m[1]) <= hi:
            continue
        t = float(m[1]) - lo
        k = m[2]
        msg = m[3]
        if 'settle page=' in msg:
            last = dict(at=round(t, 3), page=msg.split()[1].split('=')[-1], S='', delay='', frames=0, layer=0, maximum=-1, end='', next_down='', skip='', status='')
            sessions.append(last)
        elif last:
            if 'distance=' in msg and (not last['next_down']):
                last['next_down'] = round(t, 3)
            if k == 'HomeGold':
                bits = dict(re.findall('(\\w+)=([^ ]+)', msg))
                if not last['frames']:
                    last['S'] = round(t, 3)
                    last['delay'] = round(t - last['at'], 3)
                last['frames'] += 1
                last['layer'] += int(bits['layer'] == 'true')
                last['maximum'] = float(bits['ms'])
                last['end'] = round(t, 3)
            if k == 'HG22' and 'Skipped:' in msg:
                last['skip'] = msg.split()[-1]
    for it in sessions:
        it['status'] = 'complete-log' if it['maximum'] == 770 else it['skip'] or ('partial-with-input' if it['next_down'] and it['frames'] else 'incomplete' if it['frames'] else 'unknown')
    if sessions:
        with open(mode + '.events.csv', 'w') as f:
            w = csv.DictWriter(f, list(sessions[0]))
            w.writeheader()
            w.writerows(sessions)
    print(mode, len(sessions), dict(collections.Counter((z['status'] for z in sessions))))
