# 页面适配和故障恢复

## 接入边界

统一调用 visual.py。cli.py 负责解析，session.py 负责独占和续接，device.py 负责采集与会话，build.py 负责增量安装前的校验，imaging.py 负责配准、测区和差异，motion.py 负责时间轴，report.py 负责统计。共用本机工作台和结果目录。V1.0 的 run MODE ID SCENE COMMAND、mark、serve、summary 仍可用。设备操作使用带 --reserve 的服务。

### 接入步骤

1. 先用 screen 适配器。复制示例至私有目录，改 adapter、scene、source、serial、package、activity、profile、state、sample、path、reference、context 和校准值。普通入口已在目标页时使用 baseline。若页面没有热调桥，不运行 hot。普通源码 code 需要可信 edit 命令数组、签名和 restore。restore 可为 launcher，或执行可信命令并在 PILOT_OUT/entry.json 写入 ordinary=true、sample、state 和实际 evidence。普通源码编辑保留在用户工作树，不自动回滚，confirm 需要干净候选。不要从未审查的场景运行命令或 Gradle 初始化脚本。
2. 把适用的照片摘要、记录身份、Session、Attempt、主题、字体、区域、几何、动画阶段及受控时间点写进 context 或 target。profile 记录渲染器、刷新率和浏览器。适配器从真实业务状态核对身份。字段本身不能证明业务到达。整份配置、冻结稿内容和设备状态共同形成 cohort。换照片、版本、字体、设备、裁区、启动实例或状态均重新准备，保留旧证据。
3. registration 的 reference_size 和 screen_size 为原图尺寸，两个 box 为各自左上右下半开边界。统一按 width 配准到 canvas，padding 为左上留白。无配准时只允许等尺寸原图。roi、anchor、include、exclude 为配准坐标，先纳入再排除动态区域。anchor 选择同一主体的静态内容，不能受调参影响。先测量空操作噪声，再冻结判据。图像不一致先排查样本、定位和时序。
4. 接入新桥时在 adapters/ 新增模块，注册于 device.adapter_for。实现 validate、verify_source、values、edit 上下文、clear、wait_draw。导出时只接真实绘制函数，另建本页注入模板，按 stage_home.py 校验唯一符号。edit 返回可构建的临时目录并保证异常恢复。wait_draw 应核验本次请求、真实路径、界面状态和对应 GPU 提交，返回结构化回执。新参数的方向和测量方式若不适用亮度，增加相应策略及负例，不关闭像素检查。
5. 扩展测试覆盖正确和错误样本、过期帧、无效值、重启、失败退出和普通入口。自定义 run 命令从 PILOT_ID、PILOT_SCENE、PILOT_MODE、PILOT_OUT 取上下文。生成等尺寸的 reference/before/current/diff 四张 PNG 和 meta.json，内容参考 device.collect。verified 仅描述技术检查。禁止自写 visible.ns。

| 页面 | 应额外核对的状态 |
| --- | --- |
| 首页玻璃 | 已接入 home_glass。自然居中、同一照片和计划、C0 与 AGSL、位置和面板。倍率 1.0 对应未改动默认值 |
| 拍照 | 权限、镜头、预览旋转和裁切、取景时刻 |
| 识别演出 | 原片、Session、Attempt、推理阶段、遮罩和帧时间 |
| 结果页与详情 | 记录、照片、来源、裁区与返回栈 |
| 鱼种选择器等 | 数据版本、过滤条件、选中项、滚动位置 |

除首页列明的路径外，表中均为接入提示。通用截图不证明业务状态或真实绘制路径。

## 恢复

- 资源冲突时先查现有服务、PID 和 boot，禁止删除他人锁或清数据。服务意外中断时用原私有根和相同设备重开 serve --reserve，重新 prepare。进程变化须重新 trial。boot 或 cohort 改变后不得继续旧帧链，先核对原包和隔离数据，再开新场景。
- 默认值偏差先看 rejected 图片和原因。入场动画、旧帧、遮挡或错图均不得跳过。检查 draw.log、completed.json、帧时间和配置，修复后用新 ID 重试。缺显示回执检查前台标签与端口。热调失败从 trial 恢复。失败的构建保留 build.log 和 edit.json。并发改动或断电后校验导出树摘要，必要时重建隔离副本。
- 非 sRGB RGBA_8888 的设备将拒绝原始帧。可在新场景设 raw_hot=false 使用 PNG，分别计时。基线落在动画过渡期时更换场景 ID 重采，禁止放宽阈值。
- 退出前使用 confirm。若进程中断导致正常命令无法继续，只在核对设备、签名、包和摘要后恢复原普通 APK，清除本工具的 files/yj-visual.in 和 files/yj-visual.tmp，从 Launcher 启动确认，再重新建档。禁止卸载、清空应用数据或手改状态伪造成功。只向仓库提交脱敏统计。

### R3 档案首页

用独立的私有临时目录准备真实生产组件的 Debug 覆盖。普通构建不加载探针。

```sh
work=$(mktemp -d)
python3 tools/visual_dev/adapters/realm.py "$work/pilot"
./gradlew -I "$work/pilot/debug.gradle" :app:packageDebug
```

沿用本地 ABI、地图与签名参数。先核对隔离设备和包签名，覆盖安装并以
`--ez visual_dev true` 从 MainActivity 打开已有档案的首页。复用 HomeProbe
的 PID 绑定、原子写入和范围校验。向应用私有 files/yj-visual.in 写入
`PID 3 run1 1.0 3 1 GLASS 0.9`，每次换 run 名称。观察 VisualRealm
首绘回执及同视口截图。LAYOUT 调选择器顶部，TEXT 调标题，
GLASS 调单双控件底色透明度，SKY 和 LIGHT 调天空遮罩与光影。
单次只调一组，范围 0.75–1.25。写入 `PID 1 restore default` 复位。
sources.json 保存原件摘要。完成后去掉临时 -I 参数增量构建，
确认 dex 无 VisualRealm 并从普通入口复测。调参截图仅作定位证据。
