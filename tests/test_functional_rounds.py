"""Regression tests for bounded, full-scope emulator sweeps. No AVD required."""
import json
import unittest
from scripts.check_functional_rounds import digest, evaluate, unique

POLICY = dict(default_max_rounds=3, max_stagnant_comparisons=2, attempt_limit=3)


def fixture(*runs, limit=None):
    plan = dict(task="demo", scope="journal", cases={"a": "open", "b": "return"})
    if limit is not None:
        plan.update(max_rounds=limit, override_ref="signed task")
    data = dict(plan=plan, rounds=[], issues={})
    for i, pair in enumerate(runs, 1):
        results = {}
        for cid, status in zip(("a", "b"), pair):
            item = dict(evidence="log", status="PASS")
            if status == "-":
                item.update(status="BLOCKED", reason="dependency")
            elif status:
                item.update(status="FAIL", issues=[status])
                data["issues"][status] = dict(
                    priority="P1", symptom=status, steps="tap", expected="open",
                    actual="blank", location="screen", cause="HYPOTHESIS",
                    analysis="lifecycle", first_evidence="log")
            results[cid] = item
        data["rounds"].append(dict(
            round=i, plan_sha256=digest(dict(plan, max_rounds=plan.get("max_rounds", 3))),
            source_sha=str(i)*40, apk_sha256=str(i)*64, emulator="API36",
            changes="batch", run_ref=str(i), results=results))
    return data


class FunctionalRounds(unittest.TestCase):
    def test_clear_on_last_round(self):
        result = evaluate(fixture(("x", "y"), ("x", ""), ("", "")), POLICY)
        self.assertEqual(result["decision"], "FUNCTIONAL_PASS")
        self.assertEqual([h["open_count"] for h in result["history"]], [2, 1, 0])

    def test_partial_retest_or_changed_plan_rejected(self):
        for change in ("drop", "edit"):
            ledger = fixture(("x", ""), ("", ""))
            if change == "drop":
                del ledger["rounds"][1]["results"]["b"]
            else:
                ledger["plan"]["cases"]["a"] = "skip"
            with self.assertRaises(ValueError):
                evaluate(ledger, POLICY)

    def test_cannot_skip_failed_case_to_claim_progress(self):
        result = evaluate(fixture(("x", "x"), ("", "-")), POLICY)
        self.assertTrue(result["human_required"])
        self.assertEqual(result["history"][-1]["open_ids"], ["x"])
        self.assertIn("INCOMPLETE_COVERAGE", result["reasons"])

    def test_limit_override_and_resume(self):
        ledger = fixture(("x", ""), limit=1)
        self.assertEqual(evaluate(ledger, POLICY)["reasons"], ["ROUND_LIMIT"])
        with self.assertRaises(ValueError):
            evaluate(fixture(("x", ""), ("", ""), limit=1), POLICY)
        for n in (0, True, -1):
            with self.assertRaises(ValueError):
                evaluate(fixture(limit=n), POLICY)

    def test_no_decrease_and_reopen(self):
        result = evaluate(fixture("xy", "yz", "zx", limit=6), POLICY)
        self.assertEqual(result["reasons"], ["NO_DECREASE"])
        self.assertEqual(result["history"][-1]["reopened"], ["x"])

    def test_per_issue_limit_beats_larger_round_budget(self):
        result = evaluate(fixture("xy", ("x", ""), ("x", ""), limit=5), POLICY)
        self.assertEqual(result["reasons"], ["FAILURE_BUDGET"])

    def test_invalid_or_ambiguous(self):
        with self.assertRaises(ValueError):
            json.loads('{"a":1,"a":2}', object_pairs_hook=unique)
        ledger = fixture("xy")
        ledger["issues"]["y"]["symptom"] = "x"
        with self.assertRaises(ValueError):
            evaluate(ledger, POLICY)

    def test_initial_and_batch(self):
        self.assertEqual(evaluate(fixture(), POLICY)["decision"], "RUN_FULL")
        self.assertEqual(evaluate(fixture("xy"), POLICY)["decision"], "BATCH_FIX_RETEST_ALL")

    def test_stops_early_on_external_failure_gate(self):
        ledger = fixture("xy")
        ledger["rounds"][0]["stop_reason"] = "FIRST_FAILURE_GATE"
        self.assertEqual(evaluate(ledger, POLICY)["decision"], "JOINT_DIAGNOSIS")

    def test_no_runtime_or_reused_evidence(self):
        ledger = fixture(("-", ""))
        ledger["rounds"][0]["results"]["a"]["status"] = "NOT_RUN"
        self.assertNotEqual(evaluate(ledger, POLICY)["decision"], "FUNCTIONAL_PASS")
        ledger = fixture("xy", ("", ""))
        ledger["rounds"][1]["run_ref"] = ledger["rounds"][0]["run_ref"]
        with self.assertRaises(ValueError):
            evaluate(ledger, POLICY)

    def test_evidence_and_provenance_required(self):
        for key in ("apk_sha256", "source_sha", "emulator"):
            ledger = fixture(("", ""))
            ledger["rounds"][0][key] = ""
            with self.assertRaises(ValueError):
                evaluate(ledger, POLICY)
        ledger = fixture(("", ""))
        del ledger["rounds"][0]["results"]["a"]["evidence"]
        with self.assertRaises(ValueError):
            evaluate(ledger, POLICY)

    def test_frozen_history_has_independent_three_round_stop(self):
        scope = dict(task="YJ_MAIN_GLOW_HOME_ALL_R2_20261227",
                     scope="MAIN_GLOW_R1_HOME_R3_SHUTTER_A_APP_R2",
                     reference="OWNER_20261227_FULL_RETEST",
                     rule="THREE_ROUND_STOP", max_rounds=3)
        policy = dict(POLICY, task_sweep_override=scope)
        ledger = fixture("xx", "xx", "xx", ("", ""), limit="UNLIMITED_DISTINCT_FIX_BATCHES")
        plan = ledger["plan"]
        plan.update(task=scope["task"], scope=scope["scope"], override_ref=scope["reference"])
        scope["frozen_plan_sha256"] = digest(plan)
        for i, run in enumerate(ledger["rounds"]):
            run.update(plan_sha256=digest(plan), diagnosis="first frame",
                       hypothesis=str(i), fix_evidence="trace")
        with self.assertRaisesRegex(ValueError, "cannot append"):
            evaluate(ledger, policy)
        ledger["rounds"].pop()
        report = evaluate(ledger, policy)
        self.assertEqual(report["max_rounds"], 3)
        self.assertEqual(report["remaining"], 0)
        self.assertIn("ROUND_LIMIT", report["reasons"])
        self.assertEqual(report["decision"], "JOINT_DIAGNOSIS")
        with self.assertRaises(ValueError):
            evaluate(ledger, POLICY)
        last = ledger["rounds"][-1]
        last.update(results=fixture(("", ""))["rounds"][0]["results"])
        self.assertEqual(evaluate(ledger, policy)["decision"], "FUNCTIONAL_PASS")
        last["stop_reason"] = "SAFETY"
        self.assertTrue(evaluate(ledger, policy)["human_required"])
        last["apk_sha256"] = ledger["rounds"][0]["apk_sha256"]
        with self.assertRaises(ValueError):
            evaluate(ledger, policy)
        plan["max_rounds"] = 4
        with self.assertRaisesRegex(ValueError, "changed frozen"):
            evaluate(ledger, policy)
