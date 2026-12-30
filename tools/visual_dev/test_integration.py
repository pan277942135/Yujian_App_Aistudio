"""Negative paths and timing checks, independent of any user images."""

import struct
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch

import device
import imaging
import motion
import report
import session
import visual
from adapters import home
from PIL import Image

import build


class Integration(unittest.TestCase):
    def test_registration_and_mask(self):
        im = Image.new("RGB", (40, 80))
        self.assertEqual(imaging.register(im, [0, 0, 20, 40], 30, [50, 75], 10).size, (50, 75))
        with self.assertRaisesRegex(ValueError, "clipped"):
            imaging.register(im, [0, 0, 20, 40], 30, [50, 65], 10)
        mask = imaging.mask_for(im, dict(include=[[1, 1, 12, 21]], exclude=[[2, 2, 4, 4]]))
        self.assertEqual([mask.getpixel((i, i)) for i in range(4)], [0, 255, 0, 0])

    def test_raw_transport(self):
        src = struct.pack("<4I4B", 1, 1, 1, 1, 10, 20, 30, 255)
        self.assertEqual(device.raw_screen(src).getpixel((0, 0)), (10, 20, 30, 255))
        for invalid in [src[:-1], src + b"0", src[:12] + bytes(4) + src[16:]]:
            with self.assertRaises(ValueError):
                device.raw_screen(invalid)

    def test_bad_inputs(self):
        for v in [float("nan"), float("inf"), 0.749, 1.251, True]:
            with self.assertRaises(ValueError):
                home.values(v)
        for task in ["clean", "publish", ":app:assembleRelease", "--no-daemon"]:
            with self.assertRaises(ValueError):
                build.build(None, dict(gradle_args=[task]), None)

    def test_source_rollback(self):
        with (
            TemporaryDirectory() as d,
            patch.object(home, "verify_source", return_value=Path(d)),
            patch.object(home, "mark"),
        ):
            f = Path(d) / home.SOURCE
            f.parent.mkdir(parents=True)
            original = "val factor = pilot?.scale ?: 1.00f"
            f.write_text(original)
            with self.assertRaises(TimeoutError):
                with home.edit(dict(source="source"), 1.18, Path(d)):
                    self.assertIn("1.18f", f.read_text())
                    raise TimeoutError()
            self.assertEqual(f.read_text(), original)

    def test_expired_lease(self):
        with TemporaryDirectory() as d, patch.object(session, "birth", return_value="new"):
            root = Path(d)
            phone = device.Device(dict(serial="emulator-5554", package="org.example"))
            visual.write(
                root / "lease.json", dict(serial=phone.serial, identity=[], pid=1, born="old")
            )
            with self.assertRaisesRegex(RuntimeError, "lease"):
                session.check_lease(root, phone, [])

    def test_motion_pts(self):
        with TemporaryDirectory() as d:
            path = Path(d) / "test.csv"
            path.write_text(
                "frame,pts_ms,u,v,u_ref,v_ref\n0,0,0,0,0,0\n1,100,.2,0,0,0\n2,200,0,0,0,0\n"
            )
            rows = [dict(frame=i, pts_seconds=i / 10) for i in range(3)]
            result = motion.analyze(path, rows, 0.1)
            self.assertEqual(result["first_divergence"], 1)
            self.assertEqual(result["reversals_u"], [2])
            self.assertEqual(result["final_drift"], 0)
            rows[1]["pts_seconds"] = 0.25
            with self.assertRaisesRegex(ValueError, "PTS"):
                motion.analyze(path, rows, 0.1)

    def test_breakeven(self):
        def row(ms, new=1.2):
            return dict(old=1, new=new, visible_ms=ms)

        self.assertEqual(
            report.matched_savings([row(100), row(120)], [row(10)], 201)["breakeven"], 3
        )
        self.assertIsNone(report.matched_savings([row(100)], [row(101)], 10)["breakeven"])
        self.assertFalse(report.matched_savings([row(100, 0.8)], [row(10)], 1))

    def test_missing_motion(self):
        with TemporaryDirectory() as d:
            path = Path(d) / "test.csv"
            path.write_text(
                "frame,pts_ms,u,v,u_ref,v_ref,flags\n0,0,,,0,0,OCCLUDED\n1,100,.2,0,0,0,\n"
            )
            rows = [dict(frame=i, pts_seconds=i / 10) for i in range(2)]
            result = motion.analyze(path, rows, 0.1)
            self.assertIsNone(result["first_divergence"])
            self.assertIsNone(result["final_drift"])
            self.assertEqual(result["missing_frames"], [0])
            self.assertEqual(result["first_observed_divergence"], 1)

    def test_signature_rejected(self):
        with (
            patch.dict("os.environ", ANDROID_HOME="/not-a-real-sdk"),
            patch(
                "build.subprocess.check_output", return_value="certificate SHA-256 digest: other"
            ),
        ):
            with self.assertRaisesRegex(ValueError, "signer"):
                build.verify("test.apk", dict(cert_sha256="0" * 64))

    def test_prime_isolated(self):
        import os

        import prime

        with TemporaryDirectory() as d, patch.dict(os.environ):
            root = Path(d)
            apk = root / "debug.apk"
            apk.write_bytes(b"host fixture")
            cfg = dict(scene="fake", source="a" * 40, reference="freeze.png")
            with (
                patch("prime.adapter_for"),
                patch("prime.subprocess.check_output", side_effect=[cfg["source"], ""]),
                patch("build.build", return_value=apk) as assemble,
                patch("build.verify"),
                patch("builtins.print"),
            ):
                prime.prime(cfg, root / "src.json", root)
            pinned = visual.read(root / "packages-fake/scene.json")
            self.assertEqual(assemble.call_count, 2)
            for name in ("ordinary", "probe"):
                self.assertNotEqual(device.checked_apk(pinned, name), apk)
            Path(pinned["ordinary"]["path"]).write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "wrong ordinary"):
                device.checked_apk(pinned, "ordinary")
