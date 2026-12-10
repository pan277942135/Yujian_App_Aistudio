# Aistudio Independent Control Plane and Codex Environment Admission V1

## Objective

Establish the existing six-layer governance system as the local authority for `pan277942135/Yujian_App_Aistudio` on `main`, then verify this Cloud environment and the Android build workflow against real Aistudio commits.

## Required evidence

- A source-lock archive and a per-path classification for every pre-existing change.
- Aistudio Registry, Feature Matrix, Phase / Task State Machine, Unified Contract, Project Master State, and Work state all identify Aistudio as canonical.
- Source and control-plane provenance resolve to actual Aistudio commit objects; the Work checkpoint never uses its own commit as `source_sha`.
- `python scripts/validate_control_plane_admission.py` passes on a state checkpoint and again on its exact `main` head.
- JDK 21, Android SDK Platform 35, Build Tools 35.0.0, Platform Tools / ADB, and the repository Gradle Wrapper are available. Check for NDK/CMake requirements from the current Gradle configuration before installing them.
- After Admission passes, execute Wrapper version, project list, JVM tests, Debug lint, Debug APK build, and AndroidTest APK compilation. Record actual test counts, failures, APK path/size/SHA256, and build source SHA.
- Mark API36 device runtime `NOT_RUN_INFRA_UNAVAILABLE` when `/dev/kvm` is absent. Huawei CMS-AL20 / Android 16 runtime acceptance remains user-side evidence.
- Save reusable, idempotent Cloud installation and start instructions; report environment publication as pending until the user saves and publishes the draft.

## Boundaries

- Do not modify `pan277942135/Yujian_App`.
- Do not import another repository's active Work state, runtime evidence, or unverified acceptance result.
- Do not modify Detector, Classifier, SlimSAM model, mask quality gates, FishPath, Orb waterlight, Result business behavior, or R2.3 performance instrumentation.
- Preserve completed R2.3 implementation work. After this task, continue `YUJIAN_SLIMSAM_PERFORMANCE_CLOSURE_R2_3` from the actual Aistudio source and evidence.
- Do not force-push, rewrite history, merge unrelated histories, skip validators, or hard-code a passing result.
