| # | source (com/example/orb) | demo lines | status | target lines | note |
|---|---|---|---|---|---|
| 1 | `config/AIOrbConfig.kt` | 167 | MIGRATED | 167 |  |
| 2 | `geometry/OrbGeometryBuilder.kt` | 534 | MIGRATED | 534 |  |
| 3 | `gl/CoreFluidShaders.kt` | 1235 | MIGRATED | 1235 |  |
| 4 | `gl/RibbonOpticsShaders.kt` | 605 | MIGRATED | 605 |  |
| 5 | `gl/ShaderProgramReadinessAdmission.kt` | 235 | MIGRATED | 235 |  |
| 6 | `gl/ShaderProgramReadinessReceipt.kt` | 52 | MIGRATED | 52 |  |
| 7 | `gl/ShaderUtils.kt` | 345 | MIGRATED | 345 |  |
| 8 | `scene/AIOrbBackground.kt` | 61 | MIGRATED | 61 |  |
| 9 | `scene/AIOrbCore.kt` | 80 | MIGRATED | 89 |  |
| 10 | `scene/AIOrbEnergyHighlights.kt` | 169 | MIGRATED | 169 |  |
| 11 | `scene/AIOrbFluidMath.kt` | 297 | MIGRATED | 297 |  |
| 12 | `scene/AIOrbInnerFluid.kt` | 95 | MIGRATED | 95 |  |
| 13 | `scene/AIOrbLighting.kt` | 35 | MIGRATED | 35 |  |
| 14 | `scene/AIOrbMotionController.kt` | 353 | MIGRATED | 353 |  |
| 15 | `scene/AIOrbOrbitRibbons.kt` | 778 | MIGRATED | 778 |  |
| 16 | `scene/AIOrbParticles.kt` | 193 | MIGRATED | 193 |  |
| 17 | `scene/AIOrbPostProcessing.kt` | 222 | MIGRATED | 222 |  |
| 18 | `scene/AIOrbScene.kt` | 1077 | MIGRATED | 1089 |  |
| 19 | `scene/FrameTelemetryStats.kt` | 142 | MIGRATED | 142 |  |
| 20 | `scene/OrbFluidVolumeRenderer.kt` | 626 | MIGRATED | 630 |  |
| 21 | `task/OrbViewportTransform.kt` | 104 | MIGRATED | 104 |  |
| 22 | `task/PerimeterArcLengthTable.kt` | 75 | MIGRATED | 75 |  |
| 23 | `task/PerimeterPathGeometry.kt` | 236 | MIGRATED | 236 |  |
| 24 | `task/PerimeterRibbonMeshBuilder.kt` | 220 | MIGRATED | 220 |  |
| 25 | `task/PerimeterWaterLightRenderer.kt` | 757 | MIGRATED | 757 |  |
| 26 | `task/PhotoColorPipeline.kt` | 94 | MIGRATED | 94 |  |
| 27 | `task/PhotoFrameGeometry.kt` | 119 | MIGRATED | 119 |  |
| 28 | `task/PhotoSourceDecoder.kt` | 226 | EXCLUDED | - | photo EXIF/bitmap decode owned by the app layer, not the kernel |
| 29 | `task/PhotoTextureRenderer.kt` | 273 | MIGRATED | 273 |  |
| 30 | `task/PhotoUvTransform.kt` | 68 | MIGRATED | 68 |  |
| 31 | `task/Tab2DebugOptions.kt` | 48 | EXCLUDED | - | Tab2-only debug panel state |
| 32 | `task/Tab2IndependentPerimeterController.kt` | 162 | EXCLUDED | - | Tab2-only perimeter driver |
| 33 | `task/Tab2LayoutGeometry.kt` | 352 | EXCLUDED | - | Tab2-only layout math |
| 34 | `task/Tab2PerimeterGpuTextures.kt` | 187 | MIGRATED | 187 |  |
| 35 | `task/Tab2SphereCompositeMath.kt` | 103 | EXCLUDED | - | Tab2-only sphere composite |
| 36 | `task/Tab2UnderwaterBackgroundRenderer.kt` | 204 | EXCLUDED | - | Tab2-only underwater background |
| 37 | `task/Tab2WaterWorldSceneRenderer.kt` | 653 | EXCLUDED | - | Tab2-only scene host; Tab3 does not use it |
| 38 | `task/TaskEnergyController.kt` | 454 | MIGRATED | 454 |  |
| 39 | `task/TaskEnergyEvidence.kt` | 182 | MIGRATED | 182 |  |
| 40 | `task/TaskEnergyGeometry.kt` | 253 | MIGRATED | 253 |  |
| 41 | `task/TaskEnergyRibbonRenderer.kt` | 189 | MIGRATED | 189 |  |
| 42 | `task/TaskGpuEvidenceCapture.kt` | 270 | MIGRATED | 270 |  |
| 43 | `task/TaskSceneLayoutSnapshot.kt` | 83 | MIGRATED | 83 |  |
| 44 | `task/TaskWaterLightShaders.kt` | 775 | MIGRATED | 775 |  |
| 45 | `ui/AIOrbCanvas.kt` | 118 | EXCLUDED | - | demo Compose canvas wrapper; production screen supplies its own SurfaceView host |
| 46 | `ui/AIOrbControls.kt` | 880 | EXCLUDED | - | demo tuning panel (880 lines of sliders); not part of the render kernel |
| 47 | `ui/AIOrbViewModel.kt` | 142 | EXCLUDED | - | demo-only parameter state holder |
| 48 | `ui/DemoTab.kt` | 11 | EXCLUDED | - | demo tab enum |
| 49 | `ui/OrbMaterialIcons.kt` | 224 | EXCLUDED | - | demo icon assets |
| 50 | `ui/Tab2WaterWorldCanvas.kt` | 125 | EXCLUDED | - | Tab2-only canvas |
| 51 | `ui/TaskRecognitionDemoScreen.kt` | 551 | EXCLUDED | - | demo recognition mock screen; production uses the real recognition flow |
| 52 | `v3/CrystalLensGeometry.kt` | 100 | MIGRATED | 100 |  |
| 53 | `v3/MasterFidelityV32.kt` | 520 | MIGRATED | 520 |  |
| 54 | `v3/OrbCameraSnapshot.kt` | 234 | MIGRATED | 234 |  |
| 55 | `v3/OrbGpuReferenceCapture.kt` | 555 | MIGRATED | 555 |  |
| 56 | `v3/OrbV3AssetFailure.kt` | 51 | MIGRATED | 51 |  |
| 57 | `v3/OrbV3AssetManifest.kt` | 288 | MIGRATED | 288 |  |
| 58 | `v3/OrbV3AssetPathResolver.kt` | 89 | MIGRATED | 89 |  |
| 59 | `v3/OrbV3RuntimeReportWriter.kt` | 117 | MIGRATED | 122 |  |
| 60 | `v3/OrbVolumeTexture3D.kt` | 643 | MIGRATED | 643 |  |
| 61 | `v3/OrbWebpAssetLoader.kt` | 414 | MIGRATED | 414 |  |
| 62 | `v3/ReferenceMeniscusProfile.kt` | 65 | MIGRATED | 65 |  |
