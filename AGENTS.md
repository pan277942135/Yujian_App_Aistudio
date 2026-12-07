# Yujian Work Agent Bootstrap

## STOP — single control-plane entry

Before any implementation, design change, test, runtime action or release action:

1. Read `CONTROL_PLANE_REGISTRY.yaml`.
2. Resolve the canonical registry from `main`.
3. Follow its six layers and synchronization gate.
4. Do not execute if the control plane is missing, stale, contradictory or not admitted.

`AGENTS.md` is only the bootstrap instruction. It is not a second task/design authority.

## Mainline source rule
`main` is the only writable development line for product code, tests, contracts, and live Work state. Commit scoped changes directly to `main` after the applicable checks; do not create product branches or product PRs.

PR #346 and its source branch are retained as read-only historical input during the authorized Mainline migration. Do not add commits to that branch. After the snapshot is integrated and verified, close PR #346 without deleting its source branch.

## Required admission
Run:

```bash
python scripts/validate_control_plane_admission.py
```

## Mandatory progressive development and acceptance standard

After resolving the canonical Control Plane and before executing Work, read `harness/CODEX_PROGRESSIVE_DEVELOPMENT_ACCEPTANCE_STANDARD_V1.md`. This is a cross-cutting execution standard referenced by the canonical registry, not a second entrypoint or competing task authority. It applies to every Work on Main.

This is the only Work admission command. It resolves the canonical Control Plane, refreshes `origin/main`, validates the six static layers, and validates the Main-owned Project/Work state. Product implementation Work is admitted only on `main`.

## State
`PROJECT_MASTER_STATE.yaml` and `WORK_EXECUTION_STATE.json` are durable dynamic state on `main`. They must never become an alternative control-plane definition.

## Recovery
On interruption, return to `CONTROL_PLANE_REGISTRY.yaml`, then resume from the latest durable Main state/checkpoint. Do not reconstruct the project from chat history.


## Control Plane Entry Rule V1.1
- The only project-process entrypoint is `CONTROL_PLANE_REGISTRY.yaml`.
- Before any Work implementation, test, runtime, design-consumption or release action, run `python scripts/validate_control_plane_admission.py`.
- Product implementation and Work state are maintained directly on `main`; no product-branch synchronization workflow is used.
- Work progress updates Main-owned `PROJECT_MASTER_STATE.yaml`, generic `WORK_EXECUTION_STATE.json`, logs and evidence. Static rules change only through a validated Mainline control-plane commit.
- A task/design/contract/gate/recovery rule change must be committed on `main` and pass Main admission before dependent Work continues.

## Future page design: mandatory Structured Hi-Fi Fast Track V1.1

After Control Plane Admission succeeds, **all new or extended page-design tasks** must follow the active three-step candidate-review policy in `design/system_v3/07_Responsive_System/Responsive_Page_Freeze_And_Implementation_Playbook_V1.md`, section **0 — Structured Hi-Fi Fast Track V1.1**. This is a pointer to the existing canonical design-system authority, **not** an alternative entrypoint or another process contract.

Reuse existing Design Manager components; first produce a real-DOM preview for product-owner review. Do not run unrelated Android/recognition CI or rebuild W0–W4 frameworks as a visual-review prerequisite. Product-owner ACCEPT must precede formal design freeze and Android Worker handoff. Existing page-specific frozen constraints, G0–G6 freeze gates, applicable required checks, source/resource provenance, and G7–G8 native verification remain mandatory at their respective stages.

## Work V2 bounded recovery (after admission)

For a repeated failing gate, invoke the approved `tools/work_execution_v2/failure_gate.py check`
against Main's `WORK_EXECUTION_STATE.json` before another repair.
Record each actual failed source run with `failure_gate.py record` and checkpoint
per `harness/STATE_UPDATE_PROTOCOL.md`. Nonzero guard exit is a hard stop:
do not bypass it by changing source SHA or opening a different branch for the
same failure. Reopen only with a separately evidenced, distinct root cause and
the applicable authorization. This mechanism never promotes a gate to PASS.
Never push sensitive dynamic state to a public destination.


## Mainline commit and release policy V1.3

- Product and control-plane changes are committed directly to `main` within the authorized scope after exact-HEAD checks; do not create product PRs.
- Existing PR #346 is a read-only migration source and is closed only after its Main snapshot, checks, and APK are verified.
- `N009` remains the human release-authorization gate and does not block the authorized Mainline baseline commit.
- Keep force-push, rebase, and history rewrite disabled. Do not weaken required checks to make a commit pass.

## Remote-first execution fallback V1.2

- A missing repository in the current scratch directory is an execution-environment routing issue, not itself an Admission FAIL.
- Do not run `scripts/validate_control_plane_admission.py` outside a repository checkout and treat the resulting “file not found” as a failed project gate. Obtain a clean checkout/worktree or use a supported remote runner / GitHub API workflow.
- For remote execution, use successful admission evidence bound to the exact baseline SHA before work, then require the relevant exact-head workflow checks and browser/runtime evidence for the proposed Main SHA. Dynamic state remains on Main.
- If the local checkout is unavailable, continue through the supported remote path; stop only for a real control-plane validator failure, failed required check, missing authority, or unresolved product decision—not merely because `/workspace/scratch` is not a Git repository.
