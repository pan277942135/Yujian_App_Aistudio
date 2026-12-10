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

Product work is Mainline-only. Do not force push, rewrite history, merge unrelated histories, or disable a validator. Commit authorized changes only after the exact-source gates pass.

## Source and product boundaries

- Inherit applicable design authorities, contracts, and test standards as references. Record their upstream repository and exact source commit.
- Embedded upstream issue links, CI run IDs, APK records, runtime results, and `PASS` values remain historical references. They are not Aistudio acceptance evidence until independently verified against an Aistudio source SHA.
- Preserve WorkBuddy R2.3 production code. Environment and admission work must not change Detector, Classifier, SlimSAM model, mask quality gates, FishPath, Orb waterlight, Result business behavior, or R2.3 performance instrumentation.
- Never repeat completed R2.3 implementation work. The next Work after environment admission is `YUJIAN_SLIMSAM_PERFORMANCE_CLOSURE_R2_3`; first inspect its actual Aistudio code, test, performance, and APK evidence.

## Android environment and verification

Use JDK 21, Android SDK Platform 35, Build Tools 35.0.0, Platform Tools / ADB, and the Gradle Wrapper version declared by this checkout. Set `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_SDK_ROOT`, `ANDROID_USER_HOME`, `GRADLE_USER_HOME`, and `PATH` from the saved Cloud setup instructions. Do not reinstall components that are already present.

After admission passes, run the required Gradle checks from the repository root:

```bash
./gradlew --version
./gradlew projects
./gradlew test
./gradlew :app:lintDebug
./gradlew :app:assembleDebug
./gradlew :app:assembleDebugAndroidTest
```

Report actual test counts and failures, APK path, size, SHA256, and build source SHA. Do not describe AndroidTest compilation as device execution. If `/dev/kvm` is unavailable, mark API36 runtime `NOT_RUN_INFRA_UNAVAILABLE`; do not run long TCG emulation. Real Huawei CMS-AL20 / Android 16 acceptance is user-side evidence and must not be fabricated.
