# APK production slimming report

## Measurement status

B0 full ABI, B1 ARM64, B2 legacy assets, B3 production deduplication and B4 R8 release require same-source comparable builds. Earlier PR APK measurements are historical and cannot establish the final size. The CI QA release gate writes exact-source bytes, SHA256, ABI/native totals and asset category totals in apk-provenance.json. A complete B0–B4 comparison remains pending until all five builds are measured.

## Acceptance

The 100 MB goal is observational. Required model and runtime capabilities must remain. Runtime/device tests are intentionally excluded. SIX_SECOND_DEVICE_VALIDATION_PENDING.
