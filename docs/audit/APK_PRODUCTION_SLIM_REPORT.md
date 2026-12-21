# APK production slimming report

## Measurement status

B0 full ABI, B1 ARM64, B2 legacy assets, B3 production deduplication and B4 R8 release require same-source comparable builds. Earlier PR APK measurements are historical and cannot establish the final size. The CI QA release gate writes exact-source bytes, SHA256, ABI/native totals and asset category totals in apk-provenance.json. A complete B0–B4 comparison remains pending until all five builds are measured.

## Acceptance

The 100 MB goal is observational. Required model and runtime capabilities must remain. Runtime/device tests are intentionally excluded. SIX_SECOND_DEVICE_VALIDATION_PENDING.

## Reproducible B0–B4 measurement

The V3.2 APK size benchmark workflow runs five actual builds on an explicitly marked
Integration push. B0/B1 share the same isolated reconstructed source (pre-slim
merge plus the latest Aqua Glass layout update). B2 restores only the eight
deduplicated packaged files in an isolated snapshot of the candidate. B3 and
B4 use the exact candidate source. The workflow records the candidate SHA,
actual snapshot commit and tree, APK SHA256, ZIP raw/compressed category sizes,
ABI totals and bytes. B0–B3 are Debug comparisons. B4 is a separate signed QA
Release with R8 and resource shrinking. Snapshot commits exist only on the
temporary CI runner and never enter production history.

The benchmark also uploads the resolved Release dependency tree and dependency
insight for CameraX video, extended icons, ONNX Runtime, TensorFlow Lite and
MediaPipe. CameraX video supports fish-memory capture, extended icons are used
by authentication and record screens, and the three inference runtimes have
production callers. Removing any of these requires replacing their capabilities.
The CI summary artifact supplies measured values and identifies its exact
candidate. The 100 MB target remains observational.
