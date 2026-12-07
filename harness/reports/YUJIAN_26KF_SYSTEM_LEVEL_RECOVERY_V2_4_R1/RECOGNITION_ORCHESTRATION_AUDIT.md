# L2 Recognition Orchestration Audit

Audit baseline: 365b282388b9794bbd2ef1369b0ba7151286c2bf. Remediated source: 44bfec941a08003fa005b45457c442172a08112f.

## Observed path

- RecognizingScreen launches Detector → Classifier in a scene-keyed effect using the shared RecognitionAttemptDeadline.
- SlimSAM prewarm and segmentation run in separate scene-keyed effects. RecognitionSubjectAttemptRunner owns its job and checks session/attempt/photo identity.
- At the audit baseline, classifier work had no explicit classifier-generation replacement after a timed-out native call closed the engine.
- Runtime callbacks validate current attempt before updating SessionStore; pipeline attempt identity is rechecked after recognition returns.

## Confirmed liveness defects

- RecognizingScreen.dispatchFinished waits for latestPhotoPresentedAtMs with an unbounded withFrameNanos loop.
- Failed-result, pipeline-error, and STATIC_RESULT handoff effects poll every 250ms without an overall deadline. The FULL reveal frame loop can also retry a rejected handoff on every frame.
- At the audit baseline, the App's P* retry timer was scheduled only after deliverRecognitionAttempt observed WAITING_PSTAR_PATH. A classifier result could be saved before the visual route reached dispatch.

## Fix boundary

Implemented in 44bfec9: keep the shared 60s Attempt Deadline; remove the frame prerequisite from business handoff; make screen dispatch one-shot per scene/result; use existing app/session callbacks and the P* deadline owner for re-evaluation; schedule expiry as soon as the classifier decision enters WAITING_PSTAR_PATH. The 6s visual clock is not changed or restarted. Classifier work is serialized and a closed generation can rotate only after native return and confirmed close.

Status: source liveness defects fixed and targeted JVM tests passed. API36 runtime handoff, result rendering, and full AUTO behavior remain NOT_RUN.
