# Fish Path and Gate report

- The two locally failing recognition controller tests were caused by incomplete fixture events, not a missing production transition: the first omitted `PROCESSING_GEOMETRY`; the second invalidated its Orb Anchor by changing geometry without a new measurement.
- The fixture now records the blocking state before supplying each missing producer event. `WAITING_FOR_ORB_ANCHOR` is observed after the version change; a new anchor measurement is then required before `WAITING_FOR_RETURN_ENERGY_EVENT` becomes active.
- `RecognitionSceneGateRequirements` requires `PHOTO_FIRST_FRAME` plus `PROCESSING_GEOMETRY` to leave PHOTO_STABLE, and `PROCESSING_GEOMETRY` plus `ORB_ANCHOR` to leave ORB_WAKE.
- Current production Gate acceptance and actual `PATH_BOUND` receipt were not run in API36. FishPath commit, Mask identity, Gate receipts, FishDraw, reveal and Result remain `NOT_RUN` for runtime acceptance.
- No Gate was weakened and no manual stage advancement was added.
