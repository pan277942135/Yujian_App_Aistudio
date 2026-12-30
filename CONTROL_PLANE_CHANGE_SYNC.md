# Control Plane Change Synchronization Protocol V1

## Purpose
Keep task design, product design authority, execution contracts, evidence gates and recovery bindings synchronized through the Aistudio canonical main control plane.

## Single entry
Every Work starts with `CONTROL_PLANE_REGISTRY.yaml`. No alternate task list, design task file, chat instruction, PR-local plan or branch-local registry may become an execution authority.

## Main-first rule
Task/design/control-plane changes are committed directly to `main`. Product implementation work is Main-only by default. The sole exception is a task ID and exact branch explicitly listed in the Main-owned registry and authorization record; that exception cannot authorize other tasks or branches. Main remains the only control-plane authority, and product changes are never merged automatically.
The canonical Main Project/Work state remains authoritative. An authorized branch may carry only its task-scoped source and CI evidence; it cannot edit Main-owned state or trusted admission tools.

## Required propagation
For every material task or design change, update the affected authoritative source(s) and then synchronize:
1. Feature Matrix
2. Phase / Task State Machine
3. Unified Contract Registry
4. Evidence Gate bindings
5. Recovery/checkpoint bindings when execution semantics change
6. Main-owned Project Master State and Work checkpoint in the same durable state transaction

The change is incomplete until all affected references validate.

## Main admission
Before Work executes:
1. Work from the repository's `main` branch in a preserved or isolated worktree, unless the exact task-and-branch exception is active in the canonical registry.
2. Resolve `CONTROL_PLANE_REGISTRY.yaml` and all six registered authorities.
3. Run `scripts/validate_control_plane_admission.py` on the exact Main checkout.
4. Require static Control Plane, Project Master State, Work state, and source/checkpoint provenance validation to pass.
5. Commit the scoped change to Main, then update state and evidence in a separate Main checkpoint when necessary.

Any non-canonical branch without an exact current authorization record is read-only. An authorized task branch must bind its authorized source Main SHA, the exact current `origin/main` as `base_main_sha`, task ID, exact branch, and exact HEAD; it must contain the latest `origin/main` before admission except for the scoped fish-flow daily check below, have a clean worktree, and preserve the trusted control-plane files. No other task, implementation, or Main-owned state update is made there.

## Main-owned dynamic state
- `PROJECT_MASTER_STATE.yaml`
- `WORK_EXECUTION_STATE.json`
- `harness/build-log.md`
- Mainline baseline reports, CI/runtime observations, evidence manifests and APK provenance

Dynamic state references the exact canonical control-plane revision and the source commit it describes. State-only checkpoints must not alter product or contract files after that source commit.

## Forbidden
- independent branch or PR task plans becoming authoritative;
- broad branch write access or borrowing a task-scoped branch exception;
- modifying Feature Matrix/Phase Task/Unified Contract to create a branch-specific interpretation;
- design authority changes that are not reflected in downstream task/contract/gate bindings;
- declaring PASS while control-plane sync is stale;
- using chat history as a substitute for durable state.

## Completion
A task/design change is complete only when:
- authoritative source is updated;
- affected control-plane references are synchronized;
- validators pass;
- branch admission passes;
- the exact resulting main control-plane commit is recorded;
- authorized product Work then executes against that synchronized control-plane revision;
- Main product code remains subject to human review and is never auto-merged.


## Static / Dynamic Boundary V1.1
The Control Plane defines rules; it does not store live Work progress.

Static on main: registry, Feature Matrix, Phase/Task Machine, Unified Contract, Evidence/Recovery rules and canonical design authorities.

Dynamic on main: PROJECT_MASTER_STATE.yaml, generic WORK_EXECUTION_STATE.json, checkpoints, CI/runtime observations, evidence manifests, APK provenance and next action.

A Mainline Work status change updates the Main-owned state and checkpoint. A task/design/contract/gate/recovery rule change requires a Control Plane change on main first, validation, and a fresh Main admission before dependent Work. A task-scoped branch exception records its branch-local source/CI facts against the Main authorization and does not replace or update the canonical Main Work state.


## Code merge and release separation V1.2

- Product and control-plane work is committed directly to `main` only after the exact-HEAD checks required by its scope pass.
- `N009` remains the final human release-authorization gate; it does not govern the authorized Mainline snapshot.
- Keep force-push, rebase and history rewrite prohibited. Exact-SHA evidence, scope boundaries and frozen-contract protections remain mandatory.
- If a local worktree is unavailable, use a clean remote checkout or GitHub Actions/remote execution path. The absence of a checkout is not a gate result; only the validator result on an actual repository SHA is.

## Fish recognition development
AI Studio and DB maintain UI/UX on main. Only Codex task `YUJIAN_FISH_RECOGNITION_FLOW` on
`codex/fish-recognition-flow` may continue scoped work with a non-overlapping main advance.
Read `harness/task_contracts/YUJIAN_FISH_RECOGNITION_FLOW.md`. The latest main owns authorization.
Daily work must match its trusted files and keep checkpoint files untouched relative to the common base.
Use --integration for promotion. PRs require latest main ancestry. Never auto-merge.
Keep source and state-only checkpoint commits separate on main, and verify the resulting head.

## Functional testing policy

Fast Android development is cross-cutting. The Feature Matrix, Unified Contract Registry,
Evidence Gate and Automatic Recovery reference the same execution policy under
`harness/PHASE_TASK_STATE_MACHINE.yaml`. Update its procedure, checker, regression tests
and checkpoint protocol together. Do not import private run ledgers as static policy.

V1.0 governs new daily verification. Synchronize its version across layers 02, 03, 04,
05 and 06. Check the scoped and historical paths with
`python3 -m unittest discover -s tests -p 'test_functional_rounds.py'`.
A rule update cannot reopen stopped tasks, renumber failures, enlarge a budget, relabel
old evidence or override integration, security, data integrity or publication controls.
