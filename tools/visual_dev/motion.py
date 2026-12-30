"""Extract a bounded window from a real clip, retaining source frame timestamps."""
import argparse
import json
import os
from pathlib import Path
import subprocess

from device import digest, require
from visual import write


def extract(clip, out, first, last):
    require(0 <= first <= last and last - first < 240, 'choose up to 240 consecutive frames')
    out = out.resolve()
    require(not any((p/'.git').exists() for p in [out, *out.parents]), 'use private output')
    info = json.loads(subprocess.check_output([
        'ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_frames',
        '-show_entries', 'frame=best_effort_timestamp_time', '-of', 'json', str(clip.resolve())]))
    require(last < len(info['frames']), 'window exceeds clip')
    out.mkdir(mode=0o700, parents=True)
    subprocess.run(['ffmpeg', '-v', 'error', '-nostdin', '-i', str(clip.resolve()),
                    '-map', '0:v:0', '-vf', f"select='between(n,{first},{last})'",
                    '-vsync', '0', '-start_number', str(first), '-frames:v', str(last-first+1),
                    str(out/'%06d.png')], check=True)
    rows = []
    for i in range(first, last+1):
        file = out / f'{i:06d}.png'
        rows.append(dict(frame=i, pts_seconds=info['frames'][i]['best_effort_timestamp_time'],
                         file=file.name, sha256=digest(file)))
    write(out / 'keyframes.json', dict(clip_sha256=digest(clip), frames=rows,
                                       first_divergence=None, review='PENDING'))


if __name__ == '__main__':
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument('clip', type=Path)
    parser.add_argument('out', type=Path)
    parser.add_argument('first', type=int)
    parser.add_argument('last', type=int)
    args = parser.parse_args()
    extract(args.clip, args.out, args.first, args.last)
