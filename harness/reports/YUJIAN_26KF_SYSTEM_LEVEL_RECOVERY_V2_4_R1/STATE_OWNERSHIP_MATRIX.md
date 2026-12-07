# D05 State Ownership Matrix

| State/resource | Sole authoritative owner | Producer | Consumers | Failure / release |
|---|---|---|---|---|
| Session and Attempt | YujianApp | photo-ready handler | recognition, store, evidence | new attempt invalidates old identity |
| PhotoIdentity | RecognitionImageStore SelectedImage | URI/file normalization | detector, classifier, SlimSAM, result | identity mismatch rejected |
| Detector result | FishRecognitionPipeline result | FishDetectorEngine | quality gate/classifier | explicit stage failure |
| Classifier result | Pipeline result + RevealSessionStore committed snapshot | FishRecognitionEngine | reveal, Result UI, evidence | receipts checked; static/failed outcome |
| SlimSAM session | SlimSamRuntimeManager | SlimSamSegmenter init | runner | poison; safe close; recovery only after run return |
| TFLite session generation | FishRecognitionEngine | Interpreter lazy init | pipeline | quarantine; close after native return; replace at pipeline boundary |
| Embedding | SlimSamSegmenter cache | Encoder | Decoder | photo/model identity; clear on pressure/attempt |
| Mask and geometry | SlimSAM result callback / RevealSessionStore | Decoder/postprocess | contour/path/decision | quality/identity reject; immutable snapshot |
| FishPath | controller/store commit coordinator | path producer | Gate/result | dual prepare/commit or reject |
| Stage/Gate state | Controller + GateTracker by distinct concern | producers | scene supervisor | frozen deadline/failure transition |
| ResultSnapshot | RecognitionRevealSessionStore | completeAttempt | destination/evidence | commit once, immutable |
| Evidence files | Recorder/Exporter | diagnostics/capture | user export | bounded, integrity manifest, degraded reasons |
