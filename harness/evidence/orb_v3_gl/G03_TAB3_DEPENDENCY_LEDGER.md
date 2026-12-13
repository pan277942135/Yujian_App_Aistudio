# G03｜Tab3 Orb 完整依赖清单（按实际代码建立）

来源：`AI-Orb-Demo` @ `2c2f3edf95b4fe339f7943b5c4821c1f7bb01081`，包 `com.example.orb`
目标：`waterlight-renderer/src/main/java/com/yujian/ai/waterlight/orbv3/`

文件级台账（逐文件、含行数、含排除理由）：
- `orb_dependency_ledger.md`（人读）
- `orb_dependency_ledger.json`（机读，由 `D:\DB\scripts\orb_dep_manifest.py` 生成）

台账结论：demo `com/example/orb` 共 **62 个 kt / 18,515 行**；迁移 **48 个**，按理由排除 **14 个**，
**缺失 0 个**。目标侧另有 1 个新增文件 `host/OrbV3GlHost.kt`（本工程自有 ES3 Host，demo 无）。

## 1. 依赖不是"一个渲染器"，而是五层

| 层 | 职责 | 迁移后文件 |
|---|---|---|
| Host | ES3 context、GL 环境采集、3D 纹理校验 | `host/OrbV3GlHost.kt` |
| Scene 编排 | pass 顺序、相机、遥测、模式切换 | `scene/AIOrbScene.kt`、`scene/FrameTelemetryStats.kt` |
| Core 渲染 | 体积 + 玻璃壳单 pass 合成 | `scene/OrbFluidVolumeRenderer.kt`、`scene/AIOrbCore.kt` |
| 子系统 | 背景/丝带/高光/粒子/后处理/运动/光照 | `scene/AIOrbBackground.kt`、`AIOrbOrbitRibbons.kt`、`AIOrbEnergyHighlights.kt`、`AIOrbParticles.kt`、`AIOrbPostProcessing.kt`、`AIOrbMotionController.kt`、`AIOrbLighting.kt` |
| 数据/几何 | 3D 体积、资产清单、V3 相机、参考取景 | `v3/*`（12 文件）、`gl/*`（5 文件）、`geometry/OrbGeometryBuilder.kt`、`config/AIOrbConfig.kt` |

## 2. 逐 pass 清单（ORB_ONLY，`AIOrbScene.renderOriginalOrbOnlyFrame` L642–703）

| Pass | 内容 | 实现 |
|---|---|---|
| 1 | 深翡翠青氛围空间 + 多层 bokeh | `AIOrbBackground.draw` |
| 2 | 远景水晶水滴 / 微粒（z=0 深度层） | `AIOrbParticles.drawPass(0)` |
| 3 | 后半球 3D 有机 Resident 丝带（被玻璃壳折射） | `AIOrbOrbitRibbons.drawPass(0)` |
| 4 | 后半球 HDR 星芒 | `AIOrbEnergyHighlights.drawPass(0)` |
| 5 | 抓取「背景 + 后丝带」作为折射源 | `AIOrbPostProcessing.captureRefractionSnapshot` |
| 6 | **体积 raymarch + 双壁玻璃壳 + caustics + 折射合成（单 pass）** | `AIOrbCore.draw` → `OrbFluidVolumeRenderer.draw` → `CoreFluidShaders` |
| 7 | 前半球 Resident 丝带（对玻璃球做硬件深度测试） | `AIOrbOrbitRibbons.drawPass(1)` |
| 8 | 前半球星芒 + 前景水滴 | `AIOrbEnergyHighlights.drawPass(1)` + `AIOrbParticles.drawPass(1)` |
| 9 | HDR Bloom + ACES Filmic + sRGB 2.2 输出 | `AIOrbPostProcessing.executePostProcessToScreen` |

必须纠正的一个常见误判：**Glass / Caustics / Fluid 不是三个独立 pass**。
三者都在 `CoreFluidShaders` 的同一个 `CORE_GLASS_FRAG` 程序里完成：3D 体积采样（`sampler3D uFluidVolume`）、
双层玻璃壁的厚度/边缘/折射合成（`mix(originalBg, finalGlassCol, edgeAlpha)`）、以及 caustics 纹理采样。
把 `OrbFluidVolumeRenderer` 单独搬走而丢弃 scene 编排，会得到"有球没有丝带、没有折射源、没有后处理"的残骸。

## 3. 五条 Resident 丝带（真实代码中的冻结身份）

`AIOrbOrbitRibbons.rebuildMeshes` 内硬编码，非运行时随机：

| code | 语义 | 位置 |
|---|---|---|
| `C01` | 冰青水带（ice cyan water band） | 中景 |
| `G01` | 翡翠海带（emerald kelp）后 | 后半球 |
| `G02` | 翡翠海带 前 | 前半球 |
| `A01` | 暖金丝带 后 | 后半球 |
| `A02` | 暖金丝带 前 | 前半球 |

另有 `SEC_C01` / `SEC_A02` / `SEC_A01` 三条次级伴随轨，跟随主轨 sculpted 轨迹（非独立机械环）。

## 4. Tab3（TASK_PERIMETER_DEMO）额外层

`AIOrbScene.renderTaskPerimeterFrame` 在 Pass 0–9 之前插入照片层，之后追加能量与水光：

| 阶段 | 内容 | 实现 |
|---|---|---|
| T0 | 背景板 + 照片（UV/色彩管线） | `task/PhotoTextureRenderer`、`PhotoFrameGeometry`、`PhotoUvTransform`、`PhotoColorPipeline` |
| T1–T9 | 与 ORB_ONLY 同构的 9 个 pass（同一 core，改为任务相机 `taskViewMatrix/taskProjMatrix`） | 同上 |
| T10 | 6 关键帧能量流丝带 | `task/TaskEnergyRibbonRenderer` + `TaskEnergyController` + `TaskEnergyGeometry` + `TaskWaterLightShaders` |
| T11 | Perimeter 水光（外框水光、底部焦散、L4 水滴） | `task/PerimeterWaterLightRenderer` + `PerimeterRibbonMeshBuilder` + `PerimeterPathGeometry` + `PerimeterArcLengthTable` + `Tab2PerimeterGpuTextures` |
| T12 | GPU 证据抓帧 | `task/TaskGpuEvidenceCapture`、`v3/OrbGpuReferenceCapture` |

## 5. 程序化生成内容（无资产，不可遗漏）

以下几何/场全部在运行时用代码生成，没有任何 PNG/OBJ 兜底，迁移时若漏文件会直接黑屏或空场景：

- `geometry/OrbGeometryBuilder`：球体与双壁壳网格（位置/法线/切线）
- `v3/CrystalLensGeometry`：晶体透镜腔体几何
- `v3/ReferenceMeniscusProfile`：液面弯月廓形（`phi > 0` 为上方透明晶腔）
- `scene/AIOrbOrbitRibbons.rebuildMeshes`：5 条 Resident + 3 条次级轨的程序化丝带网格
- `scene/AIOrbParticles`：32768 预算的粒子系统（38 组）
- `scene/AIOrbEnergyHighlights`：HDR 星芒几何
- `scene/AIOrbBackground`：多层 bokeh 背景
- `task/PerimeterPathGeometry` + `PerimeterRibbonMeshBuilder` + `PerimeterArcLengthTable`：Perimeter 路径弧长表与网格
- `task/TaskEnergyGeometry`：6 关键帧能量流几何
- `scene/AIOrbMotionController`：Resident 周期相位与核心自转时钟

## 6. 明确剔除（含理由）

| 文件 | 理由 |
|---|---|
| `task/Tab2WaterWorldSceneRenderer.kt` (653 行) | Tab2 专属场景宿主，Tab3 不引用 |
| `task/Tab2UnderwaterBackgroundRenderer.kt` | Tab2 专属水下背景 |
| `task/Tab2LayoutGeometry.kt` | Tab2 专属布局数学 |
| `task/Tab2SphereCompositeMath.kt` | Tab2 专属球面合成 |
| `task/Tab2IndependentPerimeterController.kt` | Tab2 专属 perimeter 驱动 |
| `task/Tab2DebugOptions.kt` | Tab2 调试面板状态 |
| `task/PhotoSourceDecoder.kt` | 照片 EXIF/bitmap 解码属应用层职责，内核只接受已解码帧 |
| `ui/` 全部 7 文件 | demo 的 Compose 画布/调参面板/ViewModel/图标/模拟识别页；生产由真实识鱼页面承载 |

`Tab2PerimeterGpuTextures.kt` **保留**，因为 `PerimeterWaterLightRenderer` 依赖它做 perimeter 贴图。
其资产 `assets/tab2_background/` 已随迁移补齐。

## 7. V2 legacy（保留但 V3 不执行）

- `scene/AIOrbInnerFluid.kt`、`scene/AIOrbFluidMath.kt`：V2 的程序化内腔流体几何。
  V3 单一体积管线用 256×256×32 的 `GL_TEXTURE_3D` raymarch 取代，二者均**未被实例化**
  （全仓仅自身定义与 `AIOrbMotionController` 的注释提及）。
- 保留原因：`AIOrbConfig` / `RenderDebugMode` 的 V2 回归路径仍可引用；不作为 V3 的渲染证据。

## 8. 已实际驱动 / 未实际驱动

| 范围 | 状态 |
|---|---|
| ORB_ONLY 的 Pass 1–9（背景/粒子/丝带/星芒/折射抓取/体积+玻璃/caustics/后处理） | **已实际驱动**，见 `g02_orb_only.jpg` |
| TASK_PERIMETER_DEMO 的照片层 + 9 pass + Perimeter 水光 | **已实际驱动**，见 `g02_task_perimeter_demo.jpg` |
| T10 能量流 6 关键帧（`TaskEnergyController` 时间轴推进） | 已加载并参与帧循环，但未逐帧比对 6 关键帧 |
| T12 GPU 证据抓帧（`OrbGpuReferenceCapture` / `TaskGpuEvidenceCapture`） | 未驱动，未产出参考帧比对 |
| `drawDensitySlice` / `CoreDiagMode` 各诊断模式 | 未驱动 |