# Fish-Mask × YuJian comparison report

The 18-dimension matrix is `benchmark/FULL_COMPARISON_MATRIX.csv`. It is populated with source facts and explicit `NOT_RUN` states; no performance table cells are left blank.

## Source and model identity

- Fish-Mask source: `d838a8a716c221ca01a76fcd7d44d101c7d4b893`.
- YuJian source baseline: `657385883204784021528fd62c8b863441d7b9c4`; local repaired source: `2b80b683d290551d980de05e6081de9f38226ad3`.
- The Vision Encoder, Mask Decoder, SlimSAM preprocessor configuration, YOLOX detector and TFLite classifier were each compared by `cmp` and SHA256 across the pinned worktrees. All five are byte-identical despite different filenames/paths. Sizes and hashes are in `evidence/model_sha256.json`.

## Comparison validity

- Both use Gradle 9.3.1 and AGP 9.1.1. Kotlin versions differ (Fish-Mask 2.4.21; YuJian 2.2.10).
- ONNX Runtime differs: Fish-Mask 1.31.1; YuJian 1.29.0. Native libraries and execution behavior are therefore not a controlled comparison.
- Source confirms both SlimSAM encoders declare FLOAT NCHW `[1,3,1024,1024]`, with two FLOAT `[1,256,64,64]` outputs. Numeric parity for the same captured Tensor was not measured in this environment.
- YuJian’s row-streaming image preprocessor has JVM parity tests against the frozen resize/normalize math; this is source/test evidence, not device timing.
- No matched device session, warmup, cache, Encoder, Decoder, Mask, contour or memory samples were collected. Historical runs are explicitly marked uncontrolled in the matrix.
- Fish-Mask’s host Robolectric production-path test passed all 4 bundled photos, including detector, trusted Mask, closed contour and embedding-cache refocus. It reported Encoder/Decoder durations as 0 ms, so those timings are invalid; this is host/JVM evidence, not Android runtime evidence.
- The Fish-Mask host suite finished **38/39 PASS**; one reset/lifecycle assertion failed. The failed assertion and full XML/log are retained. It does not invalidate the four-photo production-path test, and it is not evidence that YuJian’s Android flow passed.

## Conclusion

The model assets and tensor schemas are aligned, but runtime versions, language toolchains, thread policy and source implementations differ. A direct performance claim would be invalid. The next experiment must capture and hash one canonical Tensor, then run both production Encoders in an otherwise controlled API36 environment, followed by identical Embedding/Prompt Decoder tests when the output contracts match.
