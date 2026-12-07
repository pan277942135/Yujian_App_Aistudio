# L6 Result & Handoff Audit

Source baseline: 365b282388b9794bbd2ef1369b0ba7151286c2bf.

RecognitionRevealSessionStore.completeAttempt validates the key and classifier receipts, keeps a ready classifier result when reveal readiness is pending, and commits a result snapshot only after the chosen decision is navigable. App navigation calls requestResultNavigation before navigating and records failure with markNavigationFailed. The Result destination is RecognitionResultScreen in recognition-result-ui.

LOW/MEDIUM confidence is eligible for STATIC_RESULT. High-confidence missing P* has a deadline transition through expirePendingPathBinding and App.retryReadyRecognitionHandoff. However, the P* timer is currently scheduled only from deliverRecognitionAttempt after it observes WAITING_PSTAR_PATH. Screen dispatch itself waits for a frame and repeats every 250ms, creating a liveness dependency and duplicate attempts.

Proposed fix retains FULL_REVEAL/ORB_ONLY stage requirements, removes presentation-frame gating from transaction delivery, makes UI notification one-shot, and schedules P* expiry as soon as the decision is saved. No static result may be fabricated or use a synthetic species.

The screen-side unbounded first-frame wait and retry loops were removed in product commit 44bfec941a08003fa005b45457c442172a08112f. A dispatch gate enforces one handoff per scene/result; App/session identity callbacks remain responsible for readiness retries. The existing shared Attempt deadline is retained and P* expiry scheduling is deduplicated when the classifier decision enters WAITING_PSTAR_PATH.

Status: handoff liveness fix and targeted unit coverage PASS. Snapshot/navigation behavior, destination rendering, and Result runtime remain NOT_RUN on device.
