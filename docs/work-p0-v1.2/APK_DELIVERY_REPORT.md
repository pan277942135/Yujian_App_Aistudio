# Debug APK delivery report

| Field | Value |
|---|---|
| Source code commit | `2b80b683d290551d980de05e6081de9f38226ad3` |
| Build task | `:app:assembleDebug` |
| Build result | PASS (local Gradle 9.3.1) |
| Package ID | `com.yujian.ai.uiv2` |
| Version code | `6` |
| Version name | `2.3.3-orb-wake-v1.1-20261103` |
| ABI set | `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` |
| File size | 200,496,067 bytes |
| APK SHA256 | `5cfb34c2052db90e775d3ae094a34a2e5495a7d02347b07f8336f83f191b7863` |
| APK signature | Verified; v2 scheme; one signer |
| Build source revision embedded in APK | `2b80b683d290551d980de05e6081de9f38226ad3` (`source_revision=` confirmed in DEX strings) |
| Device installation | NOT_RUN (no ADB device) |
| Git push to PR #346 branch | PASS (fast-forward from `6573858…` to this exact commit) |
| GitHub Actions Exact-HEAD status | UNVERIFIED (GitHub REST API tunnel returned 403; workflow run could not be read) |
| GitHub Release/Artifact upload | NOT_DONE |

Artifact file: `evidence/apk/YuJian-debug-2b80b683d290551d980de05e6081de9f38226ad3.apk`.

The package manifest was inspected using `aapt dump badging`; signature verification passed. This is a local build from the pushed source commit, not a hosted/CI APK and not a device-verified APK. The final Debug APK SHA is the APK file's own SHA256, not an outer ZIP hash.
