# L1 App Lifecycle & Navigation Audit

Source baseline: 365b282388b9794bbd2ef1369b0ba7151286c2bf. Static source audit; no device attached.

## Observed path

- Photo selection enters app/YujianApp.kt:handleIdentifyImageReady after IdentifyScreen and RecognitionImageStore normalization.
- The handler creates a new attempt UUID, begins evidence/session state, and navigates to recognizing.
- YujianApp.kt remembers FishRecognitionPipeline and SlimSam manager for the composition; DisposableEffect(Unit) closes them on app composition disposal.
- The attempt deadline is constructed from SystemClock.uptimeMillis and keyed to session/attempt.
- Recognition screen effects are keyed by scene identity; stale session/attempt/photo checks exist in progress and result callbacks.
- Result navigation is owned by YujianApp.deliverRecognitionAttempt and guarded by RecognitionRevealSessionStore.requestResultNavigation.

## Findings

- New-photo selection cancels the subject runner and changes attempt identity. Old callbacks are guarded by active attempt and image identity.
- Pipeline lifetime is longer than a single attempt; this is intentional for model reuse, but makes model-generation recovery necessary.
- Compose disposal closes the shared pipeline and subject manager. No connected device was available to exercise Activity recreation/background transitions.
- Result callbacks use the store transaction and are idempotency-checked; navigation failure is recorded, but screen-level retry loops can continue indefinitely.

Status: PARTIAL. Lifecycle ownership is source-mapped; Activity recreation, background/foreground, picker URI permission, and process death are NOT_RUN on device.
