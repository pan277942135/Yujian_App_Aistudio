# 渔见｜统一高保真视觉开发工具 V1.0

[启动指令](START.md) · [精准验收规范](../../harness/FAST_DEVELOPMENT.md) · [工作入口](../../AGENTS.md) · [场景样例](scene.example.json)

改一项，看到同一组件的真实变化，再决定下一步。Android Main 维护工具，Visual_QA 保存冻结参照和任务入口。工具仅协助测量，权限、分支、计轮、签收按 Main 与有效专项执行。

| 场景 | 优先方法 | 出口 |
|---|---|---|
| B 布局、颜色、材质 | 同一台 AVD、正式渲染函数、固定照片和状态。已有调参能力先复用 | 冻结稿、修改前、当前三栏，差异 ×4、透明叠加、测区读数与残差 |
| C 动效和交接 | 真实素材、原速短片，按事件对齐相邻帧，调试可定相位 | 记录首个偏差帧、时间、正常速度及反向归位，候选真实入口复核 |
| 结构或算法改动 | 在原工作树增量构建、覆盖安装、恢复普通入口 | 绑定源码、补丁、APK 摘要、安装及显示回执。涉及 D 另核实落库、回读和归属 |

## 1　复用原云机

先核对 Main 准入、合同、首败、历史停测和设备独占窗口。原会话已有健康 API 36 时直接使用。固定序列号、boot_id、分辨率、密度、字体、主题、素材 ID、裁切和动效相位。禁止抢设备、例行 clean、清数据、重复冷启或新开云资源。无 KVM 时标记 NOT_RUN_INFRA_UNAVAILABLE，保留 A 档结果。调试源码、原始图片、账号、日志、台账留在仓外私有目录。设备锁只协调同用户本工具的单次操作，整个窗口仍须遵守设备调度。

宿主需要 Linux、Python 3.10+ 与 Pillow。动效另需 FFmpeg 和 ffprobe。设备使用原 Android 工具链。下列命令从 Android 仓库根目录执行，所有终端共享同一私有路径。首次开始新任务时设置唯一 RUN，续接复用原值。

```bash
umask 077
: "${TASK_ID:?请先指定当前授权任务 ID}"
export RUN="$HOME/.local/state/yujian-visual/$TASK_ID"
export PILOT_DATA="$RUN/session"
mkdir -p "$RUN"
V=tools/visual_dev
python3 -m unittest discover -s "$V"
python3 "$V/visual.py" serve
```

仅在同机浏览器前台打开 http://127.0.0.1:8765/ 。不要向公网暴露端口。浏览器只读展示，改值由 Codex 在另一终端下发。原云机的 R1 私有适配器若仍可用，直接接入下述 run 协议，保留其绘制与样本校验。先确认其范围、版本和普通入口一致性。

## 2　普通首图与配准

首次从 scene.example.json 复制场景到仓外，禁止覆盖旧配置。替换 source 为修前实装版本对应的 40 位 SHA，填真实 serial、profile、sample、state、path 和 reference。示例坐标和阈值仅演示格式。根据同相位重复截图的波动定噪声，冻结参数后再看候选。roi 是目标测区，anchor 是不受改动影响且能辨认照片和裁区的稳定区域，两者均为左上含、右下不含的像素矩形。避免纯色和动态背景。先核实数据与图片身份，锚区只能筛查，不能独自证明身份。

用同视口参考图。若设计稿和实屏尺寸不同，另存原件并用真实定位点记录统一缩放、平移、裁切、遮罩和变换参数。禁止直接非等比拉伸。原图与注册图保留索引。尺寸不同或身份、几何不明时暂停像素判定。

```bash
V=tools/visual_dev
CFG="$RUN/scene.json"
test -e "$CFG" || cp "$V/scene.example.json" "$CFG"
# 完成上述校准并从普通入口停在固定场景后执行
python3 "$V/visual.py" run baseline ref01 HOME_D python3 "$V/device.py" "$CFG"
```

每次使用新 ID。baseline 只截修前实屏一次，此时中、右同图。下一次有效采集自动显示三栏。保留原截图、测区、残差、亮度和每次失败。不同入口、样本或设备另建场景，不重置功能台账。

## 3　首页反射热调

内置示例针对首页 R3 的 AGSL 反射强度。它是按正式源码重建的可选桥接模板。仅在已授权调试副本中使用，不能当成原云机补丁复刻或量产参数。程序只导出已提交 HEAD，先确认与基线一致、签名和数据可兼容、空间充足、资源可用。仓外副本仅构建 Debug，不提交、不发布，不替换正式入口或重写整张卡。

```bash
BASE_SHA="$(git rev-parse HEAD)"
python3 "$V/stage_home.py" "$RUN/debug-export"
(cd "$RUN/debug-export" && SOURCE_SHA="$BASE_SHA" ./gradlew :app:assembleDebug --build-cache)
# 以下序列号与包路径须和已确认场景一致
adb -s emulator-5554 install -r "$RUN/debug-export/app/build/outputs/apk/debug/app-debug.apk"
adb -s emulator-5554 shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n com.yujian.ai.uiv2/com.yujian.ai.MainActivity
# 回到同一照片和同一状态。核实诊断包哈希、默认绘制路径与普通包一致
python3 "$V/visual.py" run trial default01 HOME_D python3 "$V/device.py" "$CFG"
python3 "$V/visual.py" run hot h01 HOME_D python3 "$V/device.py" "$CFG" --scale 1.12
python3 "$V/visual.py" run hot h02 HOME_D python3 "$V/device.py" "$CFG" --scale 1.00
```

导出器核对 AquaGlassUnifiedMaterial 的唯一接点。Debug 通过 run-as 原子改值，范围 0.75–1.25，绑定进程和随机请求号。正式 setR3Light 仅调整 power，成功绘制后等待硬件帧提交，再核验前台、同一设备、照片锚区、测区变化及亮度方向。调参影响当前进程内使用此组件的卡片，测量限单张居中静态卡。Canvas、未按预期绘制、旧帧、漂移、反向异常均不算热调成功。失败后记录首错，恢复默认并重验 trial，勿自动重试刷分。普通包回装前在调试包内清除调试文件，保留私有原始记录。

```bash
adb -s emulator-5554 shell run-as com.yujian.ai.uiv2 rm -f files/yj-visual.in files/yj-visual.out files/yj-visual.tmp
```

## 4　源码修改与普通候选

回到原工作树。配置 edit 为本专项已授权的单次精确编辑命令参数数组，命令需核对旧值、文件范围和预期变更，禁止空跑。只执行可信命令。内置 restore 为 launcher，仅适合普通启动即能恢复该卡的情况。其他入口提供自己的 restore 参数数组，沿普通交互导航、核实素材与状态，在 PILOT_OUT/entry.json 写入 ordinary=true、sample、state 和非空 evidence 索引。恢复失败原样保留，无自动绕行。

```bash
python3 "$V/visual.py" run code c01 HOME_D python3 "$V/device.py" "$CFG"
# 授权固化候选后从干净普通源码重新验证，无热调入口
python3 "$V/visual.py" run confirm final01 HOME_D python3 "$V/device.py" "$CFG"
python3 "$V/visual.py" summary
```

code 从执行编辑前开始计时，要求受跟踪文件实际改变。confirm 不执行编辑。均包含增量构建、install -r、恢复、截图、比对和显示。确认 APK 来源、版本、构建日志、业务归属并做普通入口最短正例、反例与相邻回归。视觉候选的图像一致、亮度更近，不能覆盖暖色、文字对比、投影和运行时回退等独立问题。

## 5　动效与其他页面

```bash
python3 "$V/motion.py" "$RUN/ordinary.mp4" "$RUN/motion-a" 20 55
```

按原片解码顺序提取从 0 开始的闭区间，单次最多 240 帧，记录原始时间戳与哈希。对照参考、修前和候选同一事件，另记首个偏差帧与原因。不可只比帧号，禁止用插帧或静帧替代原速验收。识别、结果、详情等页面复用同一计时器与看图页，按任务接入真实 Session、Attempt、模型、蒙版、几何与组件。上游变化时快照失效。未接入热调的页面直接走增量路径。

可替换适配器协议沿用 R1。调用 `visual.py run MODE ID SCENE COMMAND ...`。适配器读取 PILOT_OUT、PILOT_MODE、PILOT_ID、PILOT_SCENE，写等尺寸 reference.png、before.png、current.png、diff.png（冻结与当前绝对差 ×4）及 meta.json。后者含 id、scene、verified、source、profile、path、sample、frame、metrics、params，可补 cohort、apk_sha256 和原件索引。只有相应设备与画面校验通过才写 verified=true。分段可调用 `visual.py mark STAGE`。写完退出，禁止由采集器伪造浏览器回执。

## 6　衡量收益和签收

- result.json 记录开始、发布、显示回执与总时间。浏览器前台解码并经历两次动画帧后回传对应随机号。缺回执记 NO_ACK，云内浏览器时间和手机端实际看到的时间分报。timing.csv 与 summary.json 保留有效数、失败、P50、最近秩 P95、最大值和混组。冷启、预热、接入、首图、完整墙钟与等待另列。
- 仅专项效率评估采用同场景 10 次热调 P95 ≤5 秒、5 次源码小改 P95 ≤120 秒，不能变成日常最低轮数。匹配同输入同改值的旧路径，逐对计算节省秒数与比例，取中位数。回本次数为额外一次性投入除以正的中位节省秒数再向上取整，缺数据不估。TIME_ONLY_OK 只说明本组耗时。
- [原打样合同](https://github.com/pan277942135/Yujian_Visual_QA/blob/04acbd6bce40c8ce499941488f74bea4b964eb2f/HOME_GLASS_PILOT_R1/Contract.md)对应云机反馈中首批最慢 6.09 秒，两次旧帧。修正后热调 10/10，P95 3.875 秒，源码 5/5，P95 21.59 秒，预热另计 89.42 秒。仅为原 D 卡云内历史结果。此版本桥接、其他页面、华为手机与最终画质须分别验证。
- 继续用仓外 functional-rounds.json 与 `python3 scripts/check_functional_rounds.py "$RUN/functional-rounds.json"`。参数探索不替代候选复验，不能用诊断名义逃避计轮。B 填 baseline_ref、before_ref、after_ref，C 填 clip_ref、keyframes_ref，真实通过另附 real_entry_ref、设备和 APK 哈希。保留更严约束和联合诊断状态。技术指标不自动签收，不自动发布。
