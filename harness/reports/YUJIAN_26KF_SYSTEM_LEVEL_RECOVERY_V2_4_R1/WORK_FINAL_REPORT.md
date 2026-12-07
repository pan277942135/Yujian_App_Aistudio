# D12 Work Final Report

## Outcome: PARTIAL

The Mainline R1 source audit identified and fixed three production liveness/lifecycle gaps on Main only. Product commit: 44bfec941a08003fa005b45457c442172a08112f, parent 12bd86de0663b8c7519cdc98acca4890bdf90012. No PR, base branch, or model asset was modified.

### Completed

- Removed unbounded recognition-result handoff waiting/retry behavior and added idempotent dispatch coverage.
- Wired safe SlimSAM poisoned-session recovery into production readiness with serialized recovery and existing fail-closed safety conditions.
- Added safe TFLite classifier generation rotation only after confirmed native return, no active run, and confirmed close; classifier invocations are serialized and receipts use the producing generation's metadata.
- Preserved all frozen model, schema, deadline, Gate, Stage, and visual parameters.
- 677/677 JVM tests passed across applicable source modules; AndroidTest APKs compiled for four modules; Debug APK, lint, Release Kotlin, package/model verifiers, and targeted static checks passed.
- Delivered a byte-verified Debug APK, SHA256 d5311ed03eb47554b191af76401e2538b09bba379b4735ce6ac6e8654d43cb2d, 200,196,265 bytes.

### Still open

- API36 Instrumentation and real production AUTO journey: NOT_RUN (no Emulator binary/system image or connected device).
- HUAWEI CMS-AL20 and GPU/pixel checks: NOT_RUN.
- Real SlimSAM Decoder, Mask, FishPath, Gate-chain completion, Result 13.5, and five-cycle stability: NOT_RUN.
- Encoder Native Heap/RSS/Swap root cause: UNKNOWN; no profiler-backed current-source trace.
- TFLite hard native termination: NOT_VERIFIED. The implementation quarantines/retains resources until confirmed return and close; it does not claim to stop a stuck native call.
- GitHub exact-head Actions and push verification: NOT_VERIFIED; GitHub API access is blocked by invalid credentials/proxy. Worktree commit is local.
- Runtime Evidence ZIP: NOT_CREATED because no device run was performed.

### Source and policy boundary

The APK was built from product commit 44bfec941a08003fa005b45457c442172a08112f. Subsequent report/control-plane commits contain no product-code changes. The canonical prior exhausted failure 45cd7ad706826f20c96e was not retried. No API36 or physical-device PASS is claimed.
