import csv
import tempfile
import unittest
from pathlib import Path

from scripts import yujian_v24_selftest as ledger


class SelfTestLedgerTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.cases = ledger.catalog()

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.path = Path(tmp.name) / "cases.csv"
        ledger.init(self.path, self.cases)
        with self.path.open(encoding="utf-8-sig", newline="") as f:
            self.rows = list(csv.reader(f))

    def validate(self):
        with self.path.open("w", encoding="utf-8-sig", newline="") as f:
            csv.writer(f).writerows(self.rows)
        return ledger.check(self.path, self.cases)

    def record(self, status="PASS"):
        self.rows[1][4:] = [status, "EMULATOR", "a"*40, "b"*64,
                            "test-avd", "run-1", "test observation", "trace.txt"]

    def test_frozen_visual_cases(self):
        for i in range(1, 17):
            self.assertIn("R20.5", self.cases[f"R205-{i:02}"][1])
        self.assertIn("扇区", self.cases["R205-15"][3])
        self.assertIn("540ms", self.cases["R205-16"][3])
        self.assertIn("830ms", self.cases["R8-19"][3])
        self.assertIn("河床", self.cases["R205-04"][3])

    def test_scope_and_overrides(self):
        self.assertEqual(len(self.cases), 296)
        self.assertIn("36/52/64/0", self.cases["R8-19"][3])
        self.assertIn("保守", self.cases["R8-25"][2])
        self.assertIn("R14", self.cases["P5-16"][1])
        self.assertIn("R20.5", self.cases["X-16"][1])
        self.assertTrue(all(row[4] == "NOT_RUN" for row in self.rows[1:]))
        self.assertEqual(0, self.validate())
        with self.assertRaises(FileExistsError):
            ledger.init(self.path, self.cases)

    def test_missing_duplicate_and_edited_cases(self):
        last = self.rows.pop()
        with self.assertRaises(ValueError):
            self.validate()
        self.rows.append(self.rows[1])
        with self.assertRaises(ValueError):
            self.validate()
        self.rows[-1] = last
        last[3] = "changed"
        with self.assertRaises(ValueError):
            self.validate()

    def test_runtime_provenance_and_local_evidence(self):
        self.record()
        with self.assertRaises(ValueError):
            self.validate()
        trace = self.path.with_name("trace.txt")
        trace.write_text("synthetic test fixture", encoding="utf-8")
        self.assertEqual(0, self.validate())
        for column, invalid in [(4, "DEVICE_PASS"), (6, "short"), (7, ""), (8, ""),
                                (9, ""), (10, ""), (11, "cases.csv"), (11, str(trace))]:
            with self.subTest(column=column), self.assertRaises(ValueError):
                self.record()
                self.rows[1][column] = invalid
                self.validate()

    def test_failures_and_mixed_runs(self):
        self.record("VISUAL_FAIL")
        self.path.with_name("trace.txt").write_text("fixture", encoding="utf-8")
        self.assertEqual(1, self.validate())
        self.rows[2][4:] = self.rows[1][4:]
        self.rows[2][9] = "run-2"
        with self.assertRaises(ValueError):
            self.validate()

    def test_blockers_need_reasons(self):
        self.rows[1][4] = "NOT_REACHED"
        with self.assertRaises(ValueError):
            self.validate()
        self.rows[1][10] = "blocked by case X-01"
        self.assertEqual(0, self.validate())
