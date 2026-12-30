"""Prepare a disposable debug source export. Never edit the active git worktree."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile

PKG = Path('com/yujian/ai/ui/home/aquaglass')
SOURCE = Path('app/src/main/java') / PKG / 'AquaGlassUnifiedMaterial.kt'
HELPER = Path('app/src/debug/java') / PKG / 'HomeProbe.kt'


def instrument(source):
    for anchor, replacement in [
        ('val home = LocalHomeR3.current',
         'val probe = rememberHomeProbe()\n    val home = LocalHomeR3.current'),
        ('program.setR3Light(light)',
         'program.setR3Light(light.copy(power = light.power * probe.scale))'),
        ('if (ok) {\n                    if (hardwareReported',
         'if (ok) {\n                    if (home != null && Build.VERSION.SDK_INT >= 33) probe.drawn()'
         '\n                    if (hardwareReported'),
    ]:
        if source.count(anchor) != 1:
            raise ValueError('Review changed production symbol before staging: ' + anchor)
        source = source.replace(anchor, replacement)
    return source


def stage(target):
    root = Path(subprocess.check_output(['git', 'rev-parse', '--show-toplevel'], text=True).strip())
    if target.is_relative_to(root) or target.exists():
        raise ValueError('use a new directory outside the repository')
    sha = subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip()
    target.mkdir(mode=0o700, parents=True)
    with tempfile.TemporaryFile() as archive:
        subprocess.run(['git', 'archive', sha], stdout=archive, check=True)
        archive.seek(0)
        subprocess.run(['tar', '-xf', '-', '-C', target], stdin=archive, check=True)
    src = target / SOURCE
    helper = target / HELPER
    if not src.resolve().is_relative_to(target) or not helper.resolve().is_relative_to(target):
        raise ValueError('unsafe export')
    patched = instrument(src.read_text())
    helper.parent.mkdir(parents=True, exist_ok=True)
    with helper.open('x') as out:
        out.write(Path(__file__).with_name('HomeProbe.kt.in').read_text())
    src.write_text(patched)
    record = dict(source=sha, debug_only=True, files={
        str(p.relative_to(target)): hashlib.sha256(p.read_bytes()).hexdigest()
        for p in (src, helper)})
    (target / 'visual-stage.json').write_text(json.dumps(record, indent=2))
    print(json.dumps(record))


if __name__ == '__main__':
    os.umask(0o077)
    parser = argparse.ArgumentParser()
    parser.add_argument('export', type=Path)
    stage(parser.parse_args().export.resolve())
