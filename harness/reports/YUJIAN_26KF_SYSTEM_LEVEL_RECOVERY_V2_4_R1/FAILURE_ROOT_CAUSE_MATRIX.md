# D06 Failure Root Cause Matrix

Detailed historical F01–F12 mapping: 26KF_FAILURE_ROOT_CAUSE_MATRIX.md.

| Current defect | Classification | Evidence baseline | Repair |
|---|---|---|---|
| Result never dispatched without photo frame | ROOT_CAUSE_CONFIRMED in current source | RecognizingScreen.dispatchFinished had an unbounded withFrameNanos wait | remove frame prerequisite; one dispatch per result |
| Result retry never ends | ROOT_CAUSE_CONFIRMED in current source | three 250ms loops plus per-frame retry, no attempt deadline | one-shot screen dispatch; App owns identity-gated event/deadline retry |
| SlimSAM fails to recover after safe poison closure | ROOT_CAUSE_CONFIRMED in current source | recoverPoisonedRuntime lacked production caller; awaitReady did not recover | serialized safe recovery in awaitReady; unsafe state still fails closed |
| TFLite next attempt rejected after timeout close | ROOT_CAUSE_CONFIRMED in current source | immutable engine lifecycle retained by long-lived pipeline | classifier mutex + new generation only after native return and confirmed close |
| Historical >2GB memory growth attribution | ROOT_CAUSE_UNKNOWN | historical RSS/swap/Native Heap figures without current allocator trace | no speculative tuning; exact-head device profiling needed |
| current AUTO/Mask/Path/Result behavior | ROOT_CAUSE_UNKNOWN / NOT_RUN | no attached API36 device/emulator | hosted/device evidence required |
