# Control Plane Change Synchronization Protocol V1

## Purpose
Keep task design, product design authority, execution contracts, evidence gates and recovery bindings synchronized through the canonical main control plane.

## Single entry
Every Work starts with `CONTROL_PLANE_REGISTRY.yaml`. No alternate task list, design task file, chat instruction, PR-local plan or branch-local registry may become an execution authority.

## Main-first rule
Task/design/control-plane changes and product implementation changes are committed directly to `main`.
Product branches are read-only historical sources during migration; no new product branch or product PR is created. The Main-owned Project/Work state remains the single live execution record.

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
1. Work from the repository's `main` branch in a preserved or isolated worktree.
2. Resolve `CONTROL_PLANE_REGISTRY.yaml` and all six registered authorities.
3. Run `scripts/validate_control_plane_admission.py` on the exact Main checkout.
4. Require static Control Plane, Project Master State, Work state, and source/checkpoint provenance validation to pass.
5. Commit the scoped change to Main, then update state and evidence in a separate Main checkpoint when necessary.

Product branches, including PR #346's source branch, are read-only migration inputs. No task, implementation, evidence, or state update is made there.

## Main-owned dynamic state
- `PROJECT_MASTER_STATE.yaml`
- `WORK_EXECUTION_STATE.json`
- `harness/build-log.md`
- Mainline baseline reports, CI/runtime observations, evidence manifests and APK provenance

Dynamic state references the exact canonical control-plane revision and the source commit it describes. State-only checkpoints must not alter product or contract files after that source commit.

## Forbidden
- independent branch or PR task plans becoming authoritative;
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
- product Work then executes against that synchronized control-plane revision.


## Static / Dynamic Boundary V1.1
The Control Plane defines rules; it does not store live Work progress.

Static on main: registry, Feature Matrix, Phase/Task Machine, Unified Contract, Evidence/Recovery rules and canonical design authorities.

Dynamic on main: PROJECT_MASTER_STATE.yaml, generic WORK_EXECUTION_STATE.json, checkpoints, CI/runtime observations, evidence manifests, APK provenance and next action.

A Work status change updates the Main-owned state and checkpoint. A task/design/contract/gate/recovery rule change requires a Control Plane change on main first, validation, and a fresh Main admission before dependent Work.


## Code merge and release separation V1.2

- Product and control-plane work is committed directly to `main` only after the exact-HEAD checks required by its scope pass.
- `N009` remains the final human release-authorization gate; it does not govern the authorized Mainline snapshot.
- Keep force-push, rebase and history rewrite prohibited. Exact-SHA evidence, scope boundaries and frozen-contract protections remain mandatory.
- If a local worktree is unavailable, use a clean remote checkout or GitHub Actions/remote execution path. The absence of a checkout is not a gate result; only the validator result on an actual repository SHA is.
