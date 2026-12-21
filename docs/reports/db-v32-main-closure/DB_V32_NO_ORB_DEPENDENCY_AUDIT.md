# DB V3.2 No-Orb dependency audit

The production RecognizingScreen calls FishScanRevealScene. The old RecognitionProcessingScene fallback, YujianApp WaterWorldProductionOrb mount and startup WaterWorld Orb/WaterLight/Glyph preload dispatch were removed. FishScan owns the production reveal and navigation. The subject callback no longer retries through the old visual path.

Legacy renderer sources and their dedicated resources and tests were deleted. The exact removed paths, original sizes and hashes are recorded in [ORB_THREE_GENERATIONS_CLEANUP](../../audit/ORB_THREE_GENERATIONS_CLEANUP.md). The source and packaged APK are checked by scripts/verify_v32_fish_scan.py and scripts/verify_v32_production_slim.py.

Shared resources and live callers are retained. The FishScan ink renderer uses the shared MaShanZheng font. The home camera CTA and capture permission flow remain independent of FishScan. WaterLight core geometry and receipt types are consumed by RecognitionRevealSessionStore and the recognition domain. These data types do not start the deleted Orb renderer. FishRealm, Aqua Glass, camera assets and the pinned inference models remain in production.

The current all-module CI and packaged APK gates passed on 768d99964c2cf136062deab25d755d9acd334b8b. Runtime visual and Huawei performance acceptance remain pending.
