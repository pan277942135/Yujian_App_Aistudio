# D11 APK Build Report

## Artifact

- Product source commit: 44bfec941a08003fa005b45457c442172a08112f
- Local APK: app/build/outputs/apk/debug/app-debug.apk
- Delivered copy: /workspace/Yujian_P0_V2_4_R1_debug.apk
- SHA256: d5311ed03eb47554b191af76401e2538b09bba379b4735ce6ac6e8654d43cb2d
- Size: 200,196,265 bytes
- Package: com.yujian.ai.uiv2
- Version code: 6
- Version name: 2.3.3-orb-wake-v1.1-20261103
- APK embedded model snapshot build_sha: 44bfec941a08003fa005b45457c442172a08112f

The delivered copy was independently SHA256-checked against the Gradle output. The packaged classifier is MODEL_CROP_M1_v0.2, SHA256 29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18, 6,244,908 bytes, with 15 output classes. The APK metadata verifier and real packaged TFLite tensor-binding gate passed.

Build gates: Debug assemble PASS; AndroidTest APK compile PASS; app lint PASS; Release Kotlin compile PASS.

## Runtime limitation

No API36 Emulator executable/system image or connected device was available in this environment. The APK was not installed or run. This artifact proves exact-source packaging and metadata checks only; it does not prove production inference, Mask, path binding, Result rendering, or device stability. GitHub Actions exact-head status is unavailable because GitHub API authentication/network access failed. No upload or remote CI PASS is claimed.
