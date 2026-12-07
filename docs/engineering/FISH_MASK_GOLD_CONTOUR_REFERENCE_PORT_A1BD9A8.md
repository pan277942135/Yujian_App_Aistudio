# Fish Mask × Gold Contour Reference Port Matrix

Reference source: `18694061757-ctrl/Fish-Mask-Gold-Contour-Lab-Demo` at commit
`a1bd9a8ce710dc9d397c6f30a67fc43ab20dfc83`.

This matrix records source parity separately from device-runtime proof. `PORTED_VERIFIED`
means the current implementation has a focused JVM parity test; it does not imply ONNX
execution or Android device verification. The pinned reference models remain byte-identical
to YuJian's frozen model assets:

| Asset | SHA-256 |
|---|---|
| `vision_encoder_quantized.onnx` | `cce23c7b2e5d4f330932738fb67ba518e04b0d99ccdd1cccd22a7da4e01f2971` |
| `prompt_encoder_mask_decoder_quantized.onnx` | `cb90b279f549d2cab7fd6e20c38522438c65d84bdcca3d2a764cff7d857fdce2` |
| `preprocessor_config.json` | `225545a743c654e3c495ec6f545a0eaba57c8ba3fbbd8483b3cb1c0fc58db517` |

## Port matrix

| Reference component / behavior | YuJian implementation | State | Evidence and remaining limit |
|---|---|---|---|
| `SlimSamImageProcessor.preprocess` / `preprocessArgb`: RGB conversion, pixel-center bilinear resize, frozen normalization, NCHW layout, post-normalization zero padding | `SlimSamImagePreprocessor.kt` row-streaming writer | `PORTED_VERIFIED` | `SlimSamImagePreprocessorTest` compares all channels against an independent transcription of the pinned reference for portrait, landscape, and 1279×1706 inputs. YuJian streams two source rows into the direct NCHW buffer instead of retaining a full-resolution `IntArray` and intermediate `FloatArray`; the math and tensor contract are preserved. |
| Reference Vision Encoder input/output contracts and two embeddings | `SlimSamSegmenter.computeImageEmbedding` | `PORTED_UNVERIFIED` | Runtime validates FLOAT `[1,3,1024,1024]`, both FLOAT `[1,256,64,64]` outputs, finite values, actual model SHA, and identity-bound receipts. Device `OrtSession.run` evidence is still required. |
| Reference ORT Vision/Decoder Session options | `SlimSamSegmenter.createSessionOptions` | `PARTIALLY_PORTED` | Restored `ALL_OPT` and ORT-default CPU Arena for both Sessions. YuJian retains its shared per-model thread allocator and `inter_op=1`, which differ from the reference's per-session `availableProcessors().coerceIn(2,4)` policy. No performance claim is made without same-device measurements. |
| Reference Decoder contract and smoke execution | `SlimSamRuntimeManager.initialize` → `runDecoderSmokeCheck` | `PORTED_UNVERIFIED` | Startup now runs the real Decoder Session with synthetic correctly shaped embeddings before reporting READY; outputs are shape- and finite-checked. API36 execution has not yet produced a completed instrumentation result. |
| Reference Encoder warm-up before READY | `SlimSamRuntimeManager.initialize` → `runEncoderSyntheticWarmup` | `PORTED_UNVERIFIED` | Warm-up is gated by the runtime's memory policy and must pass or return the explicit resource-skip status. Device duration and memory impact are unmeasured. |
| `SlimSamMaskPostProcessor`: candidate logits, bilinear upsample/crop, candidate ranking and trust selection | `SlimSamMaskPostProcessor.kt`, `SlimSamMaskQualityGate.kt` | `PORTED_VERIFIED` | `SlimSamMaskPostProcessorTest` checks ROI output against an independent full-frame two-stage resize, trusted-candidate selection, contour closure, and confidence rejection. YuJian uses right/bottom-exclusive photo pixels and its frozen detector confidence gate. |
| `MaskQualityGate.computeCandidateScore` and geometry trust rules | `SlimSamMaskQualityGate.kt` | `PORTED_VERIFIED` | The score preserves `0.4 IoU + 0.3 coverage + 0.3 span`, with coverage ranking capped at `pixelCount / (targetArea × 0.35)` and the reference 45% expanded detection padding. Focused postprocessor tests exercise trusted and rejected candidates. |
| `ContourGeometry` largest-component, boundary trace, closed smoothing, RDP simplification, Catmull–Rom conversion | `SlimSamContourGeometry.kt` | `PORTED_VERIFIED` | `SlimSamContourGeometryReferencePortTest` ports the pinned reference ellipse/noise fixture and checks the exact LCC pixel count/bounds/start point, closed trace, point-count contract, Bézier segment count, and contour length. This is JVM evidence; a device-generated Gold Contour has not yet been inspected. |
| Reference native-session close gate | `SlimSamNativeSessionGate` in `SlimSamNativeRunLifecycle.kt` | `PORTED_VERIFIED` | Focused tests cover admission, one active run, deferred close, idempotent lease release, poison, generation invalidation, run/termination/cleanup evidence, close failure, and safe-recovery conditions. Native termination itself requires instrumentation evidence. |
| Reference's four pinned Demo photos | `app/src/androidTest/assets/performance/fishmask-demo/` | `PORTED_UNVERIFIED` | The four local JPEG SHA-256 values match the pinned reference manifest. Instrumentation asserts source SHA/size, EXIF normalization, canonical PhotoIdentity, Detector/Classifier success, trusted Mask, PNG SHA, and geometry identity. It has not completed on API36 yet. |
| Reference `FishContourGlowCanvas` / UI rendering | Existing YuJian Result renderer | `MISSING` (intentionally outside this port) | The reference-specific demo Canvas is not copied into YuJian. The requested core port is the mask and contour geometry; the YuJian Result UI remains the production consumer and needs its own device screenshot/render proof. |

## Frozen asset and fixture evidence

| Fixture | SHA-256 |
|---|---|
| `preset_fish.jpg` | `4f0bda4d423239352ccc6f453ec7c02349203929e9ffde15cb547c6572bb7933` |
| `preset_catfish.jpg` | `386bb6ac75cade6043c7b2a3cb965d779c7ca96efe703db9d1120a097d8ed763` |
| `preset_snakehead.jpg` | `b24ab3a0841ed437369b5c893d1e08dab7d05fa3ca1f56333367a60ff99d2269` |
| `fish_crop.jpg` | `fb4470a4ec1e330c312adc7c13220b75e80a1891ce612dc424df553ad635cf6a` |

## Performance and runtime conclusion

Source review found that the reference configuration used `ALL_OPT` with the default CPU Arena,
while YuJian had disabled the Vision CPU Arena and had not explicitly selected `ALL_OPT`.
The Session options now match those reference settings. The existing YuJian preprocessor is
already a row-streamed implementation and its parity test covers the pinned normalization and
resize math, so it was retained rather than replaced by the reference's larger intermediate
arrays.

## Existing API36 measurements and limits

The retained Run #4236 record reports four Encoder threads and a 47,340.97 ms Native Run, followed
by 3,772.17 ms finite-value validation and 904.55 ms output hashing; the shared 60-second Attempt
ended before Decoder execution. A later API36 instrumentation build from source `16464298` used
two Encoder threads and completed the same pinned model on `preset_fish.jpg`: Native Encoder
2,957.109 ms, trusted Mask 4,046.282 ms from attempt start, and closed contour 4,605.228 ms. These
are different source SHAs and instrumentation runs, so they support the thread-budget hypothesis
but are not a controlled before/after comparison for this revision.

That later run also confirms the memory issue remains severe: Android Native Heap grew from
56,369,984 bytes to 2,616,988,432 bytes; total PSS rose from 307,426 KB to 2,129,515 KB; RSS peak
was 2,227,364 KB; and Swap was 180,016 KB. The run was subsequently killed by the low-memory
killer before completing its ten-photo loop. Its Vision CPU Arena was disabled, so disabling the
Vision Arena did not prevent this memory growth. `ortArenaReservedBytes` was unavailable in the
captured samples. This localizes the observed growth to the ONNX Native execution window but does
not identify an operator or allocator as the owner.

The current change restores reference `ALL_OPT` / CPU Arena settings and retains the 2/1/1 thread
budget and combined finite-scan/hash path already present in the target branch. It does not prove
that the 47-second run or the multi-gigabyte memory growth is fixed. A current-HEAD API36 Native
run, process memory samples, and four-photo Result run are still required for that conclusion.
