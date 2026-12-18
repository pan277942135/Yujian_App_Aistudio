"""Regression coverage for the one exact task-scoped product branch exception."""
import hashlib
import importlib.util
import json
import unittest
from pathlib import Path
from unittest import mock

import yaml

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "scripts/validate_control_plane_admission.py"
spec = importlib.util.spec_from_file_location("yujian_task_branch_admission", SOURCE)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

AUTH_PATH = ROOT / "harness/task_authorizations/YUJIAN_ORB_V21.json"
AUTH = json.loads(AUTH_PATH.read_text(encoding="utf-8"))


class TaskBranchPolicyTest(unittest.TestCase):
    def valid(self, **overrides):
        values = {
            "authorization": AUTH,
            "task_id": AUTH["task_id"],
            "branch": AUTH["branch"],
            "claimed_base_main_sha": "b" * 40,
            "candidate_sha": "a" * 40,
            "branch_head_sha": "a" * 40,
            "current_main_sha": "b" * 40,
            "source_on_main": True,
            "source_on_candidate": True,
            "main_on_candidate": True,
            "clean_worktree": True,
            "changed_trusted_paths": [],
        }
        values.update(overrides)
        return module.task_branch_policy_errors(**values)

    def test_exact_task_branch_source_and_head_pass(self):
        self.assertEqual([], self.valid())

    def test_non_authorized_task_is_rejected(self):
        self.assertIn("TASK_ID_NOT_AUTHORIZED", self.valid(task_id="OTHER_TASK"))

    def test_non_authorized_branch_is_rejected(self):
        self.assertIn("BRANCH_NOT_AUTHORIZED", self.valid(branch="codex/other-task"))

    def test_wrong_base_main_sha_is_rejected(self):
        self.assertIn("BASE_MAIN_SHA_MISMATCH", self.valid(claimed_base_main_sha="c" * 40))

    def test_exact_current_main_sha_claim_is_required(self):
        self.assertIn("BASE_MAIN_SHA_MISMATCH", self.valid(claimed_base_main_sha=None))

    def test_wrong_candidate_head_is_rejected(self):
        self.assertIn("CANDIDATE_EXACT_HEAD_MISMATCH", self.valid(branch_head_sha="c" * 40))

    def test_candidate_must_be_the_checked_out_exact_head(self):
        self.assertIn("CANDIDATE_NOT_CHECKED_OUT_EXACTLY", self.valid(checked_out_exact=False))

    def test_main_advance_requires_candidate_sync(self):
        self.assertIn("MAIN_ADVANCED_CANDIDATE_REQUIRES_SYNC", self.valid(main_on_candidate=False))

    def test_invalid_source_lineage_is_rejected(self):
        errors = self.valid(source_on_main=False, source_on_candidate=False)
        self.assertIn("AUTHORIZED_SOURCE_MAIN_NOT_ON_CURRENT_MAIN", errors)
        self.assertIn("AUTHORIZED_SOURCE_MAIN_NOT_IN_CANDIDATE_HISTORY", errors)

    def test_dirty_worktree_is_rejected(self):
        self.assertIn("WORKTREE_NOT_CLEAN", self.valid(clean_worktree=False))

    def test_modified_trusted_validator_is_rejected(self):
        errors = self.valid(changed_trusted_paths=["scripts/validate_control_plane_admission.py"])
        self.assertTrue(any(error.startswith("TRUSTED_CONTROL_PLANE_CHANGED") for error in errors))

    def test_authorization_and_contract_are_indexed_and_hashed(self):
        registry = yaml.safe_load((ROOT / "CONTROL_PLANE_REGISTRY.yaml").read_text(encoding="utf-8"))
        entries = registry["admission"]["authorized_task_branches"]
        self.assertEqual(3, len(entries))
        self.assertIn({"authorization_file": "harness/task_authorizations/YUJIAN_ORB_V21.json"}, entries)
        static = set(registry["canonical_static_control_plane"]["files"])
        self.assertIn("harness/task_authorizations/YUJIAN_ORB_V21.json", static)
        self.assertIn({"authorization_file": "harness/task_authorizations/YUJIAN_KF00_V6.json"}, entries)
        record = json.loads((ROOT / "harness/task_authorizations/YUJIAN_KF00_V6.json").read_text(encoding="utf-8"))
        self.assertEqual((record["task_id"], record["branch"]), ("YUJIAN_KF00_V6", "ui/kf00-fix3-aqua-v6"))
        self.assertIn("harness/task_authorizations/YUJIAN_KF00_V6.json", static)
        self.assertIn(record["contract"]["path"], static)
        self.assertEqual(record["contract"]["sha256"], hashlib.sha256((ROOT / record["contract"]["path"]).read_bytes()).hexdigest())
        self.assertIn({"authorization_file": "harness/task_authorizations/YUJIAN_R1_FIX3_SYNC.json"}, entries)
        record = json.loads((ROOT / "harness/task_authorizations/YUJIAN_R1_FIX3_SYNC.json").read_text(encoding="utf-8"))
        self.assertEqual((record["task_id"], record["branch"]), ("YUJIAN_R1_FIX3_SYNC", "integration/r1-fix3-20261218"))
        self.assertIn("harness/task_authorizations/YUJIAN_R1_FIX3_SYNC.json", static)
        self.assertIn(record["contract"]["path"], static)
        self.assertEqual(record["contract"]["sha256"], hashlib.sha256((ROOT / record["contract"]["path"]).read_bytes()).hexdigest())
        self.assertIn(AUTH["contract"]["path"], static)
        self.assertEqual(AUTH["contract"]["sha256"], hashlib.sha256((ROOT / AUTH["contract"]["path"]).read_bytes()).hexdigest())

    def test_authorization_is_loaded_from_exact_main_commit(self):
        root = Path("/candidate-worktree")
        main_sha = "c" * 40
        registry = {"admission": {"authorized_task_branches": [
            {"authorization_file": "harness/task_authorizations/YUJIAN_ORB_V21.json"},
        ]}}
        with mock.patch.object(module, "git_blob", return_value=json.dumps(AUTH)) as read_blob:
            authorization, error = module._read_task_authorization(root, registry, AUTH["task_id"], main_sha)
        self.assertIsNone(error)
        self.assertEqual(AUTH, authorization)
        read_blob.assert_called_once_with(root, main_sha, "harness/task_authorizations/YUJIAN_ORB_V21.json")

    def test_non_mapping_main_authorization_is_rejected(self):
        registry = {"admission": {"authorized_task_branches": [
            {"authorization_file": "harness/task_authorizations/YUJIAN_ORB_V21.json"},
        ]}}
        with mock.patch.object(module, "git_blob", return_value="[]"):
            authorization, error = module._read_task_authorization(Path("/candidate-worktree"), registry, AUTH["task_id"], "c" * 40)
        self.assertIsNone(authorization)
        self.assertEqual("TASK_AUTHORIZATION_FILE_INVALID", error)


if __name__ == "__main__":
    unittest.main()
