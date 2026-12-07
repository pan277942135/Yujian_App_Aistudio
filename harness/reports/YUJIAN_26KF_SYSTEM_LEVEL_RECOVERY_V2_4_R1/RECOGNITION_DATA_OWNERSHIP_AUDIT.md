# L4 Recognition State & Data Ownership Audit

Source baseline: 365b282388b9794bbd2ef1369b0ba7151286c2bf.

| Data | Current owner / writer | Consumer | Guard / release |
|---|---|---|---|
| Selected bitmap and PhotoIdentity | RecognitionImageStore result, retained by YujianApp session | Detector, Classifier, SlimSAM, result store | Attempt changes invalidate callbacks; bitmap is borrowed by Compose and not recycled by the recognizing view |
| Session/Attempt identity | YujianApp active session and attempt IDs | Pipeline, subject runner, gate tracker, store, evidence | Identity equality checks at callbacks |
| Detector/Classifer result | FishRecognitionPipeline return; YujianApp stores result | RevealSessionStore, screen, evidence | Classifier tensor receipts and session/attempt/photo identity |
| SlimSAM embedding | SlimSamSegmenter cache, keyed by photo/model/preprocess identity | Decoder in same runtime | Runtime manager serializes operations; cache clear on memory pressure/attempt changes |
| Mask/contour/geometry | SlimSAM producer then subject callback/store | Reveal and path producers | SHA, photo/session/attempt, geometry-version checks |
| FishPath | controller/store prepare and coordinator commit | Gate and result handoff | Dual prepare/commit and identity validation |
| ResultSnapshot | RecognitionRevealSessionStore | navigation/result UI/evidence | synchronized commit-once and immutable snapshot |
| Evidence | RecognitionSessionEvidenceRecorder | bounded ZIP exporter | identity snapshot, bounded PixelCopy drain and export limits |

No evidence found in this source slice of an old-attempt result overwriting a current store entry; identity guards are present. Confirm on runtime remains NOT_RUN.
