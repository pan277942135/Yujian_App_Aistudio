# Aistudio Cloud Environment and Build Readiness

## Authority and source lock

- Canonical repository/branch: `pan277942135/Yujian_App_Aistudio` / `main`.
- Build source SHA: `6c04d914942a855b730b297c8ac6f1222277b450` (verified in Aistudio history).
- Control-plane revision: `0777dca80f5a52438cb0b88da3d48565fd1c2ebc`.
- Main base SHA at task start: `86ba5a89327c615932ba575184a2ab11aba789fe`.
- Static governance/design reference only: `pan277942135/Yujian_App@38e7230dfe6e5409c511bd41386d5f3af3cf0d56`.
- The protected SOURCE LOCK is at `/tmp/aistudio-source-lock-20261210T134724Z`; its manifest, archive, and tracked patch hashes are recorded in `WORK_EXECUTION_STATE.json`.
- SOURCE LOCK manifest SHA-256: `55eec8caa2d4aad4285617e9b71fcdbc30698d9f4f8dc7508ce9c662d3ba00ce`; archive SHA-256: `c87350b7bbb4555c1ea1741f1b6224738b8031a1b0fb431f34d376c89c940019`; tracked patch SHA-256: `59122310de6f649702448b8625104f33af6f48846294d603bb52ede0eba8c0df`.
- All 514 original paths were classified in `AISTUDIO_SOURCE_LOCK_DISPOSITION_20261210.csv`: 507 additions and 7 tracked modifications. Project/Work state files were archived as historical reference and rebuilt locally. Four unrelated dynamic/acceptance artifacts were retained only as historical references. The remaining control-plane, contract, design, and product files were retained with explicit dispositions. WorkBuddy R2.3 production code remains in the repository history and was not edited for this environment task.
- Disposition counts: 2 `ARCHIVE_SOURCE_AND_REBUILD_LOCALLY`; 4 `HISTORICAL_REFERENCE_ONLY`; 17 `KEEP_AND_LOCALIZE`; 15 `KEEP_AND_REGISTER_AS_STATIC_REFERENCE`; 2 `KEEP_AND_REGISTER_AS_STATIC_TOOL`; 17 `KEEP_AS_EXTERNAL_STATIC_CONTRACT`; 457 `KEEP_AS_UPSTREAM_STATIC_REFERENCE`.

## Environment setup

- JDK: OpenJDK 21.0.13. The image had the matching JRE but lacked `javac`; the installer adds only the matching JDK tools and links the existing JRE files. The runtime overlay is under `/workspace/.aistudio-toolchains/` and is not committed.
- Gradle Wrapper: 9.3.1.
- Android SDK: Platform 35; Build Tools 35.0.0; Platform Tools / ADB 37.0.3. SDK licenses report accepted.
- Python: PyYAML 6.0.3; repository has no Python dependency manifest, and validators use PyYAML plus the standard library.
- Current Gradle configuration has no NDK, CMake, or `externalNativeBuild` requirement.
- Gradle dependencies were reachable with `./gradlew help --refresh-dependencies --no-daemon`.
- GitHub Main read preflight passed. The non-mutating `git push --dry-run` passed before delivery.
- Reusable files: `install_aistudio_environment.sh` and `aistudio-env.sh` in this directory. The installer checks SDK versions/licenses, Python dependency, free space, wrapper/dependency reachability, and GitHub Main read/push access. It does not copy from Yujian_App or write project state.

## Admission and Android build

| Gate | Result | Evidence |
| --- | --- | --- |
| Control Plane Registry | PASS | Canonical Aistudio repository, six layers, static references registered |
| Feature Matrix | PASS | 15 features, 20 journeys, 22 routes, 0 gaps |
| Phase / Task State Machine | PASS | 10 phases, 89 tasks |
| Unified Contract | PASS | 89 task bindings, 48 gates, 0 structural errors / gaps |
| Project Master State | PASS | Aistudio-local source and execution baseline |
| Work Execution State | PASS | Aistudio repository/branch, valid source and control-plane provenance |
| Source SHA provenance | PASS | Source SHA exists in Aistudio history; it does not self-reference its state checkpoint |
| Control Plane Revision provenance | PASS | Revision exists in Aistudio history and precedes the checkpoint |
| `./gradlew --version` | PASS | Gradle 9.3.1, JDK 21.0.13 |
| `./gradlew projects` | PASS | 8 Android/JVM modules listed |
| `./gradlew test` | PASS | 777 tests; 0 failures, 0 errors, 0 skipped |
| `./gradlew :app:lintDebug` | PASS | 40 warnings, 0 errors; HTML at `app/build/reports/lint-results-debug.html` |
| `./gradlew :app:assembleDebug` | PASS | Debug APK built |
| `./gradlew :app:assembleDebugAndroidTest` | PASS | AndroidTest APK compiled; no device execution claimed |

### APK artifacts

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Debug APK bytes: `172181360`
- Debug APK SHA-256: `9fd8bd68a869c8168ce4fea3706a74a7c4c1e2b50c0837e867478a32e2eb1ac7`
- AndroidTest APK: `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`
- AndroidTest APK bytes: `4664033`
- AndroidTest APK SHA-256: `8dddef6e5c7698fdf3276e6c8f1cf00e21a97f3de357d9bbb29cff8469261822`
- Both artifacts were built from Aistudio source SHA `6c04d914942a855b730b297c8ac6f1222277b450`.

## Runtime boundary and handoff

- `API36_RUNTIME=NOT_RUN_INFRA_UNAVAILABLE`: `/dev/kvm` is absent. No TCG emulator was started.
- `REAL_DEVICE=NOT_RUN_USER_SIDE_REQUIRED`: Huawei CMS-AL20 / Android 16 evidence remains user-side.
- `adb version` passes. An `adb devices` probe could not start the server because `/home/agent/.android` is read-only; no device runtime was performed.
- Task completion marker: `AISTUDIO_CODEX_ENV_BUILD_READY_DEVICE_RUNTIME_PENDING`.
- Environment publication marker: `ENVIRONMENT_PUBLISH_PENDING_USER_ACTION`. Saving the configuration draft does not publish it.
- Next Work: `YUJIAN_SLIMSAM_PERFORMANCE_CLOSURE_R2_3` (P8), using the existing Aistudio implementation and independently closing only remaining test/performance/APK/device evidence.

## Latest R2.4 Mainline host build

- Exact source: `fd91c071b4bde3fb2bb4bf8ba4e5fe6efb1b283e`; C15 local build completed and GitHub Android CI run `48617628706` passed on 2026-12-10. C15 Admission run `48617628945` correctly failed closed on stale Work source `b21a97f...`; the current checkpoint is being advanced before rerunning Admission.
- `./gradlew test`: 787 passed, 0 failures, 0 errors, 0 skipped; `:app:lintDebug`: 0 errors / 40 warnings.
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`, 172,199,048 bytes, SHA-256 `90d144c46c0522cd0b1b8573a6d2552a7ff47f2da37fe40c858e0b6a6b358b1c`.
- AndroidTest APK compiled only: 4,664,057 bytes, SHA-256 `c4124dff0bb9c9b284343c3b5afe003260870e34bfb4cfc09d8c4f0a4bc01bcc`.
- APK model trace binds the Debug APK to the exact source SHA; package checks and APK Signature Scheme v2 verification passed.
- Runtime boundary remains `API36_RUNTIME=NOT_RUN_INFRA_UNAVAILABLE` (`/dev/kvm` absent) and Huawei CMS-AL20 / Android 16 acceptance remains user-side.
- Environment publication remains `ENVIRONMENT_PUBLISH_PENDING_USER_ACTION` until the latest saved draft is reviewed, saved, and published by the user.
