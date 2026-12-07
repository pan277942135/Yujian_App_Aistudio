# SlimSAM native-memory report

**State: `ROOT_CAUSE_UNCONFIRMED`; Native-memory closure is not claimed.**

## Current-source allocation inventory

- Encoder input: one direct FLOAT buffer, `[1,3,1024,1024]` = 12,582,912 bytes (12 MiB).
- Preprocessing keeps two source scanlines (`IntArray` of source width each), then clears them.
- Two Embedding output buffers: each `[1,256,64,64]` = 4,194,304 bytes (4 MiB); current YuJian code copies each ORT output once into owned direct cache buffers after shape/finite/hash validation.
- Decoder candidate mask logits: `3×256×256` FLOAT = 786,432 bytes (0.75 MiB), plus three IoU values.
- Run result, input tensors, RunOptions and Native Session are closed behind the native-run lifecycle/lease. If native termination is unconfirmed, session poison prevents reuse.

These known application-level buffer sizes are far below the historical multi-gigabyte Native Heap delta. They do not account for ORT internal graph activations, arena reservations, duplicate native allocations, allocator fragmentation or runtime-library behavior. No operator-level attribution is supported.

## Existing measurements

The historical source `16464298` report measured Android Native Heap 56,369,984 → 2,616,988,432 bytes, PSS 307,426 → 2,129,515 KiB, RSS peak 2,227,364 KiB and Swap 180,016 KiB, before the process was killed during its loop. It used a different source/configuration; this is not a current-head result.

Current API36 Native Heap, Java Heap, PSS, RSS, Swap, arena and peak samples are `NOT_RUN`. The available local host does not provide KVM, Emulator or a connected Android device.

## Next discriminating measurements

1. Capture process memory before Session create, after create/warmup, before/after `OrtSession.run`, after output validation/copy, after decoder, and after safe close.
2. Correlate those samples with run IDs, session IDs, known input/output byte sizes and allocator/profile data for the exact ORT build.
3. Compare one reference and one YuJian process sequentially on the same API36 image, then repeat on the physical CMS-AL20.
4. Do not change model/input/deadline or delete validation/identity checks until a measured allocation boundary supports a minimal fix.
