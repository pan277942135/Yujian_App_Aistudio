# D08 Cross-Layer Recovery Contract

1. One App-owned session/attempt identity and one monotonic shared 60,000ms deadline remain authoritative.
2. UI cancellation invalidates callbacks; it does not claim a native call stopped.
3. TFLite synchronous run: timeout quarantines generation and buffers. No close/replacement until native call returns and cleanup confirms session close. A closed generation is replaced once at the pipeline classifier boundary under serialization. A hung generation remains blocked/quarantined and is not replaced.
4. SlimSAM poison: production awaitReady may invoke safe recovery under a recovery mutex only after old poison, generation invalidation, native return, zero native leases, closed resources, successful close, and no active operation are confirmed. Otherwise the current request returns a typed not-recoverable error; no new overlapping Session.
5. Result transaction is independent of frame submission. FULL/ORB paths retain gate and visual requirements. STATIC_RESULT remains based on real classifier data and identity only.
6. Screen handoff callback is one-shot per result. App owns identity-gated P* expiry and re-evaluation. No 250ms or per-frame retry loop.
7. Attempt/session/photo checks remain required on all late callbacks.
8. Evidence records actual terminal state; no timeout-as-native-termination or close-before-return claims.
