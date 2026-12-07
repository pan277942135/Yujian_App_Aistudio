# Hosted API36 runtime report

**State: `INFRA_BLOCKED` / `HOSTED_RUNTIME_NOT_VERIFIED`**

## Preflight observations

| Requirement | Observation | Result |
|---|---|---|
| Android SDK API 36 | `/tmp/yujian-android-sdk/platforms/android-36` present | Available for build tooling |
| ADB platform tools | Present; `adb devices -l` returned no devices | No runtime target |
| KVM | `/dev/kvm` absent | Blocked |
| Emulator | `$ANDROID_SDK_ROOT/emulator/emulator` absent | Blocked |
| Physical CMS-AL20 | No ADB device attached | `DEVICE_NOT_CONNECTED` |
| GitHub Actions / hosted runner | GitHub write/read authorization unavailable | Not launchable or verifiable here |

## Results

- API36 APK install: `NOT_RUN`.
- Instrumentation / real ONNX inference: `NOT_RUN`.
- SlimSAM Decoder and real Mask: `NOT_RUN`.
- Photo-to-FishPath/Gate/FishDraw/Result flow: `NOT_RUN`.
- Five-cycle stability and native-memory sampling: `NOT_RUN`.
- Hardware GPU acceptance: `NOT_RUN`.

The local Debug APK build and AndroidTest APK compile are build evidence only. They do not establish device runtime behavior. No Emulator resource contract or hosted runtime PASS is claimed.

## Recovery condition

Run the exact source SHA on the contract’s `ubuntu-24.04` KVM runner with API36 x86_64 image, 4 vCPU, 4096 MiB RAM, 512 MiB requested heap / 576 MiB effective, then install both APKs and run the instrumented suite. Hardware GPU and physical device criteria require a connected CMS-AL20.
