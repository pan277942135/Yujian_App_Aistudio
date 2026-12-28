import copy
import hashlib
import json
import unittest

from check_functional_rounds import digest, evaluate


class RoundRecoveryTest(unittest.TestCase):
    def setUp(self):
        plan = dict(task="fixture", scope="one", cases={"A": "exercise"})
        issue = dict.fromkeys("priority symptom steps expected actual location first_evidence analysis".split(), "x")
        issue.update(cause="PARTIAL")
        row = dict(round=1, source_sha="a"*40, apk_sha256="b"*64, emulator="sim",
                   plan_sha256=digest(dict(plan, max_rounds=3)), run_ref="1", stop_reason="PHOTO",
                   results={"A": dict(status="FAIL", evidence="readback", issues=["X"])})
        self.data = dict(plan=plan, issues={"X": issue}, rounds=[row])
        h = hashlib.sha256((json.dumps(self.data, indent=2)+"\n").encode()).hexdigest()
        self.policy = dict(default_max_rounds=3, max_stagnant_comparisons=2, attempt_limit=3,
                           approved_recovery=dict(task="fixture", decision="owner", remaining=2,
                                                  stop_reason="PHOTO", ledger_sha256=h))
        self.next = dict(copy.deepcopy(row), changes="fix", round=2, run_ref="2")
        del self.next["stop_reason"]

    def test_requires_decision_and_exact_history(self):
        self.data["rounds"].append(self.next)
        with self.assertRaises(ValueError):
            evaluate(self.data, self.policy)
        self.data["recovery"] = dict(self.policy["approved_recovery"])
        for field in ("decision", "task", "remaining", "ledger_sha256", "stop_reason"):
            bad = copy.deepcopy(self.data)
            bad["recovery"][field] = "changed"
            with self.assertRaises(ValueError):
                evaluate(bad, self.policy)
        self.data["rounds"][0]["run_ref"] = "different"
        with self.assertRaises(ValueError):
            evaluate(self.data, self.policy)

    def test_history_and_limits_survive(self):
        self.data["recovery"] = self.policy["approved_recovery"]
        self.assertEqual(evaluate(self.data, self.policy)["remaining"], 2)
        self.data["rounds"].append(self.next)
        self.assertEqual(evaluate(self.data, self.policy)["remaining"], 1)
        self.data["rounds"].append(dict(self.next, round=3, run_ref="3"))
        report = evaluate(self.data, self.policy)
        self.assertIn("FAILURE_BUDGET", report["reasons"])
        self.assertIn("ROUND_LIMIT", report["reasons"])
        self.data["rounds"].append(dict(self.next, round=4, run_ref="4"))
        with self.assertRaises(ValueError):
            evaluate(self.data, self.policy)
