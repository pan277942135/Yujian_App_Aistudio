# 渔见 AI V2.4 · R16.1 阶段交接

**暂停于 M4 的鱼体混合回归。等用户明确恢复后续做。** 记录时间为 2026-12-23 07:35 左右（UTC+8，模拟器本轮结束）。工作项 `YUJIAN_V24_R8` 保持 `VALIDATING`。没有完成视觉验收，没有推荐发布包。华为 CMS-AL20 全部为 `DEVICE_PENDING`。

## 交接位置

- 本次交接基于主干 `88a6d76f3797f7563521c5a6d14c126ccf688685`。最新已合入产品代码是 `249c60b97cb401c0bed61568eacc1c5246c3e041`。交接只更新状态、报告和构建日志。请从最新主干读回本文件和 `WORK_EXECUTION_STATE.json`。
- M4 是**本地在制版本**，没有产品提交。只拉 GitHub 得到 M3 功能。需从同机交接目录取 `M4_wet_WIP.complete.zip`，SHA256 为 `bd652e16e451f32b9c8cc5447c3b3997305841d8e8edc5555987bb1794650f5c`。其中含 12 个改动文件和 10 个新增文件。下文列出源码指纹，防止误把基础补丁当成完整快照。
- 开发依据为 R16.1 Persistent Kit V3，包摘要 `082f703dc889154928d57ad8bd05bc9df4affc4b010576ab882df4aa35c99153`。已核验包内 179 项。完整目标为 `Yujian_V24_Visual_Demo_R16_1.html`，摘要 `88f60800a8eaa4b8995ff1c43701eb3799ee8d7fa55dbd48e1ab5b6a6247dbd5`。R13 冻结时间，R14 负责鱼境，两拨效果采用 R16.1。隔离回放不写鱼获，不能替代真实业务验收。
- 复测以 API 36、x86_64、720×1592、315 dpi、1×、WHPX 和软件图形为主。录屏用原始 PTS。设备跑分、每帧到屏、摄像头画质、手感和触觉均不可外推。原图、Mask、视频、运行日志、会话及私有诊断留在原机。

## 已经合入主干的工作

下表为已核验的历史主干检查，各行绑定状态提交。主机测试按对应构建的 XML 统计，失败、错误、跳过均为零。未将 CI 或编译视为视觉通过。

| 阶段 | 产品提交 | 主干状态提交 | 宿主测试 | Android CI | 准入 | Debug 制品 ID |
|---|---|---|---:|---|---|---:|
| M1 | [175b440c5f9b](https://github.com/pan277942135/Yujian_App_Aistudio/commit/175b440c5f9bb18c2c21096320588de654f8f890) | [9d8fdf4d11f4](https://github.com/pan277942135/Yujian_App_Aistudio/commit/9d8fdf4d11f4b2d1920d54eb72835f60f6b474a9) | 929 | [51135416429 ✓](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/51135416429) | [51135416143 ✓](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/51135416143) | 17580731478 |
| M2 | [284e650374f6](https://github.com/pan277942135/Yujian_App_Aistudio/commit/284e650374f6dd0cca8016c88887a4fc83ac1c7a) | [9832f9c3bf0a](https://github.com/pan277942135/Yujian_App_Aistudio/commit/9832f9c3bf0ada8827bc35648dfdb7a5bbebd210) | 931 | [51161890390 ✓](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/51161890390) | [51161889974 ✓](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/51161889974) | 17592241850 |
| M3 | [249c60b97cb4](https://github.com/pan277942135/Yujian_App_Aistudio/commit/249c60b97cb401c0bed61568eacc1c5246c3e041) | [88a6d76f3797](https://github.com/pan277942135/Yujian_App_Aistudio/commit/88a6d76f3797f7563521c5a6d14c126ccf688685) | 939 | [51189622214 ✓](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/51189622214) | [51189622136 ✓](https://github.com/pan277942135/Yujian_App_Aistudio/actions/runs/51189622136) | 17603354878 |

### M1 · H01 识鱼准入

旧原包 `8806b18` 真实测量的检测、分类、分割分别为 3699、3506、45640 ms，任务有交叠。旧录像只有 `RENDER_ASSETS_UNAVAILABLE`，随后走静态结果，未进入正式 S。不能仅凭该汇总日志认定更细的旧包拒因。

同图新诊断在 A3 左边界复现平滑曲线控制点外框与像素前景误比，偏差约 7.364，阈值 3。检查 `MaskForeground.kt`、`FishScanRenderAssetFactory` 和 `FishScanRevealScene.kt`。已将比较基准对回可信真实前景。错位、损坏、篡改二值及曲线仍被拒。未换模型、降分割门槛或注入识别结果。

`dev06_arc_real` 真实相册运行在原片 34.811 s 到 T0、62.190 s 到 S，等待 27379 ms。其间 Mask 终态前 18010 ms，之后到开演 9369 ms。两圈有效帧分别为 8、5，封存和接管成功，S 至 O 为 6730 ms。浅水母版进入 Result，A→B→A 有实际画面。该次无保存。解体过快、旧撒花混色、接管稀疏仍待解决。其他稀疏帧样本曾触发描边回执拒绝，勿绕过。

### M2 · H02、H03a、H03b 保存和详情

- H02 在 `AquaGlassHomeScreen.kt` 到相册翻页器及卡片之间丢失属主范围，目标几何无法与保存请求一致。旧录像数据就绪到目标不可用约 5463 ms，保存确认约 295 ms。开发复现目标等待 5062 ms。修后 `m2_final_A` 约 454 ms 得到目标；从保存到照片稳定约 3152 ms。另一路 `m2_final_direct` 约 3378 ms。两种出口分别单次保存仅多一条，定位同一记录。数据量和跟踪负担不同，不能当作同机速度承诺。
- H03a 的早期空白独立存在。旧片约 485 ms，修属主后仍约 244 ms。根层共享照片先画再进入详情后，复验抽到的帧内未再见空白。H03b 旧片的详情接管另等约 5025 ms；属主、记录、版本与实际绘制匹配后，本组未再超时。
- 续查 `YujianApp.kt`、`SavedPhotoFlight.kt`、`CatchDetailTransition.kt`、`FishRecordHeroCard.kt`。接住照片、主图水光、奖励时点、位置跳变及停帧仍须跟进，两个出口的 `VISUAL_FAIL` 不得清掉。另有第二圈证据不足走静态分支和 B01 低可信样本。

### M3 · H04 和拍摄入口

- `m3_before_plain` 到 `m3_final_plain` 同机只录屏时，系统相册回调到照片首见 4305→1907 ms；加跟踪配对 `m3_before_A` 到 `m3_final_A` 为 4898→1989 ms。对应修后可绘到首个水光绘制为 24、29 ms。首对可辨水纹的录像上界为 781、480 ms。**100 ms 内肉眼反馈尚无充足证据。** 仅录像的正式底板 T0 约 2897 ms，T0 到 S 约 25669 ms，预览没有提前启动识别时钟。
- 相册取消、重选、同图重试、旧请求隔离、拒绝后主动再授及 CameraX 虚拟后摄真实 JPEG 均有运行记录。`m3_clear` 原片 71.722 s 快门、75.053 s T0、101.978 s 起演，109.415 s 附近记录 Result 首绘。设备组件用例另有 6 项通过。虚拟后摄不代表真机。
- 相机入口 540 ms 峰值偏迟，240 ms 按下脉冲采样不足。`capture_entry_late` 保持开放。P0 构图另有 `m4_commit_p0` 的 30 张原生底图，六种标准比例、超长和八种 EXIF 组成 15 对，两入口逐像素相同。六档与超长的矩形和渐变偏差最大 0.00005 参考单位。该组不覆盖整页、重试或所有极端素材。

## M4 在制内容与本轮结论

`M4_wet` 仅编译了识鱼 UI 模块的 Debug 单测和 AndroidTest。该模块 72 个 XML、422 项测试，失败、错误、跳过均为 0。工作区汇总含旧模块，不能据此声称本轮全仓通过。AndroidTest 包 SHA256 为 `bd82f908ef029c0bd639c8cd5e207e6ce3f5a83bee050b1453dff7ea2a6da4a4`，257160016 bytes。资源宿主沿用 M3，M4 尚无完整应用 APK。DEX 核验两项候选均开。M4 运行采用同一真实分割的隔离绘制器，未调用新一轮生产推理、保存或导航。

| 组件 | 本地实现与边界 |
|---|---|
| `build.gradle.kts`、`TwoBeats`、`CatchSpray`、`CelebrationMarks` | Debug 默认开，`-Pyujian.r161=false` 选 R13，`-Pyujian.r14=false` 独立关闭鱼境。Release 维持关闭。普通、初获、高阶、关闭总母粒 36/52/64/0，候选水滴与金光分别为 24+12、35+17、43+21、0。以同一真实墨字完成绘制为发花条件。 |
| `CrystalOptics`、`FishScanV32Elements`、`LiveCrystal` | 水晶内部斜向扫光、真实快门碎片和鱼名落点。预热水纹及花瓣资源。早期隔离回放未预热水纹，`M4_prime` 起才和真实入口一致，旧数据要分开。 |
| `FishScanR4Assets`、`FishResultFramingPlanner`、`FishScanRevealOverlay`、`FishScanRevealScene` | 真实字形、同光心、同目标宽高适配，H 前只做无交互预布局。旧实片标题交接可见约 173→141 px 跳变，须在真实 Result 再量。 |
| `WaveBasis`、`FishContourDistanceField`、`ScanWave`、`LightBand` | 并行预备距离场、鱼境和波场，避免无效像素计算。辅助波纹和水晶切面在有限原生像素表面绘制，真实主波及抠图独立。 |
| `RealmMaster`、`SubjectDissolve` | 原鱼和入水母版先在原切片网格预乘混合，再按同一投影绘制。大切片保留原路径。此项有未解决的像素差异。 |
| `MeasuredRevealTest`、`ProjectionFramesTest`、`InkPlacementTest`、`R161RevealTest`、`WaveBasisTest` | 提交监听提前于 draw，仍须实际画出对应样本。定点读回、原速回放、构图及宿主回归分开。早期停帧缺回执的失败样本保留。 |

### 最后一次原速隔离复测

以下时间均指各自原片。调用次数与屏上可辨的帧分开。两次均有两圈绘制签收与最终提交回调，无法据此确认正常应用的 O、表单交互和真实到屏。

| 观察 | 深水普通档 `m4_wet_deep` | 浅滩初获表现 `m4_wet_shallows` |
|---|---|---|
| 绘制样本及回执 | 70，末次回调 S+6364 ms | 83，末次回调 S+6388 ms |
| 波段、扫光、解体调用 | 8、2、13，强反光仅一次 | 6、4、17，强反光三次 |
| 扫光 | f71，12.0965 s，仅约 52 ms，扫动不充分 | f115–117，13.3743 s 起，能辨别移动 |
| 水滴和金光 | 水滴 f85–86，13.064 s 起；金光 f89–94，13.302 s 起。未采到 S+5020–5070 专属空隙提交 | 水滴 f135–137，14.514 s 起；f138–140 有空隙；金光 f141–149，14.712 s 起，S+5430 仍有尾光 |
| 视觉缺口 | 解体中约 225 ms、交接约 336 ms 的 PTS 间隔 | 交接约 301 ms 的 PTS 间隔 |

`M4_prime` 的第一段水波曾有约 700/749 ms 的绘图命令至换缓冲延迟。`M4_band` 的分数混合仍有约 453/468 ms。`M4_wet` 两次没有对应的长帧告警，原速仍有上述跳帧。记录不到告警不能推导所有帧达标。模拟器还不足以判定硬件表现。

### 首个失败断点与恢复顺序

1. **`m4_wet_clock` 为 FAIL。** `MeasuredRevealTest.kt:145` 在定点窗口采样前调用 `compareBlends`。`logcat.txt` L534 对应 S+3320，56091 个采样位置，平均绝对 RGB 差 0.597874，最大单通道差 **7**。L654 指向 `MeasuredRevealTest.kt:309`。开发回归要求均值小于 2 且最大差不超过 6。此限值是内部回归阈值，尚未证明出错像素位于鱼鳍或肉眼可见。
2. S+2500、2537、2750、3050 的最大差为 0、2、3、4。3320 为第五点。3599、3600、5900 与全部 65 个窗口读回为 `NOT_REACHED`。随后采集脚本检查 PNG 集合失败是次生错误。请先定位最大差的像素坐标、透明度、预乘取整及缩放过滤顺序，对照 `RealmMaster.subject` 的旧层和 `SubjectDissolve.issue`。保留原反例和阈值，先核实两端零差，再复测动态区。不能硬判分割或鱼境母版本身错误。
3. 恢复时先核验下方指纹和 Git 状态。若保留了原工作区，不要重复应用补丁。否则在相同产品基础的干净独立目录比对 12 个原文件，再从完整快照的 `files/` 恢复 22 个明确文件。`working.patch` 单独使用会漏未跟踪新增项。若远端其他人已推进，先比对上游、保全双方更改并做非破坏性整合。
4. 读取 `AGENTS.md`、`CONTROL_PLANE_REGISTRY.yaml`、`PROJECT_MASTER_STATE.yaml`、`WORK_EXECUTION_STATE.json`，重跑仓库准入。沿用 `execution_v2` 中开放的 `blend_equivalence` 和相关问题。先做修复准入、最小负例与两景复验。每组新编号，不覆盖首轮证据。
5. 按同一份代码验证 R16.1 / R14 的开开、关开、开关、关关组合，读取包内值、运行策略和实际画面。核对 A 原色与水下差异，做真实 Mask 的四档同景 1× 隐名对照，先记录观察再揭档。记录档不可伪造业务成就。重测短名、长名、等待边界、后台暂停、失效回调、静态分流及真实 6200 ms 链路。现有盲看工具已准备，尚未执行四档盲看。
6. 上述不能取代真实应用的构建、识别和视觉回归。按阶段完成宿主测试、Lint、应用及设备测试包、真实相册 A01、真实签收、双面及原速同景对比。开发数据仍为 12.5 cm、2.6 kg。通过仓库门禁后才合入 M4 代码，另作指向真实产品提交的状态检查点，核实主干及新的 CI。禁止把此次交接提交当作 M4 产品提交。

## 尚未完成的工作

- **M5 未启动。** 首页背景和玻璃材质、正反拖动/边界/翻页落定、拍摄往返、补光和时序。Result 长重边界、键盘、时间、位置、改种、异常恢复。Result 双向 360 ms，详情双向 890 ms，两个保存出口、B 面保存、打断与重入、落卡水光及统计奖励。两景独立保存后强停倒序回读、旧数据、损坏、可选写失败、游客迁移及账号隔离。
- **FULL_01 未启动。** 开发完成后重新获取主干最新 `docs/design/Yujian_V24_Demo_R1_R16_Acceptance_Contract.md`，再生成完整台账。当前模板 280 行，另有 12 条差距和 21 条运动核验，最终以新合同为准。第一项必须是实际冷启 A01、36.5 cm 和 1.28 kg，保存、同条详情双向翻面、返回与重启回读。再完成 B 真图补充保存、C 虚拟传感器实拍、D 最终字节冷启、连续三轮及其他适用场景。
- **M6、RETEST、最终交付未开始。** 首测记录不可覆盖。保留 PASS、FAIL、VISUAL_FAIL、NOT_REACHED、NOT_RUN、BLOCKED 的实际证据，再独立复验。没有最终推荐 APK、最终全流程录像、全量报告或最终 Evidence ZIP。旧基线、阶段应用和隔离录像都不能代替交付。华为验收由用户另行集中进行。

## 本地代码指纹

路径相对仓库根目录。`NEW` 对应未跟踪文件。只列源码指纹和续做定位，不提交未准入的产品代码或私有证据。

| 路径 | 状态 | SHA256 |
|---|---|---|
| `recognition-ui/build.gradle.kts` | MODIFIED | `4bbf305036888dfd36a1bad68f423bfaa691257ff4003948cba9602d268f6d81` |
| `recognition-ui/src/androidTest/java/com/yujian/ai/ui/recognition/v3/MeasuredRevealTest.kt` | MODIFIED | `040fe48d5cb4afec9562f61c67a2687ebf762c64ee698989bbe93b722a64e777` |
| `recognition-ui/src/androidTest/java/com/yujian/ai/ui/recognition/v3/ProjectionFramesTest.kt` | NEW | `e66041fdba463b0eb747e4dc40b9bbecab6a8c37f0b22a2e58b0c4303948269a` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/CatchSpray.kt` | MODIFIED | `582e7fb8ca0f077c82f36541a39850dffea3f95d3812a5de1f9c02536dd01bc3` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/CelebrationMarks.kt` | NEW | `e93b9bd253f008c7aa27705bf893bb4bbbf981456c323e6037a2f41cb1e086c0` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/CrystalOptics.kt` | NEW | `a061d2a076ca40037a36740881a4f8fa21676fdb436f6a1d974af58a5643d553` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishContourDistanceField.kt` | MODIFIED | `2f1ecc4ba938d0ba542517459d3412c12aa18ad07456e11f0b3949070ec4a0cc` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishResultFramingPlanner.kt` | MODIFIED | `1da13eca7a70684fa9191078fe9bfecc7befac304b25f101195abb11d9d2fed9` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanR4Assets.kt` | MODIFIED | `65b8126d52e77aed51fb77c0718915f61b0d0d19132629f0eeea100833c44e0f` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanRevealOverlay.kt` | MODIFIED | `a1b363c24a1a4f8e91b4b13cfb25d1bc0c4a1b87b0985309fd17403b1d5f75d6` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanRevealScene.kt` | MODIFIED | `ba9f53a4833f5576fea3e121fac6a38597bfa8dc88ed5fbb90d108340e212121` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanV32Elements.kt` | MODIFIED | `a1c864e7e2c3bb0f16fc05d1ecd5e404e51f7f382185f45d1b27044d247fe61e` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/LightBand.kt` | NEW | `3ad14b6aefd730c0887001974e195189328521fc7adf3710333560f59e6a3e8c` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/LiveCrystal.kt` | MODIFIED | `b8aa910a34b5d67c28a3346e1fc8f06152de01094029d32668f6515da8faab48` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/RealmMaster.kt` | MODIFIED | `11db81565a2f16db562507e858438d20897a6cf8eaf09bf0b84876030af8f3e1` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/ScanWave.kt` | MODIFIED | `1acb078388c896a01cd552e1efaf7e340d24517e2863ddf346a4b5472796993f` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/SubjectDissolve.kt` | NEW | `fd8c313e5177f2a17b62acae854efa3001e73b8c9fc283d620c6afcfc22203b9` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/TwoBeats.kt` | NEW | `ee1c9b34727b84928a2bbcb182148f57647aae692d61367bd4cb2b3e05ce0043` |
| `recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/WaveBasis.kt` | NEW | `10bcfeb556c7c53a45a1367dd1e7962851cfc46e45101b59a40aafd89fc95a3c` |
| `recognition-ui/src/test/java/com/yujian/ai/ui/recognition/v3/InkPlacementTest.kt` | NEW | `cdd312f3606c762150bfa1804512ec9b1a11900ba7f36e594083fd30a28d19de` |
| `recognition-ui/src/test/java/com/yujian/ai/ui/recognition/v3/R161RevealTest.kt` | NEW | `7f04e328514fe78d2cad6ba640850dbc1572057ccde297366f06985f77cedaec` |
| `recognition-ui/src/test/java/com/yujian/ai/ui/recognition/v3/WaveBasisTest.kt` | NEW | `d12b554c4bcb746facb0c33245ac1e49ed871c2f36ac8693c9b6ddc24897a6b0` |
