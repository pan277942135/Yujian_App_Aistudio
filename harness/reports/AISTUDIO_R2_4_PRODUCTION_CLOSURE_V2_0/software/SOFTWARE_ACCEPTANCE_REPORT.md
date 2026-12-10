# R2.4 Exact-source Software Acceptance

Recorded: 2026-12-10 (client date).

## Source identity

- Repository / branch: `pan277942135/Yujian_App_Aistudio` / `main`
- Exact build source SHA: `fd91c071b4bde3fb2bb4bf8ba4e5fe6efb1b283e`
- Gradle Wrapper: 9.3.1; JDK: OpenJDK 21.0.13
- Android SDK Platform 35; Build Tools 35.0.0; Platform Tools / ADB 37.0.3-16887417
- Python dependency: PyYAML 6.0.3; NDK/CMake are not required by the current Gradle configuration.
- The idempotent installer passed SDK/license, Python dependency, free-disk, Gradle dependency reachability, and GitHub Main read checks. The same installer was exercised before the latest code push; Main writes were verified by successful fast-forward pushes of commits `def4133`, `5024e6e`, and `fd91c07`.

## Executed exact-source gates

These commands ran from the exact source SHA above after bootstrapping the Main-committed model assets into a build-scoped snapshot:

```bash
./gradlew --version
./gradlew projects --no-daemon --console=plain
./gradlew test :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest \
  --rerun-tasks --no-daemon --console=plain --max-workers=1
bash scripts/ci/run_android_module_unit_tests.sh "$YUJIAN_AAPT2"
./gradlew :application-core:assembleDebugAndroidTest \
  :waterlight-renderer:assembleDebugAndroidTest \
  :recognition-ui:assembleDebugAndroidTest --no-daemon --console=plain --max-workers=1
./gradlew :app:compileReleaseKotlin --no-daemon --console=plain --max-workers=1
bash scripts/android_runtime/tests/test_contract.sh
```

| Gate | Result |
|---|---|
| `./gradlew --version` | PASS — Gradle 9.3.1, JDK 21.0.13 |
| `./gradlew projects` | PASS — 8 modules listed |
| `./gradlew test` | PASS — 787 tests, 0 failures, 0 errors, 0 skipped |
| `:app:lintDebug` | PASS — 0 errors, 40 warnings |
| `:app:assembleDebug` | PASS |
| `:app:assembleDebugAndroidTest` | PASS — compiled only, not executed |
| Additional AndroidTest APKs | PASS — `application-core`, `waterlight-renderer`, `recognition-ui` compiled |
| `:app:compileReleaseKotlin` | PASS |
| CI module test runner | PASS — all 8 source module tasks |
| Fake-ADB harness contract | PASS — expected infrastructure/artifact/test/evidence classifications only |
| APK asset/provenance checks | PASS — launcher, production classifier/detector, tensor binding, Capture/Processing rasters, AI Orb WebP, APK model trace and full-surface bundle |

There were no failed unit tests. The 40 lint findings are warnings, not build errors. The detector validator reports `golden_cases=NOT_RUN_MISSING_MAIN`; no production Detector golden-case execution is claimed.

## APK artifacts

| Artifact | Path | Bytes | SHA-256 |
|---|---|---:|---|
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | 172,199,048 | `90d144c46c0522cd0b1b8573a6d2552a7ff47f2da37fe40c858e0b6a6b358b1c` |
| AndroidTest APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | 4,664,057 | `c4124dff0bb9c9b284343c3b5afe003260870e34bfb4cfc09d8c4f0a4bc01bcc` |

- APK package: `com.yujian.ai.uiv2`.
- APK model trace embeds source SHA `fd91c071b4bde3fb2bb4bf8ba4e5fe6efb1b283e` and matches the actual APK SHA above.
- Debug APK signature verified with APK Signature Scheme v2. Debug signer certificate SHA-256: `dba629e10c963cb6791c79eb4dfbb5fb5ef103fcea99d4542fcb175d91d48df0`.
- Classifier model SHA-256: `29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18`.
- Detector ONNX SHA-256: `98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1`.
- SlimSAM encoder/decoder SHA-256: `cce23c7b2e5d4f330932738fb67ba518e04b0d99ccdd1cccd22a7da4e01f2971` / `cb90b279f549d2cab7fd6e20c38522438c65d84bdcca3d2a764cff7d857fdce2`.

The APK file is available at the Debug APK path above. Detailed invocation output is in [`../ci/exact_latest_build_and_acceptance.log`](../ci/exact_latest_build_and_acceptance.log); the C13 first-attempt packaging failure and bootstrap record are retained as historical execution logs.

## Iteration history and resolved CI findings

- The first C13 build completed tests, lint, APK assembly and AndroidTest compilation, then its packaged-assets step failed because the copied verifier imported `scripts/build_android_qa.py`, which is absent from Aistudio Main. The verifier was localized to Aistudio’s existing `production_model_contract.py`; the exact-source C15 packaged APK checks now pass.
- GitHub Android CI passed on C14 after that repair (run `48616886315`). C15 Android CI was running at report preparation; its result is recorded in the follow-up Mainline report/state once complete.
- Control-plane Admission on C15 was rejected because Work state still pointed at the earlier product source `b21a97f`; no PASS was inferred. This report accompanies the C15 source evidence while the state checkpoint advances to C15, after which the unique Admission entrypoint is rerun. The stale-state run is retained in GitHub Actions history (`48617628945`).
- C13 design-workflow failures came from those upstream pipelines being triggered by Aistudio’s NH01 static validator and workflow-file edits. The path filters were scoped in C15. The Aistudio Normal Home governance run on C13 passed (`48613796431`).

## Runtime boundary and remaining acceptance

- `API36_RUNTIME=NOT_RUN_INFRA_UNAVAILABLE`: `/dev/kvm` is absent. No TCG emulator was started.
- `ANDROIDTEST_EXECUTION=NOT_RUN_INFRA_UNAVAILABLE`: instrumentation was compiled but not run.
- `REAL_DEVICE=NOT_RUN_USER_SIDE_REQUIRED`: Huawei CMS-AL20 / Android 16 UI, save/readback, real Result Evidence export, five-cycle timing/memory, and visual checks remain user-device acceptance. Use [`DEVICE_QA_RUNBOOK.md`](DEVICE_QA_RUNBOOK.md) with the exact APK SHA above.
- Historical APK `77079437ce2cbafba2dc1e9e5e23985190e8fa43fbe45667bf20513867d49bae` and `YuJian_Recognition_Evidence_4bd0118341ca.zip` remain unavailable; the Phase 1 work is L2 source reproduction only.
- Result UI persistence, live ORT `Session.run()` and Timing evidence, measured performance/memory, and independent production acceptance remain open. No product-runtime PASS is claimed from host tests or fake-ADB cases.
- Cloud environment publication remains `ENVIRONMENT_PUBLISH_PENDING_USER_ACTION`; a saved setup draft does not publish or apply the environment.

**Status:** host software and Android build gates pass on exact source `fd91c071b4bde3fb2bb4bf8ba4e5fe6efb1b283e`; R2.4 production/device acceptance remains blocked on real runtime evidence.
