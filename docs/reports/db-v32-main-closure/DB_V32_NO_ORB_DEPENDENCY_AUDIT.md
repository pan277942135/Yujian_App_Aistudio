# DB V3.2 No-Orb dependency audit

Source Main e2e46bb249defd68177af87c46f78359d51e5ab6, DB b686dcd887320642bbbf9a7114d1a78a38742d55. The DB history is retained by a two-parent merge.

The production RecognizingScreen calls FishScanRevealScene directly. The legacy RecognitionProcessingScene fallback and the YujianApp WaterWorldProductionOrb mount were removed. Application startup no longer dispatches WaterWorld Orb/WaterLight/Glyph preloads. The legacy retry from the subject callback was removed. Home capture artwork remains independent.

Remaining source includes the legacy RecognitionProcessingScene and WaterWorld renderer, referenced by instrumentation and historical tests. These sources and their assets have not been fully removed or proven absent from the APK. Shared fonts include MaShanZheng-Regular.ttf, used by Fish Scan. Do not remove shared resources without dependency verification. Full asset cleanup and APK verification remain open.
