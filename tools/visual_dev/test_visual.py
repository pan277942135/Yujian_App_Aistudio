"""Offline checks. Fixtures and fake device events never count as Android results."""

import contextlib
import io
import os
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import device
import motion
import stage_home
import visual
from adapters import home
from PIL import Image


class Cases(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.cfg = dict(
            scene="D",
            profile="mock",
            package="org.example",
            serial="emulator-5554",
            reference="reference.png",
            sample="D",
            source="f" * 40,
            path="test",
            state="center",
            roi=[0, 0, 3, 3],
            anchor=[3, 0, 6, 3],
            anchor_max_mae=0.1,
            noise_mae=0.1,
            default_max_mae=0.1,
        )
        self.config = self.root / "scene.json"
        visual.write(self.config, self.cfg)
        self.pic("reference", 30)
        self.pic("before", 10)
        self.pic("current", 20)

    def pic(self, name, value, anchor=0):
        image = Image.new("RGB", (6, 3), (anchor,) * 3)
        image.paste((value,) * 3, (0, 0, 3, 3))
        image.save(self.root / (name + ".png"))

    def compare(self, direction=1):
        return device.compare(self.root, self.cfg, self.root / "before.png", True, direction)

    def test_residual(self):
        self.assertEqual(self.compare()["当前距冻结稿 MAE"], 10)
        with Image.open(self.root / "diff.png") as im:
            self.assertEqual(im.getpixel((1, 1)), (40,) * 3)

    def test_wrong_photo(self):
        self.pic("current", 20, 10)
        with self.assertRaisesRegex(ValueError, "wrong sample"):
            self.compare()

    def test_wrong_geometry(self):
        Image.new("RGB", (7, 3)).save(self.root / "current.png")
        with self.assertRaisesRegex(ValueError, "viewport"):
            self.compare()

    def test_stale(self):
        self.pic("current", 10)
        with self.assertRaisesRegex(ValueError, "unchanged"):
            self.compare()

    def test_reverse(self):
        with self.assertRaisesRegex(ValueError, "opposite"):
            self.compare(-1)

    def test_invalid_roi(self):
        self.cfg["roi"][0] = -1
        with self.assertRaisesRegex(ValueError, "ROI"):
            self.compare()

    def test_unsafe_scale(self):
        with self.assertRaisesRegex(ValueError, "scale"):
            home.values(1.4)

    def test_wrong_nonce(self):
        with self.assertRaisesRegex(ValueError, "receipt"):
            home.verify_row(dict(id="old"), {}, "new", 1.12)

    def test_stale_gpu(self):
        def stats(draw, queue, complete):
            row = [0] * 24
            row[8], row[13], row[17], row[20] = draw, queue, complete, complete
            return ",".join(map(str, row))

        self.assertFalse(home.frame_done(stats(1, 4, 6), 5))
        self.assertFalse(home.frame_done(stats(3, 7, 2**63 - 1), 5))
        self.assertTrue(home.frame_done(stats(3, 7, 9), 5))

    def test_wrong_decoded_bytes(self):
        t = dict(
            component="home_glass",
            page=1,
            record="r",
            plan="p",
            w=2,
            h=3,
            stored="expected",
            panel=2,
        )
        row = dict(
            id="k",
            component="home_glass",
            path="AGSL",
            page="1",
            record="r",
            plan="p",
            w="2",
            h="3",
            hash="other",
        )
        with self.assertRaisesRegex(ValueError, "sample"):
            home.verify_row(row, t, "k", 1.0)

    def test_no_handset(self):
        with self.assertRaisesRegex(ValueError, "AVD"):
            device.Device(dict(self.cfg, serial="phone"))

    def test_prod_symbol_guard(self):
        if not stage_home.SOURCE.exists():
            self.skipTest("requires Android checkout")
        for f in (stage_home.SOURCE, stage_home.HERO):
            (self.root / f).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(f, self.root / f)
        stage_home.inject(self.root)
        self.assertIn("program.setR3Light(applied)", (self.root / stage_home.SOURCE).read_text())
        self.assertIn("receipt.bitmap !== planBitmap", (self.root / stage_home.HERO).read_text())
        self.assertFalse((self.root / "app/src/release").exists())
        with self.assertRaisesRegex(ValueError, "symbol"):
            stage_home.inject(self.root)

    def test_launcher(self):
        phone = device.Device(self.cfg)
        cfg = dict(activity="example.MainActivity")
        with patch.object(phone, "shell", return_value="Status: ok") as shell, patch("device.mark"):
            phone.launch(cfg, self.root, False)
            self.assertIn("android.intent.category.LAUNCHER", shell.call_args.args[0])
            self.assertNotIn("visual_dev", shell.call_args.args[0])

    def test_session(self):
        def run(name, mode, value, scale=None):
            out = self.root / name
            out.mkdir()
            self.pic("input", value)
            fake.snap.side_effect = lambda p: shutil.copy(self.root / "input.png", p)
            with patch.dict(os.environ, PILOT_OUT=str(out), PILOT_SCENE="D", PILOT_MODE=mode):
                device.capture(self.config, scale)

        with patch("device.Device") as cls, patch.dict(os.environ, HOME=str(self.root)):
            fake = cls.return_value
            fake.serial = "emulator-5554"
            fake.identity.return_value = ["boot1"]
            fake.foreground.return_value = "100"
            adapter = unittest.mock.Mock()
            adapter.values.side_effect = float
            adapter.wait_draw.return_value = "fake"
            fake.install.return_value = "hash"
            for obj in (
                patch("device.adapter_for", return_value=adapter),
                patch("device.checked_apk"),
                patch("device.check_lease"),
                patch("device.subprocess.check_output", return_value="f" * 40),
            ):
                obj.start()
                self.addCleanup(obj.stop)
            cohort = device.fingerprint(
                [["boot1"], self.cfg, device.digest(self.root / "reference.png")]
            )
            visual.write(self.root / "prepared-D.json", dict(cohort=cohort))
            run("a", "baseline", 10)
            run("b", "trial", 10)
            run("c", "hot", 20, 1.12)
            run("d", "hot", 10, 1.0)
            self.assertEqual(visual.read(self.root / "d/meta.json")["metrics"]["较上帧变化"], 10)
            fake.foreground.return_value = "200"
            with self.assertRaisesRegex(ValueError, "trial"):
                run("e", "hot", 20, 1.12)
            fake.identity.return_value = ["boot2"]
            with self.assertRaisesRegex(ValueError, "prepare"):
                run("f", "hot", 20, 1.12)

    def test_timing(self):
        with patch.object(visual, "root", self.root), contextlib.redirect_stdout(io.StringIO()):
            for i in range(10):
                d = self.root / str(i)
                d.mkdir()
                visual.write(
                    d / "result.json",
                    dict(
                        id=str(i),
                        start_utc=str(i),
                        mode="hot",
                        scene="D",
                        visible_ms=4000,
                        status="OK",
                        profile="mock",
                        sample="D",
                        path="mock",
                    ),
                )
            visual.summarize()
            self.assertEqual(visual.read(self.root / "summary.json")[0]["decision"], "TIME_ONLY_OK")
            bad = self.root / "x"
            bad.mkdir()
            visual.write(
                bad / "result.json", dict(start_utc="x", mode="hot", scene="D", status="NO_ACK")
            )
            visual.summarize()
            self.assertEqual(visual.read(self.root / "summary.json")[0]["decision"], "MISS")

    @unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "requires FFmpeg")
    def test_frames(self):
        clip = self.root / "mock.mp4"
        subprocess.run(
            [
                "ffmpeg",
                "-v",
                "error",
                "-f",
                "lavfi",
                "-i",
                "color=size=32x32:rate=10",
                "-t",
                "0.5",
                "-c:v",
                "mpeg4",
                str(clip),
            ],
            check=True,
        )
        motion.extract(clip, self.root / "frames", 1, 3)
        index = visual.read(self.root / "frames/keyframes.json")
        self.assertEqual([float(f["pts_seconds"]) for f in index["frames"]], [0.1, 0.2, 0.3])
        self.assertIsNone(index["first_divergence"])


if __name__ == "__main__":
    unittest.main()
