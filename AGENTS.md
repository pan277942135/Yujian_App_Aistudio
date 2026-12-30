# Aistudio Work Agent Bootstrap

## Repository authority

- Canonical repository: `pan277942135/Yujian_App_Aistudio`.
- Canonical branch: `main`.
- `CONTROL_PLANE_REGISTRY.yaml` is the only Work entrypoint. It registers the six existing layers: Project Master State, Feature Matrix, Phase / Task State Machine, Unified Contract, Evidence Gate, and Automatic Recovery.
- `pan277942135/Yujian_App` is an external design and governance reference only. It does not own this repository's live project state, Work state, admission results, runtime evidence, or build evidence.
- Never copy another repository's active state at environment startup. Aistudio state and code come from this repository's `main` history.

## Before changing or validating Work

1. Inspect the current branch, `HEAD`, remotes, status, and local changes. Preserve uncommitted user work.
2. Read `CONTROL_PLANE_REGISTRY.yaml`, then the authorities it names, including `PROJECT_MASTER_STATE.yaml` and `WORK_EXECUTION_STATE.json`.
3. Run the single admission entrypoint: `python scripts/validate_control_plane_admission.py`.
4. Keep `source_sha`, `base_sha`, `control_plane_revision`, and `current_work.exact_head` on real Aistudio commits. A checkpoint must not cite the commit that contains that checkpoint as its own `source_sha`.
5. For a control-plane change, commit the localized static authorities first, then make a state-only checkpoint that cites the actual static revision and source commit. Run admission again on the exact resulting `main` head.

Product work is Mainline-only by default. The only branch exception is an exact task and branch listed in `CONTROL_PLANE_REGISTRY.yaml` and backed by its Main-owned authorization record. That exception is limited to the recorded task scope and authorized source Main SHA. Each admission binds `base_main_sha` to the exact current `origin/main` SHA, which must remain an ancestor of the candidate head except for the scoped fish-flow daily check below; the branch must not change trusted control-plane files. Do not force push, rewrite history, merge unrelated histories, enable automatic Main merges, or disable a validator. Commit authorized changes only after the exact-source gates pass.

## Source and product boundaries

- Inherit applicable design authorities, contracts, and test standards as references. Record their upstream repository and exact source commit.
- Embedded upstream issue links, CI run IDs, APK records, runtime results, and `PASS` values remain historical references. They are not Aistudio acceptance evidence until independently verified against an Aistudio source SHA.
- Preserve the verified WorkBuddy R2.3 implementation as the R2.4 baseline; do not repeat its completed implementation. The current Goal is `YUJIAN_AISTUDIO_P0_R2_4_AUTONOMOUS_PRODUCTION_CLOSURE_V2_0`, defined in `harness/task_contracts/YUJIAN_AISTUDIO_P0_R2_4_AUTONOMOUS_PRODUCTION_CLOSURE_V2_0.md`.
- Complete Phase 0 source/environment admission and Phase 1 historical failure reproduction before changing production behavior. After reproduction, R2.4 explicitly authorizes Result delivery, Timing export, Native lifecycle, and performance fixes within its frozen contracts.
- Keep the Detector, Classifier, SlimSAM model weights/specification, Mask quality gates, Photo/Session/Attempt identity contract, real-mask geometry and FishPath invariants, frozen Orb/waterlight effects, and existing Timing/Evidence system authority intact. Do not claim a reproduced device failure, performance value, runtime, or evidence result without observing it.
- Do not resume the prior R2.3 closure as a separate active Work; carry forward its exact Aistudio code, reports, tests, and unresolved verification into the registered R2.4 Goal.

## Android development and acceptance V1.0

On start and resume read [渔见 AI｜高效开发与精准验收规范 V1.0](harness/FAST_DEVELOPMENT.md).
For new work choose A host, B visual, C motion or D business. Freeze 1–3 user outcomes,
reproduce the first divergence, then verify the smallest positive, negative and adjacent cases.
Use real entry evidence for B–D. E full regression, long jobs and multi-round campaigns require
explicit scope and authorization. Never inherit an unrelated historical sweep as a daily default.
Use versioned private ledgers with `scripts/check_functional_rounds.py` for Android product work.
Preserve frozen stops, first failures and per-gate budgets across resumes. Keep unrelated blockers
visible and continue independent work. A scoped pass grants no visual, handset or release approval.
Retain applicable contract, source, safety, integration, CI, branch and release requirements.

For every new or resumed visual/motion task and Codex brief, use the
[shared visual development toolkit V1.1](tools/visual_dev/README.md) and
[brief template](tools/visual_dev/START.md) by default. Freeze the target, reuse the reserved AVD
and production component, compare the first frame and locate the first deviation.
Prefer hot tuning, then incremental edits, ordinary entry confirmation, scoped
acceptance and handoff. Code-only work does not require an emulator by default.
Use isolated Debug parameters with
frame, pixel and display receipts, then incremental builds for source changes.
Return to the clean ordinary entry before sign-off. Track cloud and handset
separately. The 5 s / 120 s feedback goals are diagnostics, never extra test
rounds, release gates or permission to resume stopped work.

## Android environment and verification

Use JDK 21, Android SDK Platform 35, Build Tools 35.0.0, Platform Tools / ADB, and the Gradle Wrapper version declared by this checkout. Set `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `ANDROID_USER_HOME`, `GRADLE_USER_HOME`, and `PATH` from the saved Cloud setup instructions. Do not reinstall components that are already present.

After admission use targeted module tests and incremental builds from the repository root.
Policy/tool-only changes run affected checks. Reuse verified exact-source results. Track CI
asynchronously and require its result wherever mandated. The following is the full software
checklist for explicit integration, release or a task that requires it:

```bash
./gradlew --version
./gradlew projects
./gradlew test
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
./gradlew :app:assembleDebugAndroidTest
```

Report actual test counts and failures, APK path, size, SHA256, and build source SHA. Do not describe AndroidTest compilation as device execution. If `/dev/kvm` is unavailable, mark API36 runtime `NOT_RUN_INFRA_UNAVAILABLE`; do not run long TCG emulation. Real Huawei CMS-AL20 / Android 16 acceptance is user-side evidence and must not be fabricated.

## Fish recognition development
AI Studio and DB maintain UI/UX on main. Only Codex task `YUJIAN_FISH_RECOGNITION_FLOW` on
`codex/fish-recognition-flow` may continue scoped work with a non-overlapping main advance.
Read `harness/task_contracts/YUJIAN_FISH_RECOGNITION_FLOW.md`. The latest main owns authorization.
Daily work must match its trusted files and keep checkpoint files untouched relative to the common base.
Use --integration for promotion. PRs require latest main ancestry. Never auto-merge.
Keep source and state-only checkpoint commits separate on main, and verify the resulting head.
