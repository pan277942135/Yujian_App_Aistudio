# D07 Model Memory Root Cause Report

Frozen model shapes, model bytes, tensor contracts, thread policy, input resolution, and deadlines are unchanged by this Work.

Source size calculations:
- Classifier/Detector allocations are described by their real model contracts; no current heap profile supplied.
- SlimSAM RGB NCHW input: 1*3*1024*1024*4 = 12,582,912 bytes.
- Two encoder embeddings: 2*1*256*64*64*4 = 8,388,608 bytes.
- Three decoder logits: 3*1*256*256*4 = 786,432 bytes.

The sizes above do not explain a historical process Native Heap peak near 2.2GB. The source has a smoke-check path with temporary embedding buffers; that is a transient allocation candidate, not a proven leak. ORT allocator/arena attribution, duplication, retention, and native release timing require current device profiling. No input/model/thread/deadline parameter optimization is justified by the available evidence.

Finding: Native-memory root cause remains UNKNOWN. The actionable confirmed issue is safe session recovery reachability, not memory size.
