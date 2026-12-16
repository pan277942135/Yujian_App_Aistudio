# DB｜渔见 AI 双主线软件最终验收报告 (V2.0)

Date: 2026-12-16
Scope: MagicTouch V1.5 FINAL CLOSURE × KF00 Aqua Glass V2.2 R2 FINAL CLOSURE — **software scope**
(no device in the cloud VM; device items are `DEVICE_QA_PENDING`).

**Verdict: `INTEGRATION_READY`** — both tracks passed their software closure gates. Integration
branch work follows (see §3); Main is untouched (`8917fab`).

## 1. Per-track acceptance table

| Field | MagicTouch V1.5 | KF00 Aqua Glass V2.2 R2 |
|---|---|---|
| Branch | `codex/magictouch-handoff` | `codex/kf00-aqua-glass-v22-clean-home` |
| Final code SHA | `a1df116c4e3bab6145936416d6a2fef2bcd84c86` | `b8ef1b31fcbd487e8d33ab56abc69cd7ca48844f` |
| Final branch HEAD | `1adebf20ddffd3a3e7e58331874fd8fefb3686a8` (docs-only, does not trigger CI) | `9e4fbee71dfe0aedfcd3d623b249e593451fa913` (docs-only, does not trigger CI) |
| Baseline SHA (origin/main) | `8917fab3d6c98b37fae8af2ee3aa611154b71fa7` | `8917fab3d6c98b37fae8af2ee3aa611154b71fa7` |
| CI Run | `MagicTouch Production V1.2 APK` **run 49720740119** — completed / **success**, all steps success on `a1df116` | `Android CI` **run 49724009346** — completed / **success**, job `build` all steps success on `b8ef1b3` |
| APK | artifact `MagicTouch-Production-V1.4-APK-a1df116c4e3bab6145936416d6a2fef2bcd84c86` → `app-debug.apk`, 268,997,987 bytes | artifact `YuJian-debug-b8ef1b31fcbd487e8d33ab56abc69cd7ca48844f-MODEL_CROP_M1_v0.2` → `app/build/outputs/apk/debug/YuJian-debug.apk`, 309,054,737 bytes |
| APK SHA256 | `ef156fbd7b001540d18e19b0d512e0ce4241839ecae1a9b73b125791d468387d` | `16a6500da3e21daf5f961293e01daf8b9e90cd94861452ca8d8636c613f33fe4` |
| Unit tests | CI step success; local waterlight-renderer 97/0, recognition-ui 275/0 | CI step `Unit tests (all source modules)` success; local `ui.home.*` 192/0/0 |
| Lint | CI step success (`:app:lintDebug`) | CI step `Android lint` success |
| AndroidTest | CI step "Run unit tests, lint, and compile Android tests" success (`:app:compileDebugAndroidTestKotlin`), new `OrbAgsShaderDeviceVerificationTest` compiled | CI step `Compile Android runtime test APK` success, new `AquaGlassSubcomposeLayoutProbeTest` compiled (device run pending) |
| Evidence ZIP | per-attempt evidence ZIP exporter + `RecognitionEvidenceZipAttemptIsolationTest` (4) + `RecognitionSessionEvidenceRecorderTest` (6); device-generated full ZIP = DEVICE_QA_PENDING | R2 evidence fields/dumps in `AquaGlassEvidenceDumpTest` (3) + `AquaGlassMetrics.snapshot()` (NOT_MEASURED honesty); real GPU/device sampling = DEVICE_QA_PENDING |
| Open items | device GPU/AGSL frames, full 13-stage device trace, CMS-AL20 acceptance, per-attempt device Evidence ZIP | B0–B3 visual calibration & sampling device evidence, SubcomposeLayout device run, real-fish RenderPlan evidence, CMS-AL20 metrics; legacy NH01 workflow debt (not blocking) |
| Device verification | `DEVICE_QA_PENDING` (no device in VM) | `DEVICE_QA_PENDING` (no device in VM) |
| Status | `MAGIC_TOUCH_V15_SOFTWARE_CLOSURE_PASS` | `KF00_V22_R2_SOFTWARE_CLOSURE_PASS` |

## 2. Gate detail (one-line evidence)

- MagicTouch: 14-item table in `harness/reports/YUJIAN_AISTUDIO_MAGICTOUCH_V1_5_FINAL_CLOSURE/MAGICTOUCH_V15_FINAL_CLOSURE_GATE_TABLE.md` — all 14 PASS (software), device items `DEVICE_QA_PENDING`.
- KF00: R2-01…R2-09 ledger in `docs/kf00/aqua_glass_v22/KF00_AQUA_GLASS_V22_R2_CLOSURE_STAGE_REPORT.md` — all PASS (software); `ci/kf00-r26-gate`/`a8a47ae` reviewed and NOT merged (old `GeminiCatchCarousel` path no longer production; 320×480 conflict resolved by the inherited solver); legacy workflows (W1/W4/W5/Design Manager Pages/Design Governance) fail on missing legacy scripts absent from the whole repo, not current-HEAD regressions.
- KF00 branch-level record: `docs/kf00/aqua_glass_v22/KF00_SOFTWARE_FINAL_ACCEPTANCE_REPORT.md`.

## 3. Integration readiness

**`INTEGRATION_READY`** — both software gates passed; next step is the integration branch
`integration/magictouch-v15-kf00-aquaglass` from latest `main` (`8917fab`), in order:
lock MagicTouch V1.5 SHA → integrate → verify launch/prewarm/model init → lock KF00 SHA →
integrate → resolve `AndroidManifest`/`YujianApplication.kt` conflicts → unified init order →
unified GPU lifecycle → unified Bitmap lifecycle → cross-track regression → single CI APK
`YuJian_Integration_MagicTouch_V15_KF00_AquaGlass.apk` → status
`INTEGRATION_APK_READY_DEVICE_PENDING`. **Not merged to Main.**

`DEVICE_ACCEPTANCE_PASS` is NOT claimed (device acceptance is the user's on HUAWEI CMS-AL20 /
Android 16).
