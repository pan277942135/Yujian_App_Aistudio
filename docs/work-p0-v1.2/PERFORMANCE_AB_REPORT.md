# Performance A/B report

**State: `INCONCLUSIVE` — no controlled A/B samples on the locked current source.**

## Comparable source facts

- Encoder and Decoder model files and processor JSON match by SHA256.
- Expected Encoder input: FLOAT NCHW `[1,3,1024,1024]` (12 MiB payload).
- Expected outputs: two FLOAT `[1,256,64,64]` embeddings (4 MiB each).
- Both projects use `ALL_OPT`; Fish-Mask chooses per-session intra-op threads from `availableProcessors().coerceIn(2,4)`. YuJian uses the shared model thread policy and inter-op 1. Runtime values depend on the device and are not asserted from source alone.
- Yujian preprocessing math is covered by an independent JVM parity test; no common input Tensor file was captured from both production paths.
- ORT versions differ, so timings cannot be directly attributed to source or preprocessing.

## Historical observations (not a matched experiment)

| Run | Source/config | Observed | Use |
|---|---|---|---|
| Run #4236 | Historical Yujian build; 4 Encoder threads | Native Encoder 47,340.97 ms; subsequent finite scan and hashing consumed additional seconds; Decoder not reached before shared 60 s deadline. | Symptom evidence only |
| Later API36 instrumentation | Different Yujian source `16464298`; 2-thread setting | Encoder 2,957.109 ms; trusted Mask 4,046.282 ms from attempt start; closed contour 4,605.228 ms. | Hypothesis only; not a controlled before/after |
| Fish-Mask current pinned source | No run in this environment | Encoder/Decoder samples `NOT_RUN`; P50/P90 `NOT_AVAILABLE`. | No baseline |
| YuJian local repaired source | No API36 or physical device | Encoder/Decoder samples `NOT_RUN`; P50/P90 `NOT_AVAILABLE`. | No current result |

Fish-Mask’s host Robolectric production-path test did run the four pinned fish photos, producing trusted masks and closed contours and verifying cache reuse on refocus. It logged `encMs=0 decMs=0` for those attempts, which cannot be used as measured latency. It is a host/JVM execution, not the required API36 A/B.

## Decision

Do not change thread counts, arena settings, model input, normalization, model weights, or deadline based on these unmatched observations. The 2-thread result is not a verified optimization for this exact source. Next run must use one API36 image/device, identical Tensor SHA and model SHA, one app at a time, 5 cold starts plus 10 warmups and the prescribed repeated samples; record raw timings and memory for each execution.
