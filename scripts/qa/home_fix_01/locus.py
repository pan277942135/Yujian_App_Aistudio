"""Candidate local edge peaks after photo registration. Visually reject weak or contaminated matches."""

import numpy as np, cv2 as cv, sys, os, csv, math, shutil, subprocess
from pathlib import Path
cv.setNumThreads(1)
n = sys.argv[1]
ref = cv.imread(sys.argv[2] + '.png')
x, y, r, b = map(int, sys.argv[3:7])
w = r - x
h = b - y

def gray(a):
    return cv.cvtColor(a, cv.COLOR_BGR2GRAY)
feat = cv.SIFT_create(1300, contrastThreshold=0.012)

def describe(a):
    return feat.detectAndCompute(gray(a), None)
a, d = describe(ref[y:y + int(h * 0.8), x:r])
bf = cv.BFMatcher()
dst = Path(n + '-optical')
dst.mkdir(exist_ok=True)
kit = Path(os.environ['K'])
with (dst / 'observed.csv').open('w') as stream:
    stream.write((kit / 'forms/landmarks.csv').read_text().strip() + '\n')
    out = csv.writer(stream)
    if n == 'motion' and Path('hold513.png').exists():
        pool = [('toC1', 0), ('hold513', 1), ('hold420', 2), ('hold341', 3), ('hold282', 4), ('hold155', 5), ('release155', 6)]
        rows = list(csv.DictReader(open(n + '.frames.csv')))
        times = {s.split()[-1]: float(s.split()[1]) * 1000 for s in Path('actions').read_text().splitlines() if 'shot ' in s}
        ids = [min(range(len(rows)), key=lambda i: abs(float(rows[i]['epoch_ms']) - times[key])) for key, _ in pool]
    else:
        rows = list(csv.DictReader(open(n + '.frames.csv')))
        ids = [i for i, row in enumerate(rows) if 0 < float(row['ms']) < 7000]
    video = cv.VideoCapture(n + '.mp4')
    images = []
    for i in range(max(ids) + 1):
        if not video.grab():
            break
        if i not in ids:
            continue
        ok, im = video.retrieve()
        masked = im.copy()
        masked[:y - 30] = 0
        masked[b - 75:] = 0
        kp, desc = describe(masked)
        if desc is None:
            continue
        good = [j for j, k in bf.knnMatch(d, desc, k=2) if j.distance < 0.73 * k.distance]
        if len(good) < 8:
            continue
        orig = np.float32([a[g.queryIdx].pt for g in good])
        tgt = np.float32([kp[g.trainIdx].pt for g in good])
        mat, mask = cv.estimateAffinePartial2D(orig, tgt, ransacReprojThreshold=2)
        if mat is None or mask.sum() < 7:
            continue
        scale = math.hypot(mat[0, 0], mat[1, 0])
        if not 0.86 < scale < 1.04 or abs(mat[1, 2] - y) > 105:
            continue
        pts = np.float32([[0, 0, 1], [w, 0, 1], [0, h, 1]]) @ mat.T
        crop = cv.warpAffine(im, mat, (w, h), flags=cv.INTER_LINEAR | cv.WARP_INVERSE_MAP)
        cv.imwrite(str(dst / f'{i}.png'), crop, [cv.IMWRITE_PNG_COMPRESSION, 1])
        strip = crop[1:5, int(0.5 * w):int(0.94 * w)].astype(float)
        br = strip.mean(axis=(0, 2))
        sm = np.convolve(br, np.ones(19) / 19, 'valid')
        j = int(sm.argmax())
        u = j + 9 + int(0.5 * w)
        valid = j > 12 and j < len(sm) - 12 and (sm[j] > 218) and (min(sm[j] - sm[:j].min(), sm[j] - sm[j + 1:].min()) > 11)
        pos = mat @ np.array([u, 3, 1])
        out.writerow([n, sys.argv[2], i, rows[i]['ms'], *pts.flatten(), *(pos if valid else ['', '']), 'VISIBLE' if valid else 'UNRESOLVED', 'SIFT ' + str(mask.sum()) + ' inliers, candidate peak only'])
        print(i, round(math.degrees(math.atan2(mat[1, 0], mat[0, 0])), 2), valid, round(u / w, 3))
        images.append(crop[:50])
    if images:
        cv.imwrite(str(dst / 'sequence.png'), np.vstack(images))
subprocess.run(['python3', str(kit / 'tools/track.py'), str(dst / 'observed.csv'), str(dst / 'local.csv')], check=True)
