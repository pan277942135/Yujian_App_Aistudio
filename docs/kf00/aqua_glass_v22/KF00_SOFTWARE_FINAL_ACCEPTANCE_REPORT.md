# KF00 Aqua Glass V2.2 R2 — Software Final Acceptance (branch-level)

Branch: `codex/kf00-aqua-glass-v22-clean-home`
Final SHA: `b8ef1b31fcbd487e8d33ab56abc69cd7ca48844f`
Baseline (origin/main): `8917fab3d6c98b37fae8af2ee3aa611154b71fa7`

| Field | Value |
|---|---|
| CI Run | Android CI [49724009346](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49724009346) — completed / success, job `build` success (all steps: Unit tests (all source modules) incl. `:app:testDebugUnitTest`, Assemble debug APK, Compile Android runtime test APK, Android lint, Compile Release Kotlin, packaged asset/model/AI Orb verification, uploads) |
| APK artifact | `YuJian-debug-b8ef1b31fcbd487e8d33ab56abc69cd7ca48844f-MODEL_CROP_M1_v0.2` → `app/build/outputs/apk/debug/YuJian-debug.apk`, 309,054,737 bytes |
| APK SHA256 | `16a6500da3e21daf5f961293e01daf8b9e90cd94861452ca8d8636c613f33fe4` |
| Unit tests | CI: Unit tests (all source modules) success; local `:app:testDebugUnitTest --tests "com.yujian.ai.ui.home.*"` 192 tests / 0 fail / 0 error |
| Lint | CI step `Android lint` success |
| AndroidTest | CI step `Compile Android runtime test APK` success; new `AquaGlassSubcomposeLayoutProbeTest` compiled; device run = DEVICE_QA_PENDING |
| Package | `com.yujian.ai.uiv2`, versionCode 6, versionName `2.3.3-orb-wake-v1.1-20261103` |
| Status | **KF00_V22_R2_SOFTWARE_CLOSURE_PASS** + `DEVICE_QA_PENDING` |

## Legacy workflow attribution (not code regressions; verified on this HEAD)

The failing workflow files reference scripts that do not exist in the repository at all
(`git ls-tree origin/main scripts/design/` and full-repo find both show them absent; never
committed in history):

| Workflow | File | Failing step | Reason |
|---|---|---|---|
| Page Freeze Pipeline W1 Contract | `.github/workflows/page-freeze-pipeline-w1-contract.yml` | Install schema dependencies | `scripts/design/requirements_nh01_cloud.txt` missing |
| Page Freeze Pipeline W4 Evidence | `.github/workflows/page-freeze-pipeline-w4-evidence.yml` | Install page validator dependencies / Generate evidence | same + `scripts/design/page_freeze_runner.py` missing |
| W5 Empty Home Chromium Matrix | `.github/workflows/w5-empty-home-matrix.yml` | Install page validation dependencies | same missing requirements file |
| Design Manager Pages | `.github/workflows/design-manager-pages.yml` | Validate NH01 structured bundle | same missing requirements file + no `page-resource-binding-report.json` |
| Design Governance | `.github/workflows/experience-governance.yml` | Verify neutral non-NH01 structured DOM workspace fixture | `scripts/design/tests/fixtures/non_nh01_workspace_fixture.js` missing |
| NH01 Gemini Native V3 Runtime / nh01-cloud-runtime | `.github/workflows/nh01-cloud-runtime.yml` | skipped / legacy | references the same removed legacy NH01 tooling |

Why not blocking: none of these workflows build the app, compile Kotlin, or run unit tests; they
call removed NH01 cloud page-freeze tooling. The required `Android CI` (which builds the APK and
runs the unit tests) is green on the exact final SHA. Owner boundary: repository workflow owner
(cleanup of obsolete NH01 design-governance workflow files). Required-but-failing: none.

Passing supporting workflows on this HEAD: `Normal Home Spec Governance` success,
`control-plane-admission` success.

## Device pending

`DEVICE_QA_PENDING`: real GPU AGSL frames, B0–B3 visual calibration/sampling evidence, SubcomposeLayout
device run, real-fish RenderPlan/crop-loss evidence, Huawei CMS-AL20 (Android 16) metrics
(first frame, decode, cache hit rate, scroll FPS, P95, bitmap peak, GPU release) — no device in VM.

## R2 closure ledger

See `docs/kf00/aqua_glass_v22/KF00_AQUA_GLASS_V22_R2_CLOSURE_STAGE_REPORT.md` (R2-01…R2-09 with
evidence per item, `a8a47ae` review, legacy workflow attribution) and
`KF00_AQUA_GLASS_V22_R2_DELIVERY_REPORT.md`.
