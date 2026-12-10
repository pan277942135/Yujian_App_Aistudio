# Precommit Static and Harness Gates

Recorded: 2026-12-10 (client time).
Baseline Aistudio HEAD: `47d5563bd6d86df8ea5e1115e4b0f7c79870ace7`. These checks ran against that Main plus the uncommitted import/workflow/bootstrap changes reviewed in `REFERENCE_IMPORT_REVIEW.md`; they are preliminary and do not replace postcommit exact-source build/CI evidence.

## Results

All 20 commands exited successfully. Full command output is retained under `local-gate-logs/`.

| Gate | Result |
|---|---|
| Lake Glass Android packaging validator | PASS |
| Empty Home runtime asset contract | PASS |
| Normal Home runtime asset contract | PASS |
| Recognition design closure verifier | PASS |
| Recognition runtime contract verifier | PASS |
| Android asset bootstrap unit suite | PASS; 3 tests |
| Runtime evidence source closure unit suite | PASS; 6 tests |
| 26KF runtime trace matrix unit suite | PASS; 4 tests |
| Capture/Processing raster assets | PASS |
| AI Orb profile generation parity | PASS; R02–R06 |
| Android module boundaries | PASS |
| AI Orb immutable WebP identity | PASS |
| AI Orb wake/breath/release resources | PASS |
| Classifier real tensor binding | PASS |
| Normal Home contract source/pixel checks | PASS; current 20-case and legacy 46-case rules |
| Normal Home frozen ROI measurements | PASS |
| NH01 responsive layout contract | PASS; runtime remains NOT_VERIFIED |
| Normal Home source-media inventory | Command PASS; all five media provenance entries remain NOT_VERIFIED |
| Production Detector static contract | PASS; ONNX SHA `98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1`; goldens `NOT_RUN_MISSING_MAIN` |
| Fake-ADB runtime harness contract | PASS; offline/boot/disk/artifact/test/crash/evidence/success/device-missing and NH01 matrix classifications |

Python test count across the three test suites above: 13 passed, 0 failures. Runtime fake-device harness cases classify expected outcomes only; they are not Android runtime evidence.

No Detector, Classifier, model weights or specification, Mask quality gate, FishPath, Orb product behavior, Result business code, or R2.3 performance instrumentation was edited. This report is not a device acceptance report.
