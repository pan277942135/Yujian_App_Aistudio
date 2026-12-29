# 识鱼全流程自然呈现 R1

[产品源码 8c7f8905](https://github.com/pan277942135/Yujian_App_Aistudio/commit/8c7f8905c484b0029f13d5c702f8bfda66330c13) · [定向报告](REPORT.md) · [交接记录](handoff.json) · [待复验](RETEST.md)

本次按负责人授权合入 Main，保留 FLOW_R2 第三轮联合诊断。正式功能验收仍有阻塞，未启动第四轮。

|检查范围|交付件|
|---|---|
|构建、准入与改动|[构建说明](BUILD.md)、[软件门禁](software.csv)、[单测](unit.csv)、[文件变更](changes.csv)|
|同图前后对照|[样本](paired.csv)、[时长](latency-stats.csv)、[时长图](timeline.html)、[测量方法](MEASUREMENTS.md)|
|普通入口与组件|[路线观察](ordinary-route.csv)、[完整视觉缺口](ordinary.csv)、[受控矩阵](scene_matrix.csv)、[62 条判断](decisions.csv)|
|诊断与历史|[配置与重开](extra-checks.csv)、[首次定向复验](iteration/paired.csv)、[继承状态](inherited-status.json)、[原账摘要](ledger.sha256)|

在本目录运行 `sha256sum -c SHA256SUMS` 可校验仓内交付件。原始证据摘要只供授权环境核对。原片、录屏、设备日志、APK 和重复的源码补丁未纳入仓库。表格采用 UTF-8 和 LF 换行。
