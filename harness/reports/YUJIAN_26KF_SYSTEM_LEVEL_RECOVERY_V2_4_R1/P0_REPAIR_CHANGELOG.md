# D09 P0 Repair Changelog

## Source and change

- Product source commit: 44bfec941a08003fa005b45457c442172a08112f
- Parent/source baseline: 12bd86de0663b8c7519cdc98acca4890bdf90012
- Product code commit is local on Main; no PR #346 or Mainline base branch was modified.
- Exact-head local JVM, AndroidTest compilation, APK, lint, and Release Kotlin checks passed. Device runtime was not available.

## Repairs

1. Result dispatch no longer waits indefinitely for a photo first-frame callback before delivering a terminal result. A scene/result dispatch gate makes delivery idempotent; App-side identity and readiness callbacks own later retries.
2. P* result expiry scheduling is deduplicated per Attempt and starts when the classifier decision enters WAITING_PSTAR_PATH. It uses the existing Attempt start and shared 60,000 ms deadline; no deadline value changed.
3. SlimSAM safe poison recovery is reachable through the production awaitReady entry point and serialized with a recovery mutex. Existing generation, native-return, lease, and resource-close checks remain in force. A hung/unconfirmed native run stays fail-closed.
4. Classifier runs are serialized. A closed TFLite engine generation is replaced only after native return, no active run, and confirmed session closure. Receipt checks use metadata from the same classifier generation that produced the result.
5. Native session-close confirmation now requires both a closed session and no active run.
6. Targeted lifecycle and result-dispatch tests cover confirmed closure, slot rotation, and one-shot handoff behavior.

## Frozen scope preserved

No model weights or SHA, tensor schema, recognition threshold, Gate policy/deadline, Stage registry, visual timing, or memory limit was changed. TFLite hard native termination is still not verified; cancellation is not reported as native termination. Encoder memory/performance attribution remains unknown without a profiler-backed runtime trace.

## Status

Production fixes and local build gates: PASS. Overall Work: PARTIAL pending API36 production flow and physical-device runtime evidence.
