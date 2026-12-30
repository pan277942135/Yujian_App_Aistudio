#!/usr/bin/env python3
"""Evaluate one Work's cumulative Android verification ledger. Never runs tests or grants release."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import sys

import yaml

ROOT = Path(__file__).resolve().parents[1]
MACHINE = ROOT / "harness/PHASE_TASK_STATE_MACHINE.yaml"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def unique(pairs):
    out = {}
    for key, value in pairs:
        require(key not in out, f"duplicate key: {key}")
        out[key] = value
    return out


def present(obj, *keys):
    for key in keys:
        require(isinstance(obj.get(key), str) and obj[key].strip(), f"missing {key}")


def digest(plan):
    return hashlib.sha256(json.dumps(plan, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def scope_settings(plan, policy):
    require(plan["policy_version"] == policy["version"] == "1.0", "unknown policy version")
    tier = plan["tier"]
    require(tier in policy["tiers"], "unknown verification tier")
    reserved = {policy.get(k, {}).get("task") for k in ("task_sweep_override", "approved_recovery")}
    require(plan["task"] not in reserved and "override_ref" not in plan, "use original ledger")
    full = tier == "E"
    if full or "max_rounds" in plan:
        present(plan, "authorization_ref")
    limit = plan.get("max_rounds", policy["full_sweep_default_rounds"] if full
                     else policy["default_max_rounds"])
    focus = plan["focus"]
    require(isinstance(focus, list) and focus and all(isinstance(x, str) and x.strip() for x in focus)
            and len(set(focus)) == len(focus) and (full or len(focus) <= policy["max_focus"]),
            "invalid focus list")
    roles = plan["roles"]
    required = {"positive", "negative", "adjacent"}
    require(isinstance(roles, dict) and roles.keys() == plan["cases"].keys()
            and set(roles.values()) == required, "need positive, negative and adjacent coverage")
    backlog = plan.get("backlog", {})
    require(isinstance(backlog, dict) and not (full and backlog)
            and not (backlog.keys() & roles.keys()), "invalid exclusion")
    for cid in backlog:
        require(cid.strip(), "empty exclusion ID")
        present(backlog, cid)
    return tier, limit


def check_candidate(row, tier, policy):
    if tier and all(r["status"] in ("BLOCKED", "NOT_RUN") for r in row["results"].values()):
        return  # E.g. KVM unavailable before any package was built.
    if tier == "A":
        present(row, "host_ref")
    else:
        present(row, "apk_sha256", "device" if tier else "emulator")
        require(re.fullmatch("[0-9a-f]{64}", row["apk_sha256"]), "invalid apk_sha256")
    if tier and tier in policy["require_real_entry"] and any(
            r["status"] == "PASS" for r in row["results"].values()):
        present(row, "real_entry_ref")
        if tier == "B":
            present(row, "baseline_ref", "before_ref", "after_ref")
        if tier == "C":
            present(row, "clip_ref", "keyframes_ref")


def evaluate(data, policy):
    plan = data["plan"]
    present(plan, "task", "scope")
    tier = None
    if "policy_version" in plan:
        tier, limit = scope_settings(plan, policy)
        require("recovery" not in data, "invalid recovery")
    else:
        require(not set(plan).intersection({"tier", "roles", "focus", "backlog", "authorization_ref",
                                            "prior_attempts"}), "missing policy_version")
    special = policy.get("task_sweep_override") or {}
    scoped = plan["task"] == "YJ_MAIN_GLOW_HOME_ALL_R2_20261227"
    if scoped:
        # Preserve historical row hashes. Scheduling comes only from the live policy.
        require(special.get("rule") == "THREE_ROUND_STOP" and
                special.get("max_rounds") == 3 and
                special.get("task") == plan["task"] and
                special.get("scope") == plan["scope"] == "MAIN_GLOW_R1_HOME_R3_SHUTTER_A_APP_R2" and
                special.get("reference") == plan.get("override_ref") == "OWNER_20261227_FULL_RETEST" and
                special.get("frozen_plan_sha256") == digest(plan),
                "unregistered or changed frozen sweep")
        limit = special["max_rounds"]
    elif not tier:
        limit = plan.get("max_rounds", policy["default_max_rounds"])
    require(type(limit) is int and limit >= 1, "invalid max_rounds")
    if not tier and "max_rounds" in plan:
        present(plan, "override_ref")
    cases = plan["cases"]
    require(isinstance(cases, dict) and cases, "empty case plan")
    for key in cases:
        require(key.strip(), "empty case ID")
        present(cases, key)
    rounds = data["rounds"]
    require(isinstance(rounds, list), "rounds must be an array")
    key = digest(plan) if scoped else digest(dict(plan, max_rounds=limit))
    report = dict(task=plan["task"], plan_sha256=key, max_rounds=limit, history=[],
                  decision="RUN_FULL", human_required=False, remaining=limit)
    if tier:
        require(isinstance(data["issues"], dict), "issues must be an object")
        report.update(tier=tier, decision="RUN_SCOPE", backlog=plan.get("backlog", {}),
                      release_authorized=False, owner_review="NOT_EVALUATED")
    recovery = data.get("recovery")
    if recovery is not None:
        approved = policy.get("approved_recovery")
        require(isinstance(approved, dict) and recovery == approved and rounds
                and plan["task"] == approved["task"] and limit == approved["remaining"] + 1,
                "unregistered recovery or changed budget")
        # Reconstruct the immutable first ledger, including every original issue.
        first_ids = {issue for result in rounds[0]["results"].values()
                     for issue in result.get("issues", [])}
        original = dict(plan=plan, issues={i: v for i, v in data["issues"].items() if i in first_ids},
                        rounds=rounds[:1])
        encoded = (json.dumps(original, ensure_ascii=False, indent=2) + "\n").encode()
        require(hashlib.sha256(encoded).hexdigest() == approved["ledger_sha256"],
                "recovery history changed")
    # Keep each issue open against each affected case until the case runs again.
    pending = {cid: set() for cid in cases}
    attempts, seen, previous, fingerprints = {}, set(), set(), {}
    if tier:
        prior = plan.get("prior_attempts", {})
        require(isinstance(prior, dict), "invalid prior attempts")
        for issue, count in prior.items():
            require(type(count) is int and 0 < count < policy["attempt_limit"], "invalid prior budget")
            present(data["issues"][issue], "symptom", "first_evidence")
            attempts[issue] = count
            symptom = data["issues"][issue]["symptom"]
            require(fingerprints.setdefault(symptom, issue) == issue, "duplicate prior symptom")
        if prior:
            present(plan, "history_ref")
    stalled = 0
    runs = set()
    sources, packages, batches = set(), set(), set()
    for index, row in enumerate(rounds, 1):
        require(report["decision"] in ("RUN_FULL", "BATCH_FIX_RETEST_ALL", "RUN_SCOPE", "FIX_SCOPE"),
                "cannot append after stop or pass")
        require(row["round"] == index and type(row["round"]) is int, "round sequence")
        require(row["plan_sha256"] == key, "plan changed")
        present(row, "source_sha", "run_ref")
        require(re.fullmatch("[0-9a-f]{40}", row["source_sha"]), "invalid source_sha")
        check_candidate(row, tier, policy)
        if tier and any(r["status"] in ("PASS", "FAIL") for r in row["results"].values()):
            candidate = (row["source_sha"], row.get("patch_sha256"))
            if candidate[1] is not None:
                require(re.fullmatch("[0-9a-f]{64}", candidate[1]), "invalid patch digest")
            require(candidate not in sources and (tier == "A" or row.get("apk_sha256") not in packages),
                    "repeated candidate: resume the original round")
            sources.add(candidate)
            packages.add(row.get("apk_sha256"))
            if index > 1:
                present(row, "changes", "diagnosis", "hypothesis", "fix_evidence")
        if index > 1 and not tier:
            present(row, "changes")
        if scoped:
            require(row["source_sha"] not in sources and row["apk_sha256"] not in packages,
                    "repeated candidate: resume the original round")
            sources.add(row["source_sha"])
            packages.add(row["apk_sha256"])
            if index > 1:
                present(row, "diagnosis", "fix_evidence", "hypothesis")
                signature = tuple(row[k].strip() for k in ("changes", "hypothesis"))
                require(signature not in batches, "repeated fix without new diagnosis")
                batches.add(signature)
        require(row["run_ref"] not in runs, "reused run evidence")
        runs.add(row["run_ref"])
        results = row["results"]
        require(isinstance(results, dict) and set(results) == set(cases),
                f"round {index}: all planned case IDs required")
        counts = dict.fromkeys(("PASS", "FAIL", "BLOCKED", "NOT_RUN"), 0)
        failed = set()
        for cid, result in results.items():
            present(result, "status", "evidence")
            status = result["status"]
            require(status in counts, f"{cid}: unknown status")
            counts[status] += 1
            ids = result.get("issues", [])
            require(isinstance(ids, list) and all(isinstance(x, str) and x.strip() for x in ids)
                    and len(ids) == len(set(ids)), f"{cid}: invalid issue IDs")
            require(bool(ids) == (status == "FAIL"), f"{cid}: issue/status mismatch")
            if status in ("BLOCKED", "NOT_RUN"):
                present(result, "reason")
                continue
            pending[cid] = set(ids)
            failed.update(ids)
        for issue in sorted(failed):
            detail = data["issues"][issue]
            present(detail, "priority", "symptom", "steps", "expected", "actual",
                    "location", "cause", "first_evidence", "analysis")
            require(detail["cause"] in ("CONFIRMED", "PARTIAL", "HYPOTHESIS"),
                    f"{issue}: invalid root cause status")
            require(fingerprints.setdefault(detail["symptom"], issue) == issue,
                    f"{issue}: reuse stable symptom ID")
            attempts[issue] = attempts.get(issue, 0) + 1
        current = set().union(*pending.values())
        untested = counts["BLOCKED"] + counts["NOT_RUN"]
        if tier:
            # Compare actual failures of the same symptom, never backlog size or blocked rows.
            stalled = max((attempts[i] - 1 for i in failed), default=0)
        else:
            improved = index > 1 and len(current) < len(previous) and untested == 0
            stalled = (0 if improved else stalled + 1) if index > 1 else 0
        priorities = {}
        for issue in current:
            priority = data["issues"][issue]["priority"]
            priorities[priority] = priorities.get(priority, 0) + 1
        reasons = []
        if tier and "stop_reason" in row:
            present(row, "stop_reason")
        if row.get("stop_reason"):
            reasons.append(row["stop_reason"])
        if not current and not untested and not reasons:
            decision = ("HOST_PASS" if tier == "A" else "SCOPED_PASS") if tier else "FUNCTIONAL_PASS"
        elif tier and untested and not failed and not reasons:
            decision = "PENDING_EVIDENCE"
        else:
            if index >= limit:
                reasons.append("ROUND_LIMIT")
            if stalled >= policy["max_stagnant_comparisons"]:
                reasons.append("SAME_SYMPTOM" if tier else "NO_DECREASE")
            if any(attempts[i] >= policy["attempt_limit"] for i in current):
                reasons.append("FAILURE_BUDGET")
            if not tier and not failed and untested:
                reasons.append("INCOMPLETE_COVERAGE")
            action = "FIX_SCOPE" if tier else "BATCH_FIX_RETEST_ALL"
            decision = "JOINT_DIAGNOSIS" if reasons else action
        report["history"].append(dict(
            round=index, counts=counts, executed=len(cases)-untested, total=len(cases),
            open_ids=sorted(current), open_count=len(current), by_priority=priorities,
            delta=len(current)-len(previous) if index > 1 else None, new=sorted(current-seen),
            closed=sorted(previous-current), reopened=sorted((current & seen)-previous),
            persistent=sorted(current & previous), stagnant_comparisons=stalled))
        report.update(decision=decision, reasons=reasons, human_required=bool(reasons),
                      remaining=limit-index)
        if tier:
            report["attempts"] = dict(attempts)
            report["history"][-1].update(
                pending_ids=sorted(cid for cid, result in results.items()
                                   if result["status"] in ("BLOCKED", "NOT_RUN")),
                decision=decision, stop_reasons=reasons)
            if decision == "PENDING_EVIDENCE":
                report["remaining"] += 1  # This is an unfinished draft, not a sealed attempt.
        if recovery is not None and index == 1:
            require(decision == "JOINT_DIAGNOSIS" and reasons == [recovery["stop_reason"]]
                    and report["remaining"] == recovery["remaining"], "other stop remains")
            report["history"][-1].update(stop_reasons=reasons, decision=decision)
            report.update(decision="BATCH_FIX_RETEST_ALL", reasons=[], human_required=False,
                          recovery=recovery)
        seen.update(current)
        previous = current
    return report


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("ledger", type=Path)
    cli.add_argument("--legacy", action="store_true", help="inspect an original unversioned ledger")
    args = cli.parse_args()
    try:
        machine = yaml.safe_load(MACHINE.read_text(encoding="utf-8"))
        policy = dict(machine["execution_policy"]["fast_development"],
                      attempt_limit=machine["retry_policy"]["maximum_attempts"])
        data = json.loads(args.ledger.read_text(encoding="utf-8"), object_pairs_hook=unique)
        require(("policy_version" in data["plan"]) != args.legacy,
                "new plans require policy_version 1.0; use --legacy only with an original ledger")
        report = evaluate(data, policy)
    except (OSError, ValueError, TypeError, KeyError, AttributeError, yaml.YAMLError) as exc:
        print(f"INVALID_LEDGER_OR_POLICY: {exc}", file=sys.stderr)
        return 2
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return {"FUNCTIONAL_PASS": 0, "HOST_PASS": 0, "SCOPED_PASS": 0,
            "JOINT_DIAGNOSIS": 3, "PENDING_EVIDENCE": 4}.get(report["decision"], 1)


if __name__ == "__main__":
    raise SystemExit(main())
