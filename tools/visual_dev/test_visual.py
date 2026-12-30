"""Offline checks. Fixtures and fake device events never count as Android results."""
from pathlib import Path
import contextlib
import io
import json
import os
import shutil
import subprocess
import tempfile
import unittest
from unittest.mock import patch

from PIL import Image
import device
import motion
import stage_home
import visual


class Cases(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.cfg = dict(scene='D', profile='mock', package='org.example', serial='emulator-5554',
                        reference='reference.png', sample='D', source='f'*40, path='test',
                        state='center', roi=[0, 0, 3, 3], anchor=[3, 0, 6, 3],
                        anchor_max_mae=0.1, noise_mae=0.1, default_max_mae=0.1)
        self.config = self.root / 'scene.json'
        visual.write(self.config, self.cfg)
        self.pic('reference', 30)
        self.pic('before', 10)
        self.pic('current', 20)

    def pic(self, name, value, anchor=0):
        image = Image.new('RGB', (6, 3), (anchor,)*3)
        image.paste((value,)*3, (0, 0, 3, 3))
        image.save(self.root / (name + '.png'))

    def compare(self, direction=1):
        return device.compare(self.root, self.cfg, self.root/'before.png', True, direction)

    def test_residual(self):
        self.assertEqual(self.compare()['当前距冻结稿 MAE'], 10)
        with Image.open(self.root/'diff.png') as im:
            self.assertEqual(im.getpixel((1, 1)), (40,)*3)

    def test_wrong_photo(self):
        self.pic('current', 20, 10)
        with self.assertRaisesRegex(ValueError, 'wrong sample'):
            self.compare()

    def test_wrong_geometry(self):
        Image.new('RGB', (7, 3)).save(self.root/'current.png')
        with self.assertRaisesRegex(ValueError, 'viewport'):
            self.compare()

    def test_stale(self):
        self.pic('current', 10)
        with self.assertRaisesRegex(ValueError, 'unchanged'):
            self.compare()

    def test_reverse(self):
        with self.assertRaisesRegex(ValueError, 'opposite'):
            self.compare(-1)

    def test_invalid_roi(self):
        self.cfg['roi'][0] = -1
        with self.assertRaisesRegex(ValueError, 'ROI'):
            self.compare()

    def test_unsafe_scale(self):
        with self.assertRaisesRegex(ValueError, 'scale'):
            device.Device(self.cfg).hot('100', 1.4)

    def test_wrong_nonce(self):
        with patch.object(device.Device, 'shell', return_value='old 1.12 AGSL'), patch('device.mark'):
            with self.assertRaisesRegex(ValueError, 'receipt'):
                device.Device(self.cfg).hot('100', 1.12)

    def test_no_handset(self):
        with self.assertRaisesRegex(ValueError, 'AVD'):
            device.Device(dict(self.cfg, serial='phone'))

    def test_prod_symbol_guard(self):
        with self.assertRaisesRegex(ValueError, 'symbol'):
            stage_home.instrument('unrelated')
        if stage_home.SOURCE.exists():
            real = stage_home.SOURCE.read_text()
            edit = stage_home.instrument(real)
            self.assertEqual(edit.count('probe.drawn()'), 1)
            self.assertIn('light.power * probe.scale', edit)
            with self.assertRaises(ValueError):
                stage_home.instrument(edit)

    def test_launcher(self):
        cfg = dict(self.cfg, state='home_center_zero', package='com.yujian.ai.uiv2')
        phone = device.Device(cfg)
        with patch.object(phone, 'shell', return_value='Status: ok') as shell, \
             patch.object(phone, 'foreground', return_value='100'), \
             patch.object(phone, 'snap', side_effect=lambda p: shutil.copy(self.root/'current.png', p)):
            device.launch_home(phone, cfg, self.root, self.root/'before.png')
            self.assertIn('android.intent.category.LAUNCHER', shell.call_args.args[0])
            self.assertTrue(visual.read(self.root/'entry.json')['ordinary'])
            with self.assertRaisesRegex(ValueError, 'route'):
                device.launch_home(phone, self.cfg, self.root, self.root/'before.png')

    def test_session(self):
        def run(name, mode, value, scale=None):
            out = self.root / name
            out.mkdir()
            self.pic('input', value)
            fake.snap.side_effect = lambda p: shutil.copy(self.root/'input.png', p)
            with patch.dict(os.environ, PILOT_OUT=str(out), PILOT_SCENE='D', PILOT_MODE=mode):
                device.capture(self.config, scale)
        with patch('device.Device') as cls, patch.dict(os.environ, HOME=str(self.root)):
            fake = cls.return_value
            fake.serial = 'emulator-5554'
            fake.identity.return_value = ['boot1']
            fake.foreground.return_value = '100'
            fake.hot.return_value = 'fake'
            run('a', 'baseline', 10)
            run('b', 'trial', 10)
            run('c', 'hot', 20, 1.12)
            run('d', 'hot', 10, 1.0)
            self.assertEqual(visual.read(self.root/'d/meta.json')['metrics']['较上帧变化'], 10)
            fake.foreground.return_value = '200'
            with self.assertRaisesRegex(ValueError, 'trial'):
                run('e', 'hot', 20, 1.12)
            fake.identity.return_value = ['boot2']
            with self.assertRaisesRegex(ValueError, 'boot'):
                run('f', 'hot', 20, 1.12)

    def test_timing(self):
        with patch.object(visual, 'root', self.root), contextlib.redirect_stdout(io.StringIO()):
            for i in range(10):
                d = self.root / str(i)
                d.mkdir()
                visual.write(d/'result.json', dict(id=str(i), start_utc=str(i), mode='hot', scene='D',
                             visible_ms=4000, status='OK', profile='mock', sample='D', path='mock'))
            visual.summarize()
            self.assertEqual(visual.read(self.root/'summary.json')[0]['decision'], 'TIME_ONLY_OK')
            bad = self.root/'x'
            bad.mkdir()
            visual.write(bad/'result.json', dict(start_utc='x', mode='hot', scene='D', status='NO_ACK'))
            visual.summarize()
            self.assertEqual(visual.read(self.root/'summary.json')[0]['decision'], 'MISS')

    @unittest.skipUnless(shutil.which('ffmpeg') and shutil.which('ffprobe'), 'requires FFmpeg')
    def test_frames(self):
        clip = self.root / 'mock.mp4'
        subprocess.run(['ffmpeg', '-v', 'error', '-f', 'lavfi', '-i', 'color=size=32x32:rate=10',
                        '-t', '0.5', '-c:v', 'mpeg4', str(clip)], check=True)
        motion.extract(clip, self.root/'frames', 1, 3)
        index = visual.read(self.root/'frames/keyframes.json')
        self.assertEqual([float(f['pts_seconds']) for f in index['frames']], [.1, .2, .3])
        self.assertIsNone(index['first_divergence'])


if __name__ == '__main__':
    unittest.main()
