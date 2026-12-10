# R2.4 Phase 0 Source Lock

## Locked Aistudio Main

- Canonical repository: `pan277942135/Yujian_App_Aistudio`
- Canonical branch: `main`
- Source / remote Main SHA: `8f4c1fb6d6f20bf29d289f6067d505f9a0b5b9c8`
- Git tree SHA: `c1ed87fc431f1a3217c67a40c435e2ff797ca3d3`
- Lock-time worktree: clean (0 staged, modified, or untracked paths)
- Tracked file count: 1,845
- Historical failure source `86ba5a89327c615932ba575184a2ab11aba789fe`: verified in Aistudio Git history.

The full tracked source snapshot, Git tree manifest, user Goal input, and hashes are preserved outside the checkout at `/tmp/aistudio-r2_4-source-lock-8f4c1fb6/`.

| Lock artifact | SHA-256 |
|---|---|
| `source.tar.gz` | `814f5b7c90a1c90ce4417426e4453fd0522bbcdceeef5cb834baaad27ce933e9` |
| `tree-manifest.txt` | `2c60f8cb3bacdb43f83b32eaabf799cf739f21cd11aea4bedca0f4ff43c01d83` |
| `user-goal-input.txt` | `9d87fcaad66ef493836c0dacca51d174989ab88ef3665afbacf73f20bd172ac8` |

The manifest contains the full tracked Git tree including product code, design authorities, models, and R2.3 implementation/evidence. No project file was changed before this lock. The previous 514-path environment-task source lock remains separately preserved and is not overwritten.

## Environment observation

The selected Cloud instance is connected and running. Readiness checks observed OpenJDK 21.0.13, Gradle Wrapper 9.3.1, Android Platform 35, Build Tools 35.0.0, Platform Tools / ADB 37.0.3, and 55 GiB free on `/workspace`. Android SDK licenses are present; current Gradle configuration has no NDK or CMake requirement. `/dev/kvm` is absent.

The saved environment draft is revision 5 and pins verified Aistudio Main `6d078a7a1dd4ed742d7e32c489ef8d2e6ac623c7`. It is based on published version `54653cea62ee903e3a864b5baf97c148202a9ddb8cb61427510a4d8ab0fdf716~cecfgver_6b1aa74f586c8195a89be90b0f3e08fc`. The live instance source version still equals the latest published version, so this newer draft has not been published or applied; the tool confirms `requires_publish=true`. `ENVIRONMENT_PUBLISH_PENDING_USER_ACTION` remains open.

## Historical failure artifacts

The specified historical APK SHA-256 (`77079437ce2cbafba2dc1e9e5e23985190e8fa43fbe45667bf20513867d49bae`) and `YuJian_Recognition_Evidence_4bd0118341ca.zip` were not found in the selected workspace or repository history. Their contents and runtime observations are not treated as current evidence. The matching failure-source commit is available locally; Phase 1 will use it for source-level/component reproduction, with runtime reproduction explicitly bounded by missing APK/evidence and KVM/device availability.

## Next gate

Register this Goal in the existing Phase/Task State Machine and Unified Contract, checkpoint the active Work state from real Aistudio SHAs, then rerun the unique Control Plane Admission before Android product tests.
