# 首页取证复核

使用仓外固定版本 Yujian_Visual_QA 的 b6bc45ba0fe0deacb96dcc86746dcc885da2cf4c，HOME_FIX_01 资源包 SHA-256 为 fa2b92b9280435529a9794d12f59dfd9817d1414409ab123fa07388caeaa03b2。按该版 tools/README.md 安装 Python、Pillow、NumPy 和 FFmpeg。设置 KIT 指向已核验解压根，RUN 指向新的私有目录。

    HG22_OUTPUT="$RUN/curve.csv" ./gradlew :app:testDebugUnitTest --tests '*HomeGoldTest'
    python3 scripts/qa/home_fix_01/verify.py "$KIT" --trace "$RUN/curve.csv"
    python3 "$KIT/tools/glass.py" "$RUN/static" --image "$RUN/still.png" --geometry "$RUN/geom.json"
    python3 "$KIT/tools/track.py" "$RUN/observed.csv" "$RUN/local.csv"
    python3 "$KIT/tools/pace.py" "$RUN/pace.json" "$RUN"/dump-*.txt

几何、遮罩和轨迹必须从实际图像独立标定。静态对照只给出剖面和相邻区估算，视频按原始 PTS 检查，不可凭时钟或近似帧判通过。状态校验另用同版 tools/evidence.py 和仓库 scripts/check_functional_rounds.py。禁止将原图、日志或设备数据放入产品树。

## 实录分析

Python 3.10+，另装 opencv-python-headless。仅在私有采集目录的工作副本运行，输出同名表会重写。保留原始文件。以下脚本对应本单使用的工具，输入需为本任务已授权设备实录，默认按 60Hz 标记疑点。

- `quick.py clip.mp4` 顺序解码，与 ffprobe 时间戳逐帧对齐，写 clip.frames.csv。可用时提取设备录制时钟。ROI 按本轮竖屏比例估算，只作变化提醒。
- `K="$KIT" python3 targets.py` 加读各 clip.log 的 monotonic 日志、clip.cfg 首尾的设备 epoch 秒与 /proc/uptime 两行、actions 的片段名及主机事件时间。产出 motion.csv。无同步轨时 ESTIMATE_ONLY，控制命令时间不能当显示时间。
- `K="$KIT" python3 locus.py motion toC1 87 432 634 1180` 输入同一张卡的静帧 toC1.png、对应实录与上述表。最后四项为卡框 ltrb，按实际尺寸修改。输出 motion-optical 下的候选峰和残差。有按住截图时用采集动作对应帧，否则取起始段。检查同一物理卡和高光污染，匹配不足不作通过依据。
- `golds.py motion pf/von2` 输入片段名或性能组路径。后者需要 lo、hi 两个单调时钟纳秒值与 log。输出 events.csv，complete-log 只代表绘制逻辑达到尾段。
- `perfdata.py` 读取 pf 各组的同名输入、fNNN 的 gfxinfo framestats、sfNNN 的窗口 --latency、before/after/rest 的 meminfo 和冻结 pace.py 生成的 out/summary.json。输出各组 summary、surface.json 与 worst.json。检查时钟窗口、采样重叠和同进程，再引用 P95。禁止提交带身份的日志、原始 epoch、照片或账号。
