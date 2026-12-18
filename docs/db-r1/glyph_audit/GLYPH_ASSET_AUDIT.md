# DB_R1 Glyph/Orb 资产审计（自动生成）

- 生成时间：2026-12-17T21:11:49.007867+08:00
- 资产根：`D:\DB\Yujian_App_Aistudio\waterlight-renderer\src\main\assets`
- 文件总数：143；总大小：40.3 MB

| 分层 | 文件数 | 大小 MB |
|---|---:|---:|
| C_CONTRACT_OR_MANIFEST | 12 | 0.62 |
| C_OTHER_JSON | 60 | 0.63 |
| C_TEXT | 2 | 0.01 |
| G0_FONT | 2 | 23.63 |
| G0_MATERIAL_TEXTURE | 8 | 0.35 |
| G1_FIXED_TEXTURE_OR_ATLAS | 41 | 6.87 |
| R_OTHER | 18 | 8.20 |

## JSON 合同计数（顶层键）

### `orb_v3/manifest/MASTER_FIDELITY_V32.json`
```json
{
 "schemaVersion": "'AI_ORB_V3_2_MASTER_FIDELITY_1_0'",
 "referenceMaster": "dict(5)",
 "camera": "dict(9)",
 "outerGlass": "dict(10)",
 "innerCavity": "dict(17)",
 "fluidVolume": "dict(11)",
 "emeraldFolds": "dict(4)",
 "sapphireValleys": "dict(6)",
 "aquaRegion": "dict(4)",
 "caustics": "dict(3)",
 "residentC01": "dict(5)",
 "residentA01": "dict(7)",
 "residentA02": "dict(7)",
 "residentG01": "dict(5)"
}
```
### `orb_v3/manifest/ORB_V3_ASSET_MANIFEST.json`
```json
{
 "schemaVersion": "'AI_ORB_V3_WEBP_VOLUME_MANIFEST_1_0'",
 "architecture": "'WebP-First 3D Volume Hybrid Rendering (GLES 3.0)'",
 "generatorSeed": "20261120",
 "referenceMaster": "dict(6)",
 "volume": "dict(16)",
 "maps": "list(3)",
 "summary": "dict(4)"
}
```
### `transition_contracts/energy_stream_contract.json`
```json
{
 "schema": "'tab3-energy-stream-contract/1.3'",
 "streams": "list(38)",
 "geometryImplementation": "'PHASE_2_TBD'"
}
```
### `transition_contracts/glyph_coverage_matrix.json`
```json
{
 "sourceClassMap": "dict(3)",
 "species": "list(15)"
}
```
### `transition_contracts/orb_glyph_runtime_contract_v2.json`
```json
{
 "schema": "'ai-orb-glyph-runtime-contract/2.0'",
 "taskId": "'AI_ORB_GLYPH_P0_FULL_TRANSITION_CLOSURE_V2'",
 "runtimeSourceRegistry": "'LIVE_WATER_WORLD_DRAW_BINDINGS'",
 "expectedDrawBindings": "56",
 "sourcePartition": "dict(12)",
 "capture": "dict(5)",
 "particles": "dict(6)",
 "energyStreams": "dict(4)",
 "glyph": "dict(8)",
 "timelineMs": "list(6)",
 "states": "list(8)",
 "prepareTimeoutMs": "30000",
 "animationWatchdogMs": "8000",
 "deviceVisualEvidence": "'PENDING_USER_DEVICE_QA'"
}
```
### `transition_contracts/particle_source_contract.json`
```json
{
 "schema": "'tab3-particle-source-contract/1.3'",
 "groups": "list(38)",
 "particleCount": "None",
 "deterministicSeedPolicy": "'SHA256(TAB3_TRANSITION_P0_01_V1_3 || DrawBindings SHA256 || ParticleGroupId), f",
 "sourceIdentitiesMustRemainSeparate": "True",
 "legacyMvp4096CountIsNotFrozen": "True"
}
```
### `transition_visual_execution/v1_1/CRYSTAL_MATERIAL_PRESET.json`
```json
{
 "schema": "'water-world-v21-p0-02-crystal-material-preset/1.0'",
 "sourceSchema": "'water-world-v2.1-crystal-material-execution-preset/1.1'",
 "sourceSha256": "'7181192143f9107b1eabb74495f948757da68f938202008520f548ccee0cefc1'",
 "profileId": "'CRYSTAL_CYAN_GOLD_R1'",
 "colorSpace": "'sRGB inputs; convert to linear RGB before shading; output sRGB after tone limit",
 "parametersDoNotClaimPhysicalRecovery": "True",
 "parameters": "dict(12)"
}
```
### `transition_visual_execution/v1_1/ENERGY_PATHS.json`
```json
{
 "schema": "'water-world-v21-p0-02-energy-paths/1.0'",
 "sourceSchemas": "list(2)",
 "coordinateSpace": "'SCENE_CANVAS_PX_TOP_LEFT'",
 "keyframeMs": "list(6)",
 "paths": "list(15)"
}
```
### `transition_visual_execution/v1_1/GLYPH_STROKES.json`
```json
{
 "schema": "'water-world-v21-p0-02-glyph-strokes/1.0'",
 "sourceSchema": "'water-world-v2.1-glyph-stroke-formation/1.1'",
 "sourceSha256": "'388d681fb67d609a1e81e50c3837ed87a0e7cdf43b132cdc6cd5bcbfd30c6122'",
 "targetGlyph": "'鲫鱼'",
 "sameGlyphIdentityThroughKF04KF05KF06": "True",
 "coordinateSpace": "'SCENE_CANVAS_PX_TOP_LEFT'",
 "timeContractMs": "dict(3)",
 "formation": "dict(7)",
 "strokes": "list(43)"
}
```
### `transition_visual_execution/v1_1/OBJECT_BEHAVIOR.json`
```json
{
 "schema": "'water-world-v21-p0-02-object-behavior/1.0'",
 "sourceSchema": "'water-world-v2.1-object-dissolve-behavior/1.1'",
 "sourceSha256": "'a2eed256b018235c77712ff9d4ad61cc13a8d6966297a9f061cbe667f7762c3b'",
 "coordinateSpace": "'SCENE_CANVAS_PX_TOP_LEFT'",
 "objects": "list(46)"
}
```
### `transition_visual_execution/v1_1/PRODUCTION_ASSET_MANIFEST.json`
```json
{
 "schema": "'water-world-v21-production-asset-manifest/1.0'",
 "resourceVersion": "'WATER_WORLD_V21_P0_02_R1_1'",
 "sourceMainSha": "'4543f54dc5dc38a5b433fa9f32897b6724e4d574'",
 "sourceResourceAdmission": "'VISUAL_EXECUTION_RESOURCE_BLOCKED; history preserved; production calibration au",
 "productionAssetRoot": "'transition_visual_execution/v1_1'",
 "assetCount": "14",
 "sourceResourceGroups": "dict(6)",
 "assets": "list(14)",
 "exclusions": "list(6)"
}
```
### `transition_visual_execution/v1_1/SOURCE_PATH_BINDINGS.json`
```json
{
 "schema": "'water-world-v21-p0-02-source-path-bindings/1.0'",
 "sourceSchema": "'water-world-v2.1-particle-group-authored-stream-binding/1.1'",
 "groupCount": "38",
 "bindings": "list(38)",
 "anchorPolicy": "'Use a pixel sampled from the current T0 source mask; never trust static insideS"
}
```
### `transition_visual_execution/v1_1/TIMELINE.json`
```json
{
 "schema": "'water-world-v21-p0-02-timeline/1.0'",
 "sourceSchema": "'water-world-v2.1-six-frame-visual-execution-timeline/1.1'",
 "sourceSha256": "'30df6747c465483f0771bf2f7f0d9e6cbb309f7b54442b32b668a6d98a902d97'",
 "durationMs": "3200",
 "keyframeMs": "list(6)",
 "recordingTimeMapStatus": "'UNRESOLVED; do not map screenshot seconds to runtime milliseconds'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/A01_back_upper_left_mesh.json`
```json
{
 "vertices": "list(158)",
 "indices": "list(468)",
 "resident_id": "'A01'",
 "pass_id": "'02_RESIDENT_BACK'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_A01_UPPER_LEFT_BACK'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/A01_front_left_embrace_mesh.json`
```json
{
 "vertices": "list(314)",
 "indices": "list(936)",
 "resident_id": "'A01'",
 "pass_id": "'10_RESIDENT_FRONT'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_A01_LOWER_LEFT_FRONT'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/A02_back_lower_halo_mesh.json`
```json
{
 "vertices": "list(210)",
 "indices": "list(624)",
 "resident_id": "'A02'",
 "pass_id": "'02_RESIDENT_BACK'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_A02_BOTTOM_HALO_BACK'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/A02_front_lower_strand_mesh.json`
```json
{
 "vertices": "list(262)",
 "indices": "list(780)",
 "resident_id": "'A02'",
 "pass_id": "'10_RESIDENT_FRONT'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_A02_LOWER_STRAND_FRONT'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/B01_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/B02_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/B03_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/B04_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/B05_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/B06_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/B07_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/B08_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/B09_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/C01_back_lower_thread_mesh.json`
```json
{
 "vertices": "list(210)",
 "indices": "list(624)",
 "resident_id": "'C01'",
 "pass_id": "'02_RESIDENT_BACK'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_C01_LOWER_THREAD_BACK'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/C01_front_lower_right_mesh.json`
```json
{
 "vertices": "list(262)",
 "indices": "list(780)",
 "resident_id": "'C01'",
 "pass_id": "'10_RESIDENT_FRONT'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_C01_LOWER_RIGHT_FRONT'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/G01_back_arch_mesh.json`
```json
{
 "vertices": "list(366)",
 "indices": "list(1092)",
 "resident_id": "'G01'",
 "pass_id": "'02_RESIDENT_BACK'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_G01_UPPER_RIGHT_BACK'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/G01_back_outer_veil_mesh.json`
```json
{
 "vertices": "list(210)",
 "indices": "list(624)",
 "resident_id": "'G01'",
 "pass_id": "'02_RESIDENT_BACK'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_G01_SECONDARY_VEIL'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/G01_front_lower_sweep_mesh.json`
```json
{
 "vertices": "list(262)",
 "indices": "list(780)",
 "resident_id": "'G01'",
 "pass_id": "'10_RESIDENT_FRONT'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_G01_LOWER_LEFT_FRONT'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/G02_back_right_rim_mesh.json`
```json
{
 "vertices": "list(158)",
 "indices": "list(468)",
 "resident_id": "'G02'",
 "pass_id": "'02_RESIDENT_BACK'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_G02_RIGHT_RIM_BACK'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/G02_back_upper_arc_mesh.json`
```json
{
 "vertices": "list(314)",
 "indices": "list(936)",
 "resident_id": "'G02'",
 "pass_id": "'02_RESIDENT_BACK'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_G02_UPPER_LEFT_BACK'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/G02_back_upper_hairline_mesh.json`
```json
{
 "vertices": "list(210)",
 "indices": "list(624)",
 "resident_id": "'G02'",
 "pass_id": "'02_RESIDENT_BACK'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_G02_UPPER_HAIRLINE'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/G02_front_right_embrace_mesh.json`
```json
{
 "vertices": "list(262)",
 "indices": "list(780)",
 "resident_id": "'G02'",
 "pass_id": "'10_RESIDENT_FRONT'",
 "hypothesis": "'RENDER_HYPOTHESIS_WORK2_G02_RIGHT_LOWER_FRONT'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB01_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB02_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB03_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB04_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB05_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB06_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB07_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB08_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB09_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB10_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB11_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB12_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB13_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/IB14_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/WW_FISH_01_v16_mesh.json`
```json
{
 "vertices": "list(119)",
 "indices": "list(576)",
 "source_asset_sha256": "'056b55e6f61fb353b8db2fa8631176a4caca330f2f1d5460eba9a7a72d8cc134'",
 "source_mesh_sha256": "'92ee6d8781512ccc691369d22c9e559ae9d5f96002148d463b3ed28d8edca685'",
 "method": "'SOURCE_MESH_FULL_GRID_CONNECTIVITY_PRESERVING_GT_VERTICES'",
 "scale_xy": "list(2)",
 "center_px": "list(2)",
 "rotation_radians": "-0.1037455723323466"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/WW_FISH_02_v16_mesh.json`
```json
{
 "vertices": "list(119)",
 "indices": "list(576)",
 "source_asset_sha256": "'565b78326a259484fb78a542cb7c2f0ce8cf831eb080c28b1bf93a469615bbd8'",
 "source_mesh_sha256": "'aa6d440a6aeaab8f6da7c4108346b09a5f08eca7a35c03b0ec9f7f4914413741'",
 "method": "'SOURCE_MESH_FULL_GRID_CONNECTIVITY_PRESERVING_GT_VERTICES'",
 "scale_xy": "list(2)",
 "center_px": "list(2)",
 "rotation_radians": "-0.07225095419491269"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/WW_FISH_03_v16_mesh.json`
```json
{
 "vertices": "list(119)",
 "indices": "list(576)",
 "source_asset_sha256": "'c8def6b8d5e66463b903a2fa329f2e1f354067598931233b0e29c966d32ef6d1'",
 "source_mesh_sha256": "'cf770c425a2b953f89be74206742dc0e2be3c91381f1c87a024ec000d0369c8d'",
 "method": "'SOURCE_MESH_FULL_GRID_CONNECTIVITY_PRESERVING_GT_VERTICES'",
 "scale_xy": "list(2)",
 "center_px": "list(2)",
 "rotation_radians": "-0.09585784476510775"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/WW_FISH_04_v16_mesh.json`
```json
{
 "vertices": "list(119)",
 "indices": "list(576)",
 "source_asset_sha256": "'714a0afa95e6c3d802044bbb745334875bd79640960b35ee40bc4125a2d3b44d'",
 "source_mesh_sha256": "'df710d01b6d3a87b88eb1602df267a9b0c51424c255ec3e05f8040797bf90727'",
 "method": "'SOURCE_MESH_FULL_GRID_CONNECTIVITY_PRESERVING_GT_VERTICES'",
 "scale_xy": "list(2)",
 "center_px": "list(2)",
 "rotation_radians": "-0.08342552272789859"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/environment_quad.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/far_plant_left_bg_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/far_plant_mid_bg_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/far_plant_right_bg_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/far_rock_left_bg_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/far_rock_right_bg_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/plant_left_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/plant_mid_sprout_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/plant_right_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/rock_01_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/rock_02_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/rock_03_v16_mesh.json`
```json
{
 "vertices": "list(4)",
 "indices": "list(6)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/sphere_mesh.json`
```json
{
 "vertex_layout": "list(8)",
 "vertices": "list(1225)",
 "indices": "list(6912)",
 "primitive": "'TRIANGLES'",
 "object_id": "'sphere'",
 "source": "'V2.1 measured layout; procedural UV sphere'",
 "source_sha256": "'471d5660b6b2e8b2064e188e3acf451d42d5ce2a39509beb6c9d1bab3d0da8c2'"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/geometry/water_disc.json`
```json
{
 "vertices": "list(130)",
 "indices": "list(384)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/lighting/lighting.json`
```json
{
 "ambient": "list(3)",
 "key": "dict(3)",
 "rim": "dict(2)",
 "bloom": "dict(3)",
 "volumetric": "dict(1)",
 "time_seconds": "0"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/materials/materials.json`
```json
{
 "glass": "dict(8)",
 "water": "dict(8)",
 "fish": "dict(8)",
 "resident": "dict(8)",
 "plant": "dict(8)",
 "rock": "dict(8)",
 "background": "dict(8)",
 "bubble": "dict(8)"
}
```
### `water_world_v2_1/02_SUPPLEMENTED_ASSETS/materials/optical_config.json`
```json
{
 "schema_version": "'water-world-optics/1.1-work2'",
 "work2_round": "5",
 "canvas_size": "1254",
 "sphere": "dict(3)",
 "auxiliary_textures": "dict(6)",
 "background_atmosphere": "dict(7)",
 "glass_refraction": "dict(18)",
 "water_normal_distortion": "dict(11)",
 "caustics": "dict(8)",
 "bloom": "dict(7)",
 "bokeh": "dict(2)"
}
```
### `water_world_v2_1/03_SCENE_GRAPH/draw_bindings.json`
```json
{
 "schema_version": "'water-world-draw-bindings/2.1-work2'",
 "work2_round": "5",
 "canvas_size": "1254",
 "time_seconds": "0",
 "pass_order": "list(11)",
 "optical_nodes": "list(5)",
 "draws": "list(56)",
 "status": "'WORK2_ROUND_5_ELEVEN_STAGE_RENDER_GRAPH'",
 "missing_passes": "list(0)",
 "gpu_validation": "'PENDING_DEVICE_HARDWARE_GPU'"
}
```
### `water_world_v2_1/source_provenance.json`
```json
{
 "schema": "'yujian-water-world-runtime-assets/1'",
 "sourceRepository": "'pan277942135/AI-Orb-Demo'",
 "sourceCommit": "'da0e3ce155172a981507ede1b6a073b550ba3a44'",
 "sourceClosure": "'releases/water-world-v2-v21/tab3_transition_p0_01_v1_3/03_SOURCE_ASSETS/source_",
 "assetFileCount": "73",
 "assetBytes": "9706307",
 "treeSha256": "'984dd3fa088c5351cc8baafdda05da8566d548d0f4c96fb9ff1f201b4112626d'",
 "files": "list(73)"
}
```

## 数值/长度=82 的静态命中

- `transition_contracts/orb_glyph_runtime_contract_v2.json`: [('$.sourcePartition.totalGpuSourceCountIncludingCoreVolumeSlices', 'int', 82)]
- `transition_visual_execution/v1_1/GLYPH_STROKES.json`: [('$.strokes[22].widthProfilePx', 'len(list)', 82), ('$.strokes[22].widthProfilePx', 'len(list)', 82)]