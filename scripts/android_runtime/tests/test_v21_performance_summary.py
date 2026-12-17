#!/usr/bin/env python3
"""Small deterministic tests for V2.1 performance sample reporting."""

from __future__ import annotations

import importlib.util
from pathlib import Path
import unittest


SCRIPT = Path(__file__).resolve().parents[1] / "verify_v21_production_runtime_evidence.py"
SPEC = importlib.util.spec_from_file_location("v21_runtime_evidence", SCRIPT)
assert SPEC is not None and SPEC.loader is not None
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class V21PerformanceSummaryTest(unittest.TestCase):
    def test_one_simulator_run_is_reported_without_false_percentiles(self) -> None:
        summary = MODULE.percentile_summary([6_245])
        self.assertEqual("INSUFFICIENT_SAMPLE_COUNT", summary["status"])
        self.assertEqual(1, summary["sampleCount"])
        self.assertIsNone(summary["p50Ms"])
        self.assertIsNone(summary["p90Ms"])
        self.assertIsNone(summary["p95Ms"])

    def test_twenty_independent_runs_use_nearest_rank_percentiles(self) -> None:
        summary = MODULE.percentile_summary(list(range(1, 21)))
        self.assertEqual("QUALIFIED", summary["status"])
        self.assertEqual(20, summary["sampleCount"])
        self.assertEqual(10, summary["p50Ms"])
        self.assertEqual(18, summary["p90Ms"])
        self.assertEqual(19, summary["p95Ms"])

    def test_negative_or_non_integer_duration_is_rejected(self) -> None:
        for samples in ([-1], [1.5], [True]):
            with self.subTest(samples=samples), self.assertRaises(ValueError):
                MODULE.percentile_summary(samples)


if __name__ == "__main__":
    unittest.main(verbosity=2)
