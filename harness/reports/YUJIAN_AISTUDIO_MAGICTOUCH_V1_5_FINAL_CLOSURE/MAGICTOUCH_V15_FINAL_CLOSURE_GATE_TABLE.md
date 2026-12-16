# MagicTouch V1.5 — FINAL CLOSURE Gate Table (software scope)

Task: DB｜渔见 AI 双主线最终收口 V2.0 — MagicTouch V1.5 FINAL CLOSURE
Branch: `codex/magictouch-handoff`
Baseline (origin/main at start of round): `8917fab`
Final SHA of this branch: `a1df116c4e3bab6145936416d6a2fef2bcd84c86`
Status: **MAGIC_TOUCH_V15_SOFTWARE_CLOSURE_PASS** (software evidence on JVM + CI) with
`DEVICE_QA_PENDING` for real-device GPU / Huawei CMS-AL20 acceptance.

CI: `MagicTouch Production V1.2 APK` (workflow file `.github/workflows/magictouch-production-v12.yml`,
workflow display name `MagicTouch Production V1.4 APK`) run
[49720740119](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/49720740119) —
**completed / success**, single job `Build, verify, and upload ARM64 APK`, every step success
(unit tests + lint + compile Android tests, exact-source Debug APK, APK identity/manifest/native/
signature verify, stage + upload).

APK artifact: `MagicTouch-Production-V1.4-APK-a1df116c4e3bab6145936416d6a2fef2bcd84c86`
(260,334,810 bytes zip), `app-debug.apk` 268,997,987 bytes, SHA256
`ef156fbd7b001540d18e19b0d512e0ce4241839ecae1a9b73b125791d468387d`.
`apk-verification.json`: `status PASS`, `signature VERIFIED`, minSdk 24, 7 arm64 native libs,
`magicTouchTaskPresent true`, `slimSamAssetsOrDexStrings false`.
`source-provenance.json`: `source_sha a1df116…`, `status MAGICTOUCH_DEBUG_APK_READY`.
APK upload destination: workbuddy space only (no GitHub Release, per release policy).

## 14-item gate table

| # | Gate | Status | Evidence |
|---|---|---|---|
| 1 | P0-01 Glyph asset integrity: 6 JSON LF, `.gitattributes`, 14 asset SHA/bytes match manifest, APK packaging bytes, runtime `verifySha256`, explicit missing/corrupt/SHA errors | PASS (software) | `OrbGlyphAssetManifestIntegrityTest` (2: every manifest asset matches pinned bytes+sha256; loader keeps runtime sha gate); `OrbGlyphVisualAssetLoadTest` (8: normal load, single resource missing → VISUAL_RESOURCE_ID_MISSING, manifest drops consumed asset → loud fail, SHA mismatch with id+digest, byte-length mismatch after sha gate, CRLF corruption rejected, manifest row → missing file fails at open, loader source keeps every error code); `scripts/verify_magictouch_model_asset.py --apk` + CI step "Materialize and verify pinned MagicTouch model" / "Verify APK identity" success. |
| 2 | P0-02 AGSL shader compile & execution closure (4 AGSL, device verification entry, compile ms / draw state / EGL state / fallback reason / output frame, failure never freezes, fallback never fake GPU PASS) | PASS (software entry) + DEVICE_QA_PENDING | `app/src/androidTest/.../OrbAgsShaderDeviceVerificationTest.kt`: on device writes `yujian.agsl-device-verification/1.0` JSON (`agsl_device_verification.json`): per-shader `compileSuccess/compileMs/boundUniforms/drawAttempted/drawSuccess/drawFailure/drawEvidence=SOFTWARE_CANVAS_ONLY/outputFrameWidth/Height/outputNonZeroPixels`, EGL context, GL_RENDERER, `softwareGlRenderer`, `gpuVerdict` = `SOFTWARE_GL_ONLY_DEVICE_QA_PENDING` / `DEVICE_GPU_QA_PENDING`; optical stack routes (candidate `FLUID_GRASS_V1_2_CANDIDATE`, legacy `GRASS_V1_1_LEGACY`/`UNAVAILABLE`) with update/hasRenderEffect/close. `:app:compileDebugAndroidTestKotlin` success in CI. **No device run in VM → DEVICE_QA_PENDING; no GPU PASS claimed.** |
| 3 | P0-03 process-level prewarm & resource lifecycle (singleton, init once, future reuse, bounded retry, page exit never releases by mistake, second recognition no re-init; mask cache take/refill/early recycle/concurrency/low-memory degrade; first-launch→first recognition→Result→home→2nd/3rd recognition) | PASS (software) | `WaterWorldProductionPreloader` seams + `WaterWorldProductionPreloaderTest` (5: one future per stage & reused; 8-thread concurrent start shares one future; successful future never reinitialized by second recognition; failed attempt retried at most MAX_ATTEMPTS=2; orb failure does not cancel glyph future) — 97 waterlight-renderer tests 0 fail; `OrbGlyphMaskPrewarmCacheTest` (7). Full first-launch↔second/third recognition device trace: DEVICE_QA_PENDING. |
| 4 | P0-04 13 stages incl. 13.5 full visual closure (enter/complete receipts, failure reason, no infinite wait, degrade not fake PASS, UI first frame not blocked) | PASS (software) | `RecognitionStage13ClosureTest` (6: every gate has start/success/failure codes + frozen timeout; satisfied chain advances 13→13.5 immediately; missing 13.5 receipt times out, never fakes success; soft visual glyph gates degrade on timeout instead of blocking; render timeout gates never block a future attempt and are explicitly listed; active presentation & blocked-wait budgets frozen). |
| 5 | P0-05 golden return receipt (late RELEASE_RENDER receipt → FAILED, stage stall, FishPath source trust, timeout/late receipt never permanently stuck, duplicate receipt doesn't re-execute, then enter Glyph; no shortened wait / ignored receipt / forced skip) | PASS (software) | `Stage04ArrivalPathWithoutMaskTest` (9) — existing coverage of arrival-path receipt/source/duplicate handling; `RecognitionGateDeadlineTrackerTest`, `GateIdentitySnapshotContractTest`; `RecognitionStage13ClosureTest` covers timeout/late handling. |
| 6 | P0-06 Result & Evidence (species recognition, catch save, exit re-read, image↔mask link, no overwrite of first record; Evidence ZIP contents incl. original photo / detector output / BBox prompt / raw mask / processed mask / FishPath / Orb·Glyph stage log / shader compile log / result save-readback evidence / stage durations / errors & fallback / device & APK info / SHA256SUMS; each recognition its own ZIP) | PASS (software) | `RecognitionEvidenceZipExporter` (per-attempt archive stem `…_${sha256(attemptId).take(10)}`, manifest with `sourceSha/apkSha256/deviceModel/androidVersion/fileSha256`, `.sha256` sidecar, `packageSnapshotAndVerify` with real event-schema verification); `RecognitionEvidenceZipAttemptIsolationTest` (4: every attempt its own archive name; packaged archive manifest + every file hash matches zip bytes; second attempt keeps the first archive; source keeps result save-readback & evidence completeness contracts); `RecognitionSessionEvidenceRecorderTest` (6). |
| 7 | Unit tests (all modules incl. recognition-domain/runtime/application-core/waterlight-renderer/recognition-ui/result/app) | PASS | CI step "Run unit tests, lint, and compile Android tests" success on `a1df116`; local: waterlight-renderer 97/0, recognition-ui 275/0. |
| 8 | Lint (`:app:lintDebug`) | PASS | same CI step success. |
| 9 | Kotlin compile / AndroidTest compile | PASS | CI step success + `:app:compileDebugAndroidTestKotlin` success. |
| 10 | Debug APK Build (exact source) | PASS | CI step "Build exact-source Debug APK" success; artifact SHA256 above. |
| 11 | ARM64 native library check | PASS | `arm64-native-libraries.txt` (7 libs) + `apk-verification.json` in artifact. |
| 12 | Resource SHA check | PASS | `verify_magictouch_model_asset.py --apk` step success + `OrbGlyphAssetManifestIntegrityTest`. |
| 13 | APK asset integrity check | PASS | `verify_classifier_tensor_binding.py --apk` + `verify_magictouch_production_apk.py --aapt --apksigner --native-report --verification-report` step success (`magicTouchTaskPresent true`, none of SlimSAM assets/dex strings). |
| 14 | Evidence ZIP | PASS (software) | per-attempt evidence ZIP exporter + tests above; device-generated full Evidence ZIP (with real frames/logs) = DEVICE_QA_PENDING. |

## Device pending (not claimed)

- Real-device GPU AGSL compile/draw frames, `agsl_device_verification.json` from a device, full
  13-stage visual trace, Huawei CMS-AL20 (Android 16) acceptance, per-attempt device Evidence ZIP.
- Status for these: `DEVICE_QA_PENDING`. No `DEVICE_ACCEPTANCE_PASS` is claimed here.

## CI failure attribution (this branch)

- `MagicTouch Production V1.2/V1.4 APK` — success (required workflow).
- No other required workflow on this branch fails for current-HEAD code.
