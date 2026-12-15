# Pinned MagicTouch V2 model source

This directory stores the unchanged model bundle from
`pan277942135/Fish-Segmentation-Benchmark-Demo` at commit
`31353b716d344d316e1a25371cac418b7a719c4d` as four raw byte chunks. The chunks
are concatenated without transformation into
`app/src/main/assets/models/magic_touch_v2_int8.task` by the `preBuild` Gradle
task. `scripts/materialize_magictouch_model_asset.py` performs the same check
before the CI source-asset gate runs.

The materializer rejects any size or SHA-256 mismatch. The expected output is
30,525,312 bytes with SHA-256
`38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03`.

The reconstructed `.task` file is generated and git-ignored; the checked-in
parts are the authoritative source bytes. SlimSAM remains the production
segmentation route until the later MagicTouch runtime and quality gates pass.
