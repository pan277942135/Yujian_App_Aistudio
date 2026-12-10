# R2.4 Exact-Source Software Acceptance

Recorded: 2026-12-10

## Source identity

- Repository / branch: `pan277942135/Yujian_App_Aistudio` / `main`
- Product source SHA: `b21a97f718ead46c38c58ca2a316ad34a5d3acc1`
- APK package/version: `com.yujian.ai.uiv2`, versionCode `6`, versionName `2.3.3-orb-wake-v1.1-20261103`
- Build timestamp: `2026-12-10T16:55:06.967895517Z`
- Encoder model SHA-256: `cce23c7b2e5d4f330932738fb67ba518e04b0d99ccdd1cccd22a7da4e01f2971`
- Decoder model SHA-256: `cb90b279f549d2cab7fd6e20c38522438c65d84bdcca3d2a764cff7d857fdce2`

The full product SHA was located in seven DEX files inside the built Debug APK.

## Environment and exact-source checks

- Gradle Wrapper: 9.3.1
- JDK: OpenJDK 21.0.13
- Android SDK Platform: 35
- Android Build-Tools: 35.0.0
- ADB: 37.0.3-16887417
- Python YAML dependency: PyYAML 6.0.3
- NDK/CMake: not required by the current Gradle configuration
- Free space observed: approximately 55 GiB
- `/dev/kvm`: unavailable

Commands completed on the committed product source:

```bash
./gradlew --version
./gradlew projects --no-daemon --console=plain
./gradlew test :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --rerun-tasks --no-daemon --console=plain
```

Result: all 317 Gradle actions executed; build succeeded.

| Gate | Result |
|---|---|
| JVM/unit tests | 787 passed, 0 failures, 0 errors, 0 skipped |
| Debug Lint | PASS, 0 errors, 40 warnings |
| Debug APK | PASS |
| AndroidTest APK compilation | PASS; APK assembled, not executed |
| API 36 / Android Runtime | `NOT_RUN_INFRA_UNAVAILABLE` |

## APK artifacts

| Artifact | Path | Bytes | SHA-256 |
|---|---|---:|---|
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | 172,199,112 | `69e3261c3a8b2185a2f1f715a9b402a1f019654785b94a789644a5fcbd81d4ae` |
| AndroidTest APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | 4,664,093 | `20d7464dc02d56004f555fcad6f9f2fb381a235eae4f395adbf3491a81303c55` |

The Debug APK passed `apksigner verify`; it has one Android Debug signer and verifies with APK Signature Scheme v2. Signer certificate SHA-256: `dba629e10c963cb6791c79eb4dfbb5fb5ef103fcea99d4542fcb175d91d48df0`.

## Software repair evidence

- F01 C0 red assertions captured the direct Result terminal and legacy handoff gating failures. The current exact-source suite includes identity, snapshot, navigation, form draw, and terminal-contract checks.
- F02 C0 Result ZIP reproduction failed to include its Attempt Timing row. The current suite exercises the production event journal, Attempt-owned timing store, Result-route resolver, ZIP writer, and independent ZIP parsing with a synthetic event fixture. This is L2 wiring evidence, not a live ORT event capture.
- F03 tests exercise the production fair Native admission gate, single-flight identity behavior, queued cancellation, close rejection, and lease release. They do not execute native ORT `Session.run()` in this environment.
- F04 source retains bounded one-photo embedding cache and process/native telemetry. The historical 11.291 s / 3.36 GB figures were not reproduced or measured on this host. No Android runtime measurement is claimed.
- Detector, Classifier, model weights/specification, Mask quality gates, FishPath, Orb/waterlight visuals, and Result business data were not changed by this repair.

## Acceptance boundary and remaining work

This report proves exact-source host tests, static analysis, package assembly, signature, and source identity. It does not prove the Android screen was drawn on a device, that users can edit/save/read back from the real UI, that live model events entered a real-device ZIP, or that the frozen performance and memory targets were reached.

The historical APK and field ZIP remain unavailable. API 36 runtime is `NOT_RUN_INFRA_UNAVAILABLE` because `/dev/kvm` is absent. Huawei CMS-AL20 / Android 16 runtime, five-round memory stability, real timings, mask quality, UI interaction, save/readback, and visual comparison remain user-device acceptance items. The R2.4 Goal is not marked finally complete from this host build.

The latest saved Cloud configuration is still a draft. Its publication state remains `ENVIRONMENT_PUBLISH_PENDING_USER_ACTION` until the user reviews, saves, and publishes it.

## Next device acceptance action

Use [DEVICE_QA_RUNBOOK.md](DEVICE_QA_RUNBOOK.md) with the exact Debug APK above on HUAWEI CMS-AL20 / Android 16. The runbook records the expected product checks and the evidence to return. It does not claim any device result.

## Control Plane Admission

- Unique entrypoint: `python scripts/validate_control_plane_admission.py`.
- Result on state checkpoint `92e0ae4c78849874a960cab2abfbc358262a3e92`: `CONTROL_PLANE_ADMISSION=PASS`.
- Work source remains exact product commit `b21a97f718ead46c38c58ca2a316ad34a5d3acc1`; all eight admission components passed.
- The state checkpoint itself is not used as `source_sha`.
