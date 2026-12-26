#!/usr/bin/env python3
"""Single admission entrypoint for Aistudio Main and explicitly authorized task branches."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
from pathlib import Path

import yaml

ROOT = Path(os.environ.get("YUJIAN_REPO_ROOT", Path(__file__).resolve().parents[1])).resolve()
REGISTRY_PATH = ROOT / "CONTROL_PLANE_REGISTRY.yaml"
SHA40 = re.compile(r"^[0-9a-f]{40}$")


def run(label, args):
    print(f"\n=== {label} ===")
    return subprocess.run(args, cwd=ROOT).returncode == 0


def git_value(root: Path, *args: str) -> str | None:
    result = subprocess.run(
        ["git", *args], cwd=root, text=True, capture_output=True, check=False,
    )
    return result.stdout.strip() if result.returncode == 0 else None


def is_ancestor(root: Path, ancestor: str, descendant: str) -> bool:
    return subprocess.run(
        ["git", "merge-base", "--is-ancestor", ancestor, descendant],
        cwd=root, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        check=False,
    ).returncode == 0


def git_blob(root: Path, commit: str, path: str) -> str | None:
    """Read a policy file from an exact Git commit, never from the candidate tree."""
    if not isinstance(path, str) or not path or path.startswith("/") or ".." in Path(path).parts:
        return None
    result = subprocess.run(
        ["git", "show", f"{commit}:{path}"], cwd=root, text=True,
        capture_output=True, check=False,
    )
    return result.stdout if result.returncode == 0 else None


def branch_name():
    event = os.environ.get("GITHUB_EVENT_NAME", "")
    if event == "pull_request":
        return os.environ.get("GITHUB_HEAD_REF") or ""
    return os.environ.get("GITHUB_REF_NAME") or subprocess.check_output(
        ["git", "rev-parse", "--abbrev-ref", "HEAD"], cwd=ROOT, text=True,
    ).strip()


def validate_main_owned_state():
    """Require the canonical dynamic state files on Main."""
    required = ("PROJECT_MASTER_STATE.yaml", "WORK_EXECUTION_STATE.json")
    missing = [path for path in required if not (ROOT / path).is_file()]
    if missing:
        print("MAIN_OWNED_STATE=FAIL missing=" + ",".join(missing), file=sys.stderr)
        return False
    print("MAIN_OWNED_STATE=PRESENT project_and_work_state")
    return True


def task_branch_policy_errors(
    *, authorization: dict, task_id: str | None, branch: str,
    claimed_base_main_sha: str | None, candidate_sha: str | None,
    branch_head_sha: str | None, current_main_sha: str | None,
    source_on_main: bool, source_on_candidate: bool,
    main_on_candidate: bool, clean_worktree: bool,
    changed_trusted_paths: list[str], remote_branch_on_candidate: bool = True,
    checked_out_exact: bool = True,
) -> list[str]:
    """Pure fail-closed policy used by the real branch admission and its tests."""
    errors: list[str] = []
    expected_task = authorization.get("task_id")
    expected_branch = authorization.get("branch")
    source_sha = authorization.get("source_main_sha")
    if not task_id or task_id != expected_task:
        errors.append("TASK_ID_NOT_AUTHORIZED")
    if branch != expected_branch:
        errors.append("BRANCH_NOT_AUTHORIZED")
    if claimed_base_main_sha != current_main_sha:
        errors.append("BASE_MAIN_SHA_MISMATCH")
    if not isinstance(source_sha, str) or not SHA40.fullmatch(source_sha):
        errors.append("AUTHORIZED_SOURCE_MAIN_SHA_INVALID")
    if not isinstance(candidate_sha, str) or not SHA40.fullmatch(candidate_sha):
        errors.append("CANDIDATE_EXACT_HEAD_INVALID")
    if not isinstance(branch_head_sha, str) or not SHA40.fullmatch(branch_head_sha):
        errors.append("BRANCH_EXACT_HEAD_UNAVAILABLE")
    elif candidate_sha != branch_head_sha:
        errors.append("CANDIDATE_EXACT_HEAD_MISMATCH")
    if not isinstance(current_main_sha, str) or not SHA40.fullmatch(current_main_sha):
        errors.append("CURRENT_ORIGIN_MAIN_SHA_UNAVAILABLE")
    if not source_on_main:
        errors.append("AUTHORIZED_SOURCE_MAIN_NOT_ON_CURRENT_MAIN")
    if not source_on_candidate:
        errors.append("AUTHORIZED_SOURCE_MAIN_NOT_IN_CANDIDATE_HISTORY")
    if not main_on_candidate:
        errors.append("MAIN_ADVANCED_CANDIDATE_REQUIRES_SYNC")
    if not remote_branch_on_candidate:
        errors.append("REMOTE_TASK_BRANCH_NOT_ANCESTOR_OF_CANDIDATE")
    if not checked_out_exact:
        errors.append("CANDIDATE_NOT_CHECKED_OUT_EXACTLY")
    if not clean_worktree:
        errors.append("WORKTREE_NOT_CLEAN")
    if changed_trusted_paths:
        errors.append("TRUSTED_CONTROL_PLANE_CHANGED: " + ", ".join(changed_trusted_paths))
    return errors


def _read_task_authorization(root: Path, registry: dict, task_id: str | None,
                            main_sha: str) -> tuple[dict | None, str | None]:
    admission = registry.get("admission")
    if not isinstance(admission, dict):
        return None, "AUTHORIZED_TASK_BRANCH_REGISTRY_INVALID"
    entries = admission.get("authorized_task_branches", [])
    if not isinstance(entries, list):
        return None, "AUTHORIZED_TASK_BRANCH_REGISTRY_INVALID"
    if not task_id:
        return None, "TASK_ID_REQUIRED_FOR_NON_MAIN_BRANCH"
    matches = []
    for entry in entries:
        path_value = entry.get("authorization_file") if isinstance(entry, dict) else entry
        if not isinstance(path_value, str):
            return None, "AUTHORIZED_TASK_BRANCH_ENTRY_INVALID"
        path = Path(path_value)
        if path.is_absolute() or ".." in path.parts:
            return None, "TASK_AUTHORIZATION_FILE_UNAVAILABLE"
        try:
            text = git_blob(root, main_sha, path_value)
            if text is None:
                return None, "TASK_AUTHORIZATION_FILE_UNAVAILABLE"
            authorization = json.loads(text)
        except json.JSONDecodeError:
            return None, "TASK_AUTHORIZATION_FILE_INVALID"
        if not isinstance(authorization, dict):
            return None, "TASK_AUTHORIZATION_FILE_INVALID"
        if authorization.get("task_id") == task_id:
            matches.append(authorization)
    if len(matches) != 1:
        return None, "TASK_ID_NOT_UNIQUELY_AUTHORIZED"
    return matches[0], None


def _trusted_path_differences(root: Path, candidate_sha: str,
                              current_main_sha: str, trusted_paths: list[str]) -> list[str]:
    changed = []
    for path in trusted_paths:
        main_blob = git_value(root, "rev-parse", f"{current_main_sha}:{path}")
        candidate_blob = git_value(root, "rev-parse", f"{candidate_sha}:{path}")
        if not main_blob or not candidate_blob or main_blob != candidate_blob:
            changed.append(path)
    return changed


FISH_TASK = "YUJIAN_FISH_RECOGNITION_FLOW"
FISH_BRANCH = "codex/fish-recognition-flow"


def fish_development_base(root, authorization, main, candidate, integration):
    """Only a reviewed development exception. Never accept a stale integration."""
    rules = authorization["admission"]
    if rules.get("development_policy") != "fish_flow_v1":
        return None, "FISH_FLOW_POLICY_MISSING"
    base = git_value(root, "merge-base", "--all", main, candidate)
    if not base or not SHA40.fullmatch(base):
        return None, "FISH_FLOW_BASE_NOT_UNIQUE"
    if integration and base != main:
        return None, "MAIN_ADVANCED_CANDIDATE_REQUIRES_SYNC"

    def paths(tip):
        data = subprocess.check_output(
            ["git", "diff", "--no-renames", "--name-only", "-z", base, tip, "--"], cwd=root)
        return {os.fsdecode(path) for path in data.split(b"\0") if path}

    own = paths(candidate)
    prefixes = tuple(rules.get("allowed_source_prefixes", []))
    files = set(rules.get("allowed_source_files", []))
    outside = sorted(p for p in own if p not in files and not p.startswith(prefixes))
    if outside:
        return None, "FISH_FLOW_OUT_OF_SCOPE: " + repr(outside[:10])
    if base != main:
        collision = sorted(own & paths(main))
        if collision:
            return None, "FISH_FLOW_SHARED_FILE_REQUIRES_SYNC: " + repr(collision[:10])
    return base, None


def validate_task_branch(root: Path, task_id: str | None,
                         claimed_base_main_sha: str | None = None,
                         requested_head_sha: str | None = None, integration: bool = False) -> tuple[bool, str]:
    """Validate one registered branch against current Main and its trusted tools."""
    branch = branch_name()
    main_fetch = subprocess.run(
        ["git", "fetch", "origin", "refs/heads/main:refs/remotes/origin/main"],
        cwd=root, text=True, capture_output=True, check=False,
    )
    if main_fetch.returncode != 0:
        return False, "CURRENT_ORIGIN_MAIN_REFRESH_FAILED"
    main_sha = git_value(root, "rev-parse", "origin/main")
    registry_text = git_blob(root, main_sha or "", "CONTROL_PLANE_REGISTRY.yaml")
    if registry_text is None:
        return False, "MAIN_CONTROL_PLANE_REGISTRY_UNAVAILABLE"
    try:
        registry = yaml.safe_load(registry_text)
    except yaml.YAMLError as exc:
        return False, f"MAIN_CONTROL_PLANE_REGISTRY_INVALID: {exc}"
    if not isinstance(registry, dict):
        return False, "MAIN_CONTROL_PLANE_REGISTRY_INVALID"
    authorization, error = _read_task_authorization(root, registry, task_id, main_sha or "")
    if error or authorization is None:
        return False, error or "TASK_AUTHORIZATION_UNAVAILABLE"
    source_sha = authorization.get("source_main_sha", "")
    candidate_sha = (
        requested_head_sha
        or os.environ.get("YUJIAN_EXPECTED_HEAD_SHA")
        or (os.environ.get("GITHUB_SHA") if os.environ.get("GITHUB_EVENT_NAME") != "pull_request" else None)
        or git_value(root, "rev-parse", "HEAD")
    )
    remote_ref = f"refs/heads/{branch}"
    remote_query = subprocess.run(
        ["git", "ls-remote", "--heads", "origin", remote_ref],
        cwd=root, text=True, capture_output=True, check=False,
    ) if branch else None
    if remote_query is None or remote_query.returncode != 0:
        return False, "REMOTE_TASK_BRANCH_LOOKUP_FAILED"
    remote_branch_head = remote_query.stdout.split()[0] if remote_query.stdout.strip() else None
    if remote_branch_head:
        branch_fetch = subprocess.run(
            ["git", "fetch", "origin", f"{remote_ref}:refs/remotes/origin/{branch}"],
            cwd=root, text=True, capture_output=True, check=False,
        )
        fetched_branch_head = git_value(root, "rev-parse", "--verify", f"refs/remotes/origin/{branch}")
        if branch_fetch.returncode != 0 or fetched_branch_head != remote_branch_head:
            return False, "REMOTE_TASK_BRANCH_REFRESH_FAILED"
    local_branch = git_value(root, "symbolic-ref", "--quiet", "--short", "HEAD")
    branch_head = (
        git_value(root, "rev-parse", "--verify", branch)
        if branch and local_branch == branch else remote_branch_head
    )
    remote_branch_on_candidate = bool(
        not remote_branch_head
        or (candidate_sha and is_ancestor(root, remote_branch_head, candidate_sha))
    )
    event = os.environ.get("GITHUB_EVENT_NAME", "")
    checkout_sha = git_value(root, "rev-parse", "HEAD")
    if event == "pull_request":
        workflow_sha = os.environ.get("GITHUB_SHA")
        checked_out_exact = bool(
            checkout_sha and workflow_sha == checkout_sha and candidate_sha and main_sha
            and is_ancestor(root, candidate_sha, checkout_sha)
            and is_ancestor(root, main_sha, checkout_sha)
        )
    else:
        checked_out_exact = bool(candidate_sha and candidate_sha == checkout_sha)
    clean = not bool(git_value(root, "status", "--porcelain=v1", "--untracked-files=all"))

    trusted_paths = authorization.get("admission", {}).get(
        "trusted_control_plane_paths_must_match_origin_main", [],
    )
    if not isinstance(trusted_paths, list) or not all(
        isinstance(path, str) and path and not Path(path).is_absolute() and ".." not in Path(path).parts
        for path in trusted_paths
    ):
        return False, "TRUSTED_CONTROL_PLANE_PATHS_INVALID"
    changed_paths = _trusted_path_differences(root, candidate_sha or "", main_sha or "", trusted_paths) if candidate_sha and main_sha else list(trusted_paths)
    source_base = main_sha
    if task_id == FISH_TASK and branch == FISH_BRANCH and candidate_sha and main_sha:
        source_base, refusal = fish_development_base(
            root, authorization, main_sha, candidate_sha, integration or event == "pull_request",
        )
        if refusal:
            return False, refusal
    errors = task_branch_policy_errors(
        authorization=authorization,
        task_id=task_id,
        branch=branch,
        claimed_base_main_sha=claimed_base_main_sha,
        candidate_sha=candidate_sha,
        branch_head_sha=branch_head,
        current_main_sha=main_sha,
        source_on_main=bool(main_sha and source_sha and is_ancestor(root, source_sha, main_sha)),
        source_on_candidate=bool(candidate_sha and source_sha and is_ancestor(root, source_sha, candidate_sha)),
        main_on_candidate=bool(source_base and candidate_sha and is_ancestor(root, source_base, candidate_sha)),
        clean_worktree=clean,
        changed_trusted_paths=changed_paths,
        remote_branch_on_candidate=remote_branch_on_candidate,
        checked_out_exact=checked_out_exact,
    )
    if errors:
        return False, "\n".join(errors)

    contract = authorization.get("contract", {})
    if not isinstance(contract, dict):
        return False, "AUTHORIZED_TASK_CONTRACT_INVALID"
    contract_path = root / str(contract.get("path", ""))
    if not contract_path.resolve().is_relative_to(root.resolve()) or not contract_path.is_file():
        return False, "AUTHORIZED_TASK_CONTRACT_MISSING"
    digest = hashlib.sha256(contract_path.read_bytes()).hexdigest()
    if digest != contract.get("sha256"):
        return False, "AUTHORIZED_TASK_CONTRACT_SHA256_MISMATCH"
    return True, (
        f"task_id={task_id}\nbranch={branch}\nauthorized_source_main_sha={source_sha}\n"
        f"source_base={source_base}\n"
        f"base_main_sha={main_sha}\n"
        f"origin_main_sha={main_sha}\nexact_head={candidate_sha}\nTASK_BRANCH_ADMISSION=PASS"
    )


def main():
    global ROOT, REGISTRY_PATH
    ap = argparse.ArgumentParser()
    ap.add_argument("--no-fetch-main", action="store_true")
    ap.add_argument("--integration", action="store_true", help="Require current Main in the exact task head")
    ap.add_argument("--task-id", default=None)
    ap.add_argument("--base-main-sha", default=None)
    ap.add_argument("--head-sha", default=None)
    ap.add_argument("--repo-root", default=None)
    args = ap.parse_args()
    if args.repo_root:
        ROOT = Path(args.repo_root).resolve()
        REGISTRY_PATH = ROOT / "CONTROL_PLANE_REGISTRY.yaml"

    if not args.no_fetch_main and subprocess.run(
        ["git", "fetch", "origin", "refs/heads/main:refs/remotes/origin/main"], cwd=ROOT,
    ).returncode != 0:
        print("CONTROL_PLANE_ADMISSION=FAIL\n- unable to refresh origin/main", file=sys.stderr)
        return 1

    branch = branch_name()
    event = os.environ.get("GITHUB_EVENT_NAME", "")
    if event == "merge_group":
        branch = "main"
    task_id = args.task_id or os.environ.get("YUJIAN_TASK_ID")
    env_task_id = os.environ.get("YUJIAN_TASK_ID")
    task_id_conflict = bool(args.task_id and env_task_id and args.task_id != env_task_id)

    ok = True
    ok &= run("PYTHON_SYNTAX", [sys.executable, "-m", "compileall", "-q", "scripts"])
    ok &= run("CONTROL_PLANE_REGISTRY", [sys.executable, "scripts/validate_control_plane_registry.py"])
    ok &= run("FEATURE_MATRIX", [sys.executable, "scripts/validate_feature_matrix.py"])
    ok &= run("PHASE_TASK_STATE_MACHINE", [sys.executable, "scripts/validate_phase_task_state_machine.py"])
    ok &= run("UNIFIED_CONTRACT", [sys.executable, "scripts/validate_unified_contract.py"])

    if branch == "main":
        ok &= validate_main_owned_state()
        ok &= run("PROJECT_MASTER_STATE", [sys.executable, "scripts/validate_project_master_state.py"])
        ok &= run("WORK_EXECUTION_STATE", [sys.executable, "scripts/validate_work_execution_state.py"])
        print("mode=CANONICAL_MAIN branch=main")
        print("CONTROL_PLANE_ADMISSION=" + ("PASS" if ok else "FAIL"))
        return 0 if ok else 1

    if task_id_conflict:
        ok = False
        branch_result = "CLI_TASK_ID_DIFFERS_FROM_YUJIAN_TASK_ID"
    else:
        branch_ok, branch_result = validate_task_branch(
            ROOT, task_id,
            claimed_base_main_sha=args.base_main_sha or os.environ.get("YUJIAN_BASE_MAIN_SHA"),
            requested_head_sha=args.head_sha,
            integration=args.integration,
        )
        ok &= branch_ok
    print("\n=== AUTHORIZED_TASK_BRANCH ===")
    print(branch_result)
    if ok:
        ok &= run("CONTROL_PLANE_SYNC", [sys.executable, "scripts/validate_control_plane_sync.py", "--no-fetch"])
        print(f"mode=AUTHORIZED_TASK_BRANCH branch={branch} task_id={task_id}")
    else:
        print("MAINLINE_ONLY=FAIL task ID and exact branch must have a current Main authorization", file=sys.stderr)
        print(f"mode=AUTHORIZED_TASK_BRANCH_REJECTED branch={branch} task_id={task_id}")
    print("CONTROL_PLANE_ADMISSION=" + ("PASS" if ok else "FAIL"))
    return 0 if ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
