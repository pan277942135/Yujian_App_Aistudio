# YuJian Mainline Baseline V1.0

**Task:** `YUJIAN_MAINLINE_BASELINE_CONSOLIDATION_V1`
**Result:** `BASELINE_CODE_AND_EXACT_HEAD_CI_PASS_EXTERNAL_GITHUB_FINALIZATION_BLOCKED`
**Code baseline:** `cea24b53556fb1c83a65fda8b6da671a75dc68ad`
**Control-plane commit:** `ef6adfdc854a0715c745d916a9b763966bfe85c9`

## Mainline baseline

- Main was advanced by two normal fast-forward pushes: Main-only static controls (`ef6adfdc854a0715c745d916a9b763966bfe85c9`), then one squash snapshot of the PR source (`cea24b53556fb1c83a65fda8b6da671a75dc68ad`). The code snapshot is a single-parent child of the static-control commit.
- The Git source tree had 2,621 tracked paths; all are present in the snapshot. The inventory verifies all 2,625 non-inventory indexed paths and reports no mode, blob, content, or missing-path mismatch. The source branch and existing worktrees were preserved.
- The Git graph contains 205 source commits since the common ancestor; GitHub’s PR page displays 201. The Git graph was used for source locking; the discrepancy is retained here.
- The source snapshot contains eight Gradle modules with an acyclic dependency graph. The resource manifest covers 328 files totaling 139,168,486 bytes. Frozen contract checksums and package validation passed.
- Main promotion tests: 8/8; Work provenance tests: 11/11; failure-gate tests: 8/8; model bootstrap tests: 3/3. Exact-source model bootstrap and `CLASSIFIER_REAL_TFLITE_TENSOR_BINDING_GATE` passed.

## Exact-HEAD CI and APK artifact

- Control Plane Admission Run [#1727](https://github.com/pan277942135/Yujian_App/actions/runs/46375094200): **SUCCESS**.
- Android CI Run [#4265](https://github.com/pan277942135/Yujian_App/actions/runs/46375094171) for `cea24b53556fb1c83a65fda8b6da671a75dc68ad`: **SUCCESS**. All source-module JVM tests, AndroidTest APK compilation, Debug APK assembly, packaged model/resource checks, classifier tensor binding, model trace export, Android Lint, Release Kotlin compilation, and artifact uploads passed.
- The installable Debug artifact is [`YuJian-debug-cea24b53556fb1c83a65fda8b6da671a75dc68ad-MODEL_CROP_M1_v0.2`](https://github.com/pan277942135/Yujian_App/actions/runs/46375094171#artifacts); GitHub lists artifact ID `15357455158`, size **187 MB**, archive digest `sha256:2fdb75090366b4e78bedf0ead40d02d5124ee48390aba82e8dc9bb93e6c752aa`. This is the Actions artifact archive digest, not the APK’s inner SHA256.
- The Actions artifact download endpoint returned HTTP 404 in this signed-out session. The actual APK file SHA256 and byte size were therefore not read and are not claimed. The public `api.github.com` route is blocked by this environment proxy; the `GH_TOKEN` override is invalid and no `gh` login is configured.
- Main’s workflow conditions did not run API36 business smoke. No emulator/device runtime, AUTO, Mask, Fish Path, Result 13.5, or five-cycle PASS is claimed.

## Tag and PR #346

- Annotated tag [`yujian-mainline-baseline-2026-11-30`](https://github.com/pan277942135/Yujian_App/tree/yujian-mainline-baseline-2026-11-30) was pushed and verified. It peels to `cea24b53556fb1c83a65fda8b6da671a75dc68ad`.
- PR [#346](https://github.com/pan277942135/Yujian_App/pull/346) remains Draft/Open at source head `38097b5c5a72beb4fe5d3f9a5a24e6d970e63336`. Its source branch was not changed. No comment was posted and the PR was not closed because the signed-out page reports `canClose=false`; GitHub CLI has no valid API login in this environment.

## Remaining items

1. Restore authenticated GitHub Actions artifact read access; download the artifact and verify the APK file SHA256 and byte size.
2. Restore GitHub pull-request/issue write access; post the baseline comment and close PR #346, keeping its source branch intact.
3. A non-blocking Unified Contract gap remains: `recognition_result_v1:runtime` references the old `app/.../RecognitionResultScreen.kt` path; the current file is under `recognition-result-ui`. Unified Contract structural errors are 0; this report does not modify the frozen contract.
4. Physical-device and API36 runtime acceptance remain pending and require a later device/runtime task.

The code baseline is **ready for device testing**. The overall Work remains blocked on authenticated APK artifact readback and PR administration.
