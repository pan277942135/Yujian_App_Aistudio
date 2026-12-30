"""Android adapter for visual.py. Run from the admitted Android checkout."""
import argparse
import fcntl
from hashlib import sha256
from io import BytesIO
import json
import math
import os
from pathlib import Path
import re
import secrets
import subprocess
import time

from PIL import Image, ImageChops, ImageStat
from visual import mark, read, write, valid


def require(condition, message):
    if not condition:
        raise ValueError(message)


def digest(path):
    with path.open('rb') as stream:
        h = sha256()
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            h.update(chunk)
        return h.hexdigest()


def command(argv, timeout=20, **kwargs):
    require(isinstance(argv, list) and argv and all(isinstance(x, str) for x in argv),
            'expected a non-empty argument list')
    return subprocess.run(argv, check=True, timeout=timeout, **kwargs)


def pixels(image, box):
    x, y, right, bottom = box
    require(0 <= x < right <= image.width and 0 <= y < bottom <= image.height, 'invalid ROI')
    return image.crop(box)


def mean(image):
    return sum(ImageStat.Stat(image).mean) / 3


def compare(out, cfg, previous, hot=False, direction=None):
    ref, before, current, last = [
        Image.open(p).convert('RGB') for p in
        [out / 'reference.png', out / 'before.png', out / 'current.png', previous]]
    require(len({im.size for im in (ref, before, current, last)}) == 1,
            'viewport mismatch; calibrate the reference separately')
    delta = ImageChops.difference
    anchor = cfg['anchor']
    roi = cfg['roi']
    drift = mean(pixels(delta(before, current), anchor))
    require(drift <= cfg['anchor_max_mae'], 'wrong sample, crop or state')
    change = mean(pixels(delta(current, last), roi))
    light = lambda image: ImageStat.Stat(pixels(image, roi).convert('L')).mean[0]
    signed = light(current) - light(last)
    if hot:
        require(change > cfg['noise_mae'] >= 0, 'unchanged frame or signal below noise')
        if direction:
            require(signed * direction > 0, 'opposite brightness response')
    residual = delta(ref, current)
    residual.point(lambda x: min(x * 4, 255)).save(out / 'diff.png')
    return {k: round(v, 5) for k, v in {
        '锚区偏差': drift, '较上帧变化': change, '较上帧亮度变化': signed,
        '修改前距冻结稿 MAE': mean(pixels(delta(ref, before), roi)),
        '当前距冻结稿 MAE': mean(pixels(residual, roi)),
        '当前亮度': light(current), '冻结稿亮度': light(ref)}.items()}


class Device:
    def __init__(self, cfg):
        self.serial = cfg['serial']
        self.package = cfg['package']
        require(re.fullmatch(r'emulator-[0-9]+', self.serial), 'select an existing local AVD')
        require(re.fullmatch(r'[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+', self.package),
                'invalid package')
        self.base = ['adb', '-s', self.serial]

    def shell(self, cmd):
        return command(self.base + ['shell', cmd], stdout=subprocess.PIPE).stdout.decode().strip()

    def identity(self):
        values = self.shell('cat /proc/sys/kernel/random/boot_id; getprop sys.boot_completed; '
                            'getprop ro.build.version.sdk; settings get system font_scale; '
                            'wm size; wm density').splitlines()
        require(len(values) >= 6 and values[1] == '1' and
                re.fullmatch('[0-9a-f-]{36}', values[0]), 'AVD unavailable')
        return values

    def foreground(self):
        raw = self.shell("dumpsys window | grep -m1 'mCurrentFocus='")
        require(' ' + self.package + '/' in raw, 'wrong foreground')
        pid = self.shell('pidof ' + self.package)
        require(pid.isdigit(), 'expected one foreground process')
        return pid

    def snap(self, path):
        data = command(self.base + ['exec-out', 'screencap', '-p'], stdout=subprocess.PIPE).stdout
        path.write_bytes(data)
        with Image.open(BytesIO(data)) as image:
            require(image.format == 'PNG', 'screencap must be PNG')
            image.verify()

    def hot(self, pid, scale):
        require(0.75 <= scale <= 1.25, 'unsafe scale')
        key = secrets.token_hex(12)
        prefix = 'run-as ' + self.package + ' sh -c '
        self.shell(prefix + f"'echo {pid} {key} {scale} > files/yj-visual.tmp && "
                   "mv files/yj-visual.tmp files/yj-visual.in'")
        mark('sent')
        result = self.shell(prefix + """'for i in $(seq 1 60); do
            if grep -q "^""" + key + """ " files/yj-visual.out 2>/dev/null; then
                cat files/yj-visual.out; exit 0
            fi
            sleep 0.05
        done; exit 1'""")
        nonce, actual, path = result.split()
        require(nonce == key and path == 'AGSL' and math.isclose(float(actual), scale, abs_tol=1e-6),
                'mismatched render receipt')
        mark('frame_committed')
        return result


def launch_home(device, cfg, out, before):
    """Use the actual launcher. Never seed app data or navigate by debug intent."""
    require(device.package == 'com.yujian.ai.uiv2' and cfg['state'] == 'home_center_zero',
            'provide a scoped route for other entries')
    result = device.shell('am start -W -a android.intent.action.MAIN '
                          '-c android.intent.category.LAUNCHER '
                          '-n com.yujian.ai.uiv2/com.yujian.ai.MainActivity')
    (out / 'launcher.log').write_text(result)
    require('Status: ok' in result, 'launcher failed')
    original = Image.open(before).convert('RGB')
    start = time.monotonic()
    while time.monotonic() - start < 15:
        device.snap(out / 'entry.png')
        current = Image.open(out / 'entry.png').convert('RGB')
        require(current.size == original.size, 'viewport changed')
        drift = mean(pixels(ImageChops.difference(original, current), cfg['anchor']))
        if drift <= cfg['anchor_max_mae']:
            device.foreground()
            write(out / 'entry.json', dict(ordinary=True, sample=cfg['sample'],
                  state=cfg['state'], evidence=['entry.png', 'launcher.log'], anchor_mae=drift))
            return
        time.sleep(.15)
    raise ValueError('ordinary launcher did not restore the baseline anchor')


def install_and_restore(device, cfg, mode, out, before):
    def snapshot():
        return subprocess.check_output(['git', 'diff', '--binary', 'HEAD'])
    if mode == 'confirm':
        require(not snapshot(), 'confirm requires clean ordinary candidate')
    if mode == 'code':
        old = snapshot()
        command(cfg['edit'], timeout=90)
        require(old != snapshot(), 'no tracked source change')
        mark('edited')
    require(not subprocess.check_output(['git', 'ls-files', '--others', '--exclude-standard']),
            'record untracked build inputs first')
    revision = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
    command(['./gradlew', ':app:assembleDebug', '--build-cache'], timeout=900,
            env=dict(os.environ, SOURCE_SHA=revision))
    mark('built')
    apk = Path(cfg['apk']).resolve()
    require(apk.is_relative_to(Path('app/build/outputs/apk/debug').resolve())
            and apk.suffix == '.apk', 'select a local debug APK')
    apk_hash = digest(apk)
    result = command(device.base + ['install', '-r', str(apk)], timeout=180, stdout=subprocess.PIPE)
    require(b'Success' in result.stdout, 'installation failed')
    mark('installed')
    # Caller owns route-specific replay. Fail closed on absent assertions.
    if cfg['restore'] == 'launcher':
        launch_home(device, cfg, out, before)
    else:
        command(cfg['restore'], timeout=120)
    route = read(out / 'entry.json')
    require(route.get('ordinary') is True and route.get('sample') == cfg['sample']
            and route.get('state') == cfg['state'] and route.get('evidence'), 'route not confirmed')
    mark('restored')
    return apk_hash


def capture(config, scale=None):
    cfg = read(config)
    scene, mode = os.environ['PILOT_SCENE'], os.environ['PILOT_MODE']
    out = Path(os.environ['PILOT_OUT'])
    require(valid.fullmatch(scene) and scene == cfg['scene'], 'wrong scene')
    require(mode in ('baseline', 'trial', 'hot', 'code', 'confirm'), 'unsupported device mode')
    require((mode == 'hot') == (scale is not None), 'scale is only for hot')
    require(all(cfg[k] for k in ['sample', 'state', 'profile', 'reference', 'source', 'path']),
            'scene metadata incomplete')
    require(re.fullmatch('[0-9a-f]{40}', cfg['source']), 'use exact baseline SHA')
    device = Device(cfg)
    locks = Path.home() / '.local/state/yujian-visual-locks'
    locks.mkdir(parents=True, exist_ok=True, mode=0o700)
    with (locks / device.serial).open('a') as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        identity = device.identity()
        reference = (config.parent / cfg['reference']).resolve()
        session = out.parent / 'sessions' / (scene + '.json')
        session.parent.mkdir(exist_ok=True)
        cohort = sha256(json.dumps([identity, {k: cfg[k] for k in (
            'profile', 'serial', 'package', 'source', 'sample', 'state', 'roi', 'anchor',
            'noise_mae', 'anchor_max_mae')}, digest(reference)], sort_keys=True).encode()).hexdigest()
        if mode == 'baseline':
            require(not session.exists(), 'preserve baseline; use a new scene')
            state = dict(cohort=cohort, before=out.name, identity=identity)
        else:
            state = read(session)
            require(state['cohort'] == cohort, 'boot, sample or geometry changed')
        frame = 'foreground screenshot'
        source = cfg['source']
        apk = None
        direction = None
        if mode == 'hot':
            require(state.get('pending') is None, 'inspect failed sample; restore defaults and take a new trial')
        if mode in ('code', 'confirm'):
            apk = install_and_restore(device, cfg, mode, out,
                                      out.parent / state['before'] / 'current.png')
            source = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
            patch = subprocess.check_output(['git', 'diff', '--binary', 'HEAD'])
            untracked = subprocess.check_output(['git', 'ls-files', '--others', '--exclude-standard'])
            require(not untracked, 'record untracked build inputs first')
            if mode == 'confirm':
                require(not patch, 'confirm requires clean ordinary candidate')
            if patch:
                (out / 'candidate.patch').write_bytes(patch)
                source += '+' + sha256(patch).hexdigest()
            frame = 'ordinary entry + foreground screenshot'
        pid = device.foreground()
        if mode == 'hot':
            require(state['mode'] in ('trial', 'hot') and pid == state['pid'],
                    'take a default diagnostic trial first')
            require(scale != state['scale'], 'unchanged value')
            direction = 1 if scale > state['scale'] else -1
            state['pending'] = out.name
            write(session, state)
            frame = device.hot(pid, scale)
        device.snap(out / 'current.png')
        mark('captured')
        require(device.identity() == identity and device.foreground() == pid, 'device changed')
        for name, path in [('reference', reference),
                           ('before', out.parent / state['before'] / 'current.png')]:
            (out / (name + '.png')).write_bytes(path.read_bytes())
        previous = out.parent / state.get('last', out.name) / 'current.png'
        if mode != 'baseline':
            require(digest(out / 'before.png') == state['before_hash'] and
                    digest(previous) == state['last_hash'], 'evidence was changed')
        metrics = compare(out, cfg, previous, mode == 'hot', direction)
        if mode == 'trial':
            trial_mae = mean(pixels(ImageChops.difference(
                Image.open(out / 'before.png').convert('RGB'),
                Image.open(out / 'current.png').convert('RGB')), cfg['roi']))
            require(trial_mae <= cfg['default_max_mae'], 'default diagnostic mismatch')
        mark('compared')
        state.pop('pending', None)
        state.update(last=out.name, pid=pid, mode=mode, scale=scale if scale is not None else 1.0,
                     last_hash=digest(out / 'current.png'), before_hash=digest(out / 'before.png'))
        params = {'测区': cfg['roi'], '锚区': cfg['anchor'], '状态': cfg['state']}
        if mode in ('trial', 'hot'):
            params['反射倍率'] = state['scale']
        write(out / 'meta.json', dict(id=out.name, scene=scene, profile=cfg['profile'],
              source=source, apk_sha256=apk, sample=cfg['sample'], frame=frame, cohort=cohort,
              path='HomeR3/AGSL' if mode == 'hot' else cfg['path'], identity=identity, pid=pid,
              params=params, metrics=metrics, verified=True, acceptance='REVIEW_REQUIRED'))
        write(session, state)


if __name__ == '__main__':
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument('config', type=Path)
    parser.add_argument('--scale', type=float)
    args = parser.parse_args()
    capture(args.config, args.scale)
