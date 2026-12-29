"""Sequential decode and exact PTS check. Analyze only in a private scratch directory."""

import cv2 as c, numpy as np, json, struct, subprocess, csv, sys, hashlib
from pathlib import Path
c.setNumThreads(1)
for raw in sys.argv[1:]:
    p = Path(raw)
    video = c.VideoCapture(str(p))
    ts = []
    b = p.read_bytes()
    off = b.find(b'#VV1NSC0PET1ME2#')
    if off >= 0:
        v, o, n = struct.unpack_from('<IqI', b, off + 16)
        ts = (np.frombuffer(b, dtype='<i8', count=n, offset=off + 32) + o) / 1000000.0
    pts = [1000 * float(x) for x in subprocess.check_output(['ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'frame=best_effort_timestamp_time', '-of', 'default=nk=1:nw=1', raw], text=True).split() if x[0].isdigit()]
    with open(Path(str(p)[:-4] + '.frames.csv'), 'w') as f:
        w = csv.writer(f)
        w.writerow(['i', 'ms', 'epoch_ms', 'gap', 'rgb', 'card_y', 'std', 'diff', 'panel', 'same'])
        last = old = None
        for i, t in enumerate(pts):
            ok, im = video.read()
            assert ok
            h, wd = im.shape[:2]
            g = c.cvtColor(im, c.COLOR_BGR2GRAY)
            roi = g[int(0.3 * h):int(0.65 * h), int(0.16 * wd):int(0.84 * wd)]
            d = 0 if last is None else c.absdiff(last, roi).mean()
            y = g[int(0.682 * h):int(0.71 * h), int(0.38 * wd):int(0.62 * wd)]
            w.writerow([i, t, ts[i] if len(ts) == len(pts) else '', round(t - pts[i - 1], 3) if i else '', tuple((round(z, 1) for z in c.mean(im[470:1030, 120:600])[:3])), round(roi.mean(), 2), round(roi.std(), 2), round(d, 3), round(y.mean(), 2), int(i > 0 and np.array_equal(old, im))])
            old = im
            last = roi
        assert not video.read()[0]
        print(p, len(pts), len(ts), max(np.diff(pts)), sum(np.diff(pts) > 33.34))
