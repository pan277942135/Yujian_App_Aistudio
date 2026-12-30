# 渔见统一高保真视觉开发工具 V1.1

[最短指令](START.md) · [场景模板](scene.example.json) · [页面适配与恢复](ADAPTERS.md) · [版本和实测范围](CHANGELOG.md) · [验收规范 V1.0](../../harness/FAST_DEVELOPMENT.md)

冻结目标 → 复用环境 → 生产组件 → 首图对比 → 定位首个偏差 → 热调优先 → 增量修改 → 普通入口确认 → 定向验收 → 交付。

从仓库根目录执行。仅用于可信本地配置、专用 Android 模拟器和隔离样本。依赖 Linux、Python 3.10+、Pillow 9.1+、ADB、SDK build-tools、仓库 JDK、现有 Gradle 缓存和已获准的模型输入。提帧另需 FFmpeg。按 AGENTS.md 准入，确认独占窗口、设备归属、应用状态和数据隔离。禁止抢占他人模拟器。普通首图也会覆盖安装 Debug 包并重启应用，保留应用数据。无隔离环境时记录缺口。

## 启动和复用

```bash
umask 077
export PILOT_DATA="$HOME/.local/state/yujian-visual/task01"
mkdir -p "$PILOT_DATA"
tool() { python3 tools/visual_dev/visual.py "$@"; }
scene="$PILOT_DATA/scene.json"
# 仅首次复制。在私有目录填写真实配置，禁止直接使用示例值。
cp -n tools/visual_dev/scene.example.json "$scene"
python3 -m unittest discover -s tools/visual_dev
adb devices -l
tool doctor "$scene"
tool serve --reserve "$scene"
```

工作台仅监听 127.0.0.1，默认端口 8765。用云内 Chromium 打开该地址，保持一个前台标签。页面针对同源请求，仅暴露当前摘要及预览图。在第二个同环境终端沿用变量和 tool 函数。常驻服务持有 android-heavy.lock，校验所有者进程启动时刻、序列号、boot、显示设置及设备状态。每次采集另有工作目录锁和设备锁。保留健康 AVD 和 daemon。未获独占窗口时只做离线工作。

首页适配器在主仓外导出已跟踪 HEAD，按符号和补丁上下文校验真实 HeroCard、Canvas、照片回执和 AGSL。只在临时副本接入 Debug 探针，依赖已有 Debug 签名配置。只允许 assembleDebug。普通包来自干净主仓。不得将导出树或诊断补丁合回产品。

```bash
# 已有同源、同配置并已核对的导出和两份 APK 时跳过 stage 和 prime
tool stage "$PILOT_DATA/export"       # scene.export 指向此绝对路径
scene=$(tool prime "$scene")           # 生成带 APK 路径和摘要的私有场景
tool prepare "$scene"
tool baseline "$scene" b01           # 普通 Launcher，冻结修改前
tool trial "$scene" d01              # 默认诊断值须与普通图相符
tool warmup "$scene" w01 --scale 1.12
tool reset "$scene" z01
tool hot "$scene" h01 --scale 1.18
tool hot "$scene" h02 --scale 0.82
tool hot "$scene" h03 --scale 1.12
tool reset "$scene" z02
tool code "$scene" c01 --scale 1.18
tool reset "$scene" z03
tool confirm "$scene" ordinary01
tool report
tool exit "$scene"
```

每个 ID 唯一，续接时沿用原 PILOT_DATA 和已固定的场景文件。调参取 0.75–1.25，拒绝重复值、越界或非有限数。reset 设回 1.0，即使诊断源码刚改变也显式覆盖。code 修改导出树的 Kotlin 默认光强，编译时核实 compileDebugKotlin 实际执行，核实签名、包、ABI、Debug 和摘要，覆盖安装后发 default 请求，保留变更描述，源码自动还原。confirm 换回固定普通包、清除私有参数文件，从无额外参数的 Launcher 校验同一记录、照片计划、几何和默认测区。若目标是正式产品改动，另以获准固化后的普通候选建立新源版本对照。exit 只结束本工具的租约和服务。不得关闭他人设备。

## 看图与计时

- 三栏固定为冻结稿、普通基线、当前实屏。保留原始 PNG，按卡宽等比配准，不拉伸两轴。可切换差异 ×4、透明叠加、修改前和 2/4/8 倍局部放大。灰色为排除区，测点坐标基于配准后画布。不同照片只比较可比区域。
- 每次参数请求绑定 PID、随机 ID、组件、记录、照片、计划、几何、参数和绘制纳秒。用 gfxinfo 的 DrawStart 和 SyncQueued 包围该次绘制，核实 CPU、GPU 完成。校验锚区、亮度方向和超过噪声的变化，最多 4 张有条件重采。重采耗时不扣除。前台浏览器解码全部图像并经两次 requestAnimationFrame，按本轮 nonce 回执。无回执不计有效显示。显示回执不能代表人工已看过。
- 每次输出 result.json、阶段日志、原图、配准图、差异、meta.json 及适用的构建、帧、参数快照。summary 和 report 同义。timing.csv 的 T0–T7 为相对起点毫秒，依次是开始、提交参数或修改、构建、安装、提交帧、截图、发布预览、浏览器显示。普通入口无探针时 T4 仅代表普通绘制日志。另列恢复、实际绘制、比较和重采。空值表示缺失或不适用。
- PILOT_CLIENT 默认 cloud。phone 仅限已有授权的本地转发和唯一手机浏览器，工具不会发布服务。offline 只到 T6。用 PILOT_SERIES 标识预先声明的不同实现批次，PILOT_RETRY_OF 关联原失败。按场景、批次、终端、模式分别统计有效率、中位数、最近秩 P95 和最大值。热调至少 10 次同进程同包，源码至少 5 次，含失败的批次不得判计时达标。仅明确要求效率评估时补足次数。
- 首次接入总成本用 report --setup-ms 毫秒数传入，prime 单记构建成本。仅同批、同场景指纹、同终端的有效 cold 全流程对照按 params.old 和 params.new 匹配相同操作，各动作先取中位耗时，再按配对差值与节省比例分别取中位数，计算节省和向上取整的回本次数。无可比数据留空。不得以普通首图代替传统全流程基准。

```bash
tool compare "$scene" "$before" "$after" "$private_new_dir"
tool frames "$clip" "$another_new_dir" 0 84 --track "$track" --threshold 0.04
```

原速片不转码，保留源文件摘要、逐帧 PTS 和原序号。单次最多 240 帧。可选轨迹 CSV 列为 frame,pts_ms,u,v,u_ref,v_ref，来自同一主体、同一片段的归一化局部坐标。PTS 误差须在 1 ms 内。keyframes.json 给出超过指定欧氏距离的首帧、横向反向帧和相对起点的归位偏差。无轨迹不推断。结合原片核对方向、节奏及自然度。
