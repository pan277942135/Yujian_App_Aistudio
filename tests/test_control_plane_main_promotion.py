"""Check Main-only product admission and direct Mainline commit policy."""
import importlib.util
import os
import sys
import tempfile
import unittest
import yaml
from pathlib import Path
from unittest import mock

SOURCE = Path(__file__).resolve().parents[1] / "scripts/validate_control_plane_admission.py"
spec = importlib.util.spec_from_file_location("yujian_admission", SOURCE)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class MainPromotionAdmissionTest(unittest.TestCase):
    def call(self, *, event, base="main", branch="control/baseline-proposal",
             static_pass=True, state_present=True):
        def static_gate(label, args):
            if label == "FEATURE_MATRIX":
                return static_pass
            return True
        env = {"GITHUB_EVENT_NAME": event, "GITHUB_BASE_REF": base}
        with mock.patch.dict(os.environ, env, clear=True), \
             mock.patch.object(module, "branch_name", return_value=branch), \
             mock.patch.object(module, "run", side_effect=static_gate) as gates, \
             mock.patch.object(module, "validate_main_owned_state", return_value=state_present) as state, \
             mock.patch.object(sys, "argv", ["validator", "--no-fetch-main"]):
            rc = module.main()
        return rc, [c.args[0] for c in gates.call_args_list], state.called

    def test_control_plane_pr_to_main_is_rejected(self):
        rc, names, state_checked = self.call(event="pull_request", base="main")
        self.assertEqual(1, rc)
        self.assertEqual(["PYTHON_SYNTAX", "CONTROL_PLANE_REGISTRY", "FEATURE_MATRIX",
                          "PHASE_TASK_STATE_MACHINE", "UNIFIED_CONTRACT"], names)
        self.assertFalse(state_checked)

    def test_product_pr_to_main_is_rejected(self):
        rc, names, state_checked = self.call(
            event="pull_request", base="main", branch="fix/example")
        self.assertEqual(1, rc)
        self.assertEqual(["PYTHON_SYNTAX", "CONTROL_PLANE_REGISTRY", "FEATURE_MATRIX",
                          "PHASE_TASK_STATE_MACHINE", "UNIFIED_CONTRACT"], names)
        self.assertFalse(state_checked)

    def test_product_branch_push_is_rejected(self):
        rc, names, state_checked = self.call(event="push", base="", branch="fix/example")
        self.assertEqual(1, rc)
        self.assertEqual(["PYTHON_SYNTAX", "CONTROL_PLANE_REGISTRY", "FEATURE_MATRIX",
                          "PHASE_TASK_STATE_MACHINE", "UNIFIED_CONTRACT"], names)
        self.assertFalse(state_checked)

    def test_main_push_validates_main_owned_state_and_both_state_files(self):
        rc, names, state_checked = self.call(event="push", base="", branch="main")
        self.assertEqual(0, rc)
        self.assertTrue(state_checked)
        self.assertEqual(["PYTHON_SYNTAX", "CONTROL_PLANE_REGISTRY", "FEATURE_MATRIX",
                          "PHASE_TASK_STATE_MACHINE", "UNIFIED_CONTRACT",
                          "PROJECT_MASTER_STATE", "WORK_EXECUTION_STATE"], names)

    def test_main_push_fails_when_main_owned_state_is_missing(self):
        rc, _, state_checked = self.call(
            event="push", base="", branch="main", state_present=False)
        self.assertEqual(1, rc)
        self.assertTrue(state_checked)

    def test_control_plane_branch_is_read_only(self):
        rc, names, state_checked = self.call(event="push", base="", branch="control/rules")
        self.assertEqual(1, rc)
        self.assertEqual(["PYTHON_SYNTAX", "CONTROL_PLANE_REGISTRY", "FEATURE_MATRIX",
                          "PHASE_TASK_STATE_MACHINE", "UNIFIED_CONTRACT"], names)
        self.assertFalse(state_checked)

    def test_exact_authorized_task_branch_runs_branch_gate_not_main_state(self):
        branch = "codex/yujian-orb-v21-final"
        with mock.patch.dict(os.environ, {
            "GITHUB_EVENT_NAME": "push",
            "YUJIAN_TASK_ID": "YUJIAN_ORB_V21",
        }, clear=True), \
             mock.patch.object(module, "branch_name", return_value=branch), \
             mock.patch.object(module, "run", return_value=True) as gates, \
             mock.patch.object(module, "validate_task_branch", return_value=(True, "TASK_BRANCH_ADMISSION=PASS")) as task_gate, \
             mock.patch.object(module, "validate_main_owned_state") as state, \
             mock.patch.object(sys, "argv", ["validator", "--no-fetch-main", "--task-id", "YUJIAN_ORB_V21"]):
            rc = module.main()
        self.assertEqual(0, rc)
        self.assertEqual("YUJIAN_ORB_V21", task_gate.call_args.args[1])
        self.assertIn("CONTROL_PLANE_SYNC", [call.args[0] for call in gates.call_args_list])
        self.assertFalse(state.called)

    def test_real_main_state_presence_requires_both_files(self):
        with tempfile.TemporaryDirectory() as d:
            root = Path(d)
            with mock.patch.object(module, "ROOT", root):
                self.assertFalse(module.validate_main_owned_state())
                (root / "PROJECT_MASTER_STATE.yaml").write_text("state: present")
                self.assertFalse(module.validate_main_owned_state())
                (root / "WORK_EXECUTION_STATE.json").write_text("{}")
                self.assertTrue(module.validate_main_owned_state())

    def test_direct_main_commit_policy_keeps_release_gate_separate(self):
        root = Path(__file__).resolve().parents[1]
        machine = yaml.safe_load((root / "harness/PHASE_TASK_STATE_MACHINE.yaml").read_text(encoding="utf-8"))
        registry = yaml.safe_load((root / "CONTROL_PLANE_REGISTRY.yaml").read_text(encoding="utf-8"))
        policy = machine["execution_policy"]
        self.assertIs(policy.get("direct_main_commits_allowed"), True)
        self.assertIs(policy.get("main_commit_requires_green_checks"), True)
        self.assertEqual(
            policy.get("main_commit_policy"),
            "DIRECT_MAIN_COMMIT_AFTER_REQUIRED_EXACT_HEAD_CHECKS; NO_PRODUCT_PR; N009_RESERVED_FOR_RELEASE",
        )
        for key in ("force_push_allowed", "rebase_allowed", "history_rewrite_allowed"):
            self.assertIs(policy.get(key), False)
        gate = registry["mainline_commit_gate"]
        self.assertIs(gate.get("commit_when_checks_pass"), True)
        self.assertIs(gate.get("exact_head_required"), True)
        self.assertEqual(
            gate.get("human_authorization"),
            "WORK_SCOPE_AUTHORIZATION_ALREADY_RECORDED; N009_APPLIES_TO_RELEASE_ONLY",
        )


if __name__ == "__main__":
    unittest.main()
