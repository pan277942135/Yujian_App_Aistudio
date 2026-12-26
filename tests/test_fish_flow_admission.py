"""Exercise actual Git ancestry, changed paths and the Main-owned CI routing."""
import json
import subprocess
import tempfile
import unittest
from pathlib import Path

import yaml
from scripts.validate_control_plane_admission import (
    FISH_BRANCH, FISH_TASK, fish_development_base,
)

ROOT = Path(__file__).resolve().parents[1]
AUTH_FILE = "harness/task_authorizations/" + FISH_TASK + ".json"
AUTH = json.loads((ROOT / AUTH_FILE).read_text())
SHARED = "recognition-ui/src/main/java/Example.kt"


class FishFlowTest(unittest.TestCase):
    def test_registry_and_ci(self):
        registry = yaml.safe_load((ROOT / "CONTROL_PLANE_REGISTRY.yaml").read_text())
        entries = registry["admission"]["authorized_task_branches"]
        self.assertEqual(entries.count({"authorization_file": AUTH_FILE}), 1)
        self.assertEqual((AUTH["task_id"], AUTH["branch"]), (FISH_TASK, FISH_BRANCH))
        for name in ["control-plane-admission", "android"]:
            raw = (ROOT / ".github/workflows" / (name + ".yml")).read_text()
            workflow = yaml.load(raw, Loader=yaml.BaseLoader)
            self.assertIn(FISH_BRANCH, workflow["on"]["push"]["branches"])
            if name == "control-plane-admission":
                self.assertIn("YUJIAN_TASK_ID=" + FISH_TASK, raw)

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root, text=True).strip()

    def commit(self, name, value):
        p = self.root / name
        p.parent.mkdir(exist_ok=True, parents=True)
        p.write_text(value)
        self.git("add", name)
        self.git("commit", "-qm", value)
        return self.git("rev-parse", "HEAD")

    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.git("init", "-q", "-b", "main")
        self.git("config", "user.name", "Test")
        self.git("config", "user.email", "test@example.invalid")
        self.start = self.commit("README", "start")
        self.git("checkout", "-qb", FISH_BRANCH)
        self.fish = self.commit(SHARED, "fish")
        self.git("checkout", "-q", "main")

    def test_parallel_ui_then_integration(self):
        ui = self.commit("app/src/main/java/Home.kt", "ui")
        self.assertEqual((self.start, None), fish_development_base(self.root, AUTH, ui, self.fish, False))
        self.assertEqual((None, "MAIN_ADVANCED_CANDIDATE_REQUIRES_SYNC"),
                         fish_development_base(self.root, AUTH, ui, self.fish, True))
        self.git("checkout", "-q", FISH_BRANCH)
        self.git("merge", "-q", "--no-edit", "main")
        self.assertEqual((ui, None), fish_development_base(self.root, AUTH, ui, "HEAD", True))

    def test_shared_file_blocks_even_during_development(self):
        main = self.commit(SHARED, "conflict")
        self.assertIn("SHARED_FILE", fish_development_base(self.root, AUTH, main, self.fish, False)[1])

    def test_forbidden_changes(self):
        self.git("checkout", "-q", FISH_BRANCH)
        for path in ["app/src/main/java/Home.kt", "WORK_EXECUTION_STATE.json", ".github/workflows/android.yml"]:
            with self.subTest(path=path):
                self.git("checkout", "-q", "--detach", self.fish)
                head = self.commit(path, "unauthorized")
                self.assertIn("OUT_OF_SCOPE", fish_development_base(self.root, AUTH, self.start, head, False)[1])
