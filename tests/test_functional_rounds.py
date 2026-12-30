"""Regression tests for scoped verification and historical full sweeps. No AVD required."""
import json
from pathlib import Path
import yaml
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


MACHINE = yaml.safe_load((Path(__file__).resolve().parents[1] /
                          "harness/PHASE_TASK_STATE_MACHINE.yaml").read_text(encoding="utf-8"))
V1 = dict(MACHINE["execution_policy"]["fast_development"],
          attempt_limit=MACHINE["retry_policy"]["maximum_attempts"])


def focused(*runs, tier="D", **changes):
    data = fixture(*runs)
    plan = data["plan"]
    plan["cases"]["c"] = "adjacent"
    plan.update(policy_version="1.0", focus=["F1"], tier=tier,
                roles=dict(a="positive", b="negative", c="adjacent"))
    plan.update(changes)
    for row in data["rounds"]:
        row["results"]["c"] = dict(status="PASS", evidence="return case")
        row.update(plan_sha256=evaluate(dict(data, rounds=[]), V1)["plan_sha256"],
                   diagnosis="cause", hypothesis="fix", fix_evidence="diff")
        if tier == "A":
            del row["apk_sha256"], row["emulator"]
            row.update(host_ref="module tests")
        else:
            row.update(device=row.pop("emulator"), real_entry_ref="production entry")
        if tier == "B":
            row.update(baseline_ref="prototype", before_ref="old", after_ref="new")
        if tier == "C":
            row.update(clip_ref="clip", keyframes_ref="frames")
    return data


class ScopedVerification(unittest.TestCase):
    def test_host_needs_no_avd_and_never_grants_release(self):
        data = focused(("", ""), tier="A")
        report = evaluate(data, V1)
        self.assertEqual(report["decision"], "HOST_PASS")
        self.assertFalse(report["release_authorized"])
        del data["rounds"][0]["host_ref"]
        with self.assertRaises(ValueError):
            evaluate(data, V1)

    def test_real_entry_and_visual_evidence(self):
        for tier, keys in (("B", ["baseline_ref", "before_ref", "after_ref"]),
                           ("C", ["clip_ref", "keyframes_ref"]), ("D", [])):
            for key in keys + ["device", "apk_sha256", "real_entry_ref"]:
                with self.subTest(tier=tier, key=key):
                    data = focused(("", ""), tier=tier)
                    self.assertEqual(evaluate(data, V1)["decision"], "SCOPED_PASS")
                    del data["rounds"][0][key]
                    with self.assertRaises((KeyError, ValueError)):
                        evaluate(data, V1)

    def test_no_implicit_full_or_override(self):
        self.assertEqual(evaluate(focused(), V1)["decision"], "RUN_SCOPE")
        for args in (dict(tier="E"), dict(max_rounds=6), dict(backlog={"a": "hide"}),
                     dict(tier="E", authorization_ref="owner", backlog={"x": "hide"}),
                     dict(focus=["1", "2", "3", "4"]), dict(roles={}), dict(policy_version="2"),
                     dict(task=V1["task_sweep_override"]["task"]),
                     dict(task=V1["approved_recovery"]["task"])):
            with self.assertRaises(ValueError):
                evaluate(focused(**args), V1)
        data = focused(("x", ""), tier="E", authorization_ref="owner")
        self.assertEqual(evaluate(data, V1)["reasons"], ["ROUND_LIMIT"])

    def test_historical_exclusions_are_visible_but_separate(self):
        pending = {str(i): "independent freeze" for i in range(1599)}
        report = evaluate(focused(("x", "y"), ("", "y"), ("", ""), backlog=pending), V1)
        self.assertEqual(len(report["backlog"]), 1599)
        self.assertEqual([r["total"] for r in report["history"]], [3]*3)
        self.assertEqual(report["decision"], "SCOPED_PASS")

    def test_unavailable_before_build(self):
        data = focused(("", ""))
        row = data["rounds"][0]
        del row["device"], row["apk_sha256"], row["real_entry_ref"]
        for result in row["results"].values():
            result.update(status="NOT_RUN", reason="no KVM")
        report = evaluate(data, V1)
        self.assertEqual(report["decision"], "PENDING_EVIDENCE")
        self.assertEqual(report["remaining"], 3)
        self.assertEqual(report["attempts"], {})

    def test_missing_retest_does_not_close_or_burn_failure_budget(self):
        data = focused(("x", "x"), ("", "-"))
        report = evaluate(data, V1)
        self.assertEqual(report["decision"], "PENDING_EVIDENCE")
        self.assertEqual(report["attempts"], {"x": 1})
        self.assertEqual(report["history"][-1]["open_ids"], ["x"])
        self.assertEqual(report["history"][-1]["pending_ids"], ["b"])
        self.assertFalse(report["human_required"])

    def test_different_symptoms_do_not_trigger_false_stagnation(self):
        report = evaluate(focused(("x", "-"), ("y", "-"), ("z", "-"),
                                  max_rounds=4, authorization_ref="owner"), V1)
        self.assertEqual(report["decision"], "FIX_SCOPE")
        self.assertEqual(report["history"][-1]["stagnant_comparisons"], 0)

    def test_same_failure_and_history_cap(self):
        report = evaluate(focused(("x", ""), ("x", ""), ("x", ""),
                                  max_rounds=5, authorization_ref="owner"), V1)
        self.assertEqual(report["decision"], "JOINT_DIAGNOSIS")
        self.assertEqual(report["reasons"], ["SAME_SYMPTOM", "FAILURE_BUDGET"])
        inherited = focused(("x", ""), prior_attempts={"x": 2}, history_ref="first failure")
        self.assertIn("FAILURE_BUDGET", evaluate(inherited, V1)["reasons"])

    def test_no_downgrade_or_candidate_reuse(self):
        for change in ("version", "source_sha", "apk_sha256", "digest", "omit"):
            data = focused(("x", ""), ("", ""))
            first, second = data["rounds"]
            if change == "version":
                del data["plan"]["policy_version"]
            elif change == "digest":
                data["plan"]["focus"] = ["F2"]
            elif change == "omit":
                del second["results"]["a"]
            else:
                second[change] = first[change]
            with self.assertRaises(ValueError):
                evaluate(data, V1)

    def test_safety_stop_overrides_clear_or_blocked(self):
        for pair in (("", ""), ("-", "")):
            data = focused(pair)
            data["rounds"][0]["stop_reason"] = "P0_DATA_LOSS"
            self.assertTrue(evaluate(data, V1)["human_required"])
