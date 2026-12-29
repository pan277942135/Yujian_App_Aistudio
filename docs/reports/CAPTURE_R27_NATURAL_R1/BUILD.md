# 构建和重放

## 来源与软件门禁

开工基线及源树见 baseline.json。工作树起初干净。固定合同 [CAPTURE_R27_NATURAL_R1](https://github.com/pan277942135/Yujian_Visual_QA/blob/d14e1413cc4ea663150f5219ad90a2eb31843ab4/CAPTURE_R27_NATURAL_R1/START.md) 和 [R27](https://github.com/pan277942135/Yujian_Visual_QA/blob/17a691b1a630e352391d12d1c229639fe46eefe5/CAPTURE_R27/START.md) 均从产品仓外读取。增量包校验含 62 条判断、27 个已合入路径、45 组受控、27 个入口目标、624 组数值对照。母版 SHA-256 为 2f38e651cedd246327642458519dd388dbab026a37ebc8c5b5aa77e4ce522513。工具和格式自检不计产品通过。

1. 在隔离的基线副本执行 `git apply --check /路径/NaturalR1.patch` 后应用补丁，暂存到独立索引并 `git write-tree`，结果应与 tree.txt 一致。合入时复核的产品提交为 [8c7f8905](https://github.com/pan277942135/Yujian_App_Aistudio/commit/8c7f8905c484b0029f13d5c702f8bfda66330c13)，可直接核对其 Git 树。changes.csv 包含新增文件及逐文件 SHA-256。
2. 依现有仓库流程准备生产资源。使用 `python3 scripts/bootstrap_android_recognition_assets.py`，构建期间生成的模型合同和合入版已打包资产对比一致，构建结束核验并恢复仓内原始快照。生成物不纳入补丁。未改模型、服务、账户或控制面。
3. build.txt 是实际生成的识鱼模块开关和版本。Debug 与 Release 中 R14、R161 均开启，V101_QA 关闭。本地构建标记 LOCAL_UNVERIFIED。调试观测和强制组件输入不作为发布可用性证明。只编译 Release Kotlin，未签发、安装或验证正式发布包。
4. software.csv 列实际 Gradle 任务、命令组耗时、各项结果与原始输出摘要。使用 4 workers、--continue、--console=plain 和 8 GiB Gradle JVM，未 clean。单独步骤如无独立起止计时则留空。unit.csv 为全量 JVM 汇总，按模块取一次有效 XML。最后一组 Gradle test 使用全部最新缓存。识鱼模块 762 和应用 570 项在绘制修复后已执行，结果模块 23 项在首次全量调度中执行，清单变化后再做应用定向检查。初次任务耗时 181 秒和 351 秒，宿主更新后两项增量调度为 10 秒和 124 秒。共 1,660 项，失败、错误、跳过均 0。历史合入版报告为 1,648 项。directed-jvm.csv 列其中 45 条定向用例，未重复累计。
5. 启动与结尾仓库准入通过。rounds.py 状态返回 3，表示原 JOINT_DIAGNOSIS 仍有效。工具复核 18 份继承文件内容摘要不变。没有因软件门禁通过而消除正式阻断。

## 排障保留

- 先在合入实现上复现 ClockRecoveryTest 失败，30 Hz、4810 后无回调 500ms，5048–5613 仅用 433ms。修复后同一断言通过。时钟诊断与展示帧分开。
- H 回执新增测试先发现仅依赖分类公式会接受宿主未认定高置信的 0.68 例子。补宿主与公式双重校验，再验旧尝试、异图及不可信轮廓，目标测试变绿。
- 早期开发包出现 1500ms 保护到期仍未确认。日志为 NOT_CONFIRMED，保留失败，不计到最终候选。同包识别依赖、开关和模型清单另核。中间包还出现移动水缘硬边，对应 seam.csv。最终录像和统计按摘要隔离，不选优替换。
- 本地辅助脚本起初误把自测库测试应用当作主应用的 instrumentation，要求所有 APK 同签。核对 Manifest 后按目标包分组验证。主应用与匹配 androidTest 同签。recognition-ui 的 instrumentation 以自身为目标，使用独立证书，已验包签名与实际安装摘要。apk.json 给出 APK 身份。基线与候选主应用 124 项打包资产逐一相同，packaged-assets.csv 摘录模型及画面资源核对项。全部为本地包。
- 本表记录本地构建，推送后的 CI 按最终提交查询。本次可分发材料不含测试输入照片、设备私有记录、原始屏录、完整日志和 APK。

## 版本边界

- 配置测试在第一次软件检查后新发现夜间模式切换触发重建。同一张照片与同一个尝试重复调用了分类和主鱼流程。原始失败见 extra-checks.csv 的 night0。Compose 宿主接收 uiMode、orientation、screenSize、smallestScreenSize 的变更，识别不随这四类配置变更重建。保留系统其它类型的重建机制。该改动影响共享 MainActivity，其他页面的窗口适配仍需独立回归。
- 顶层与 iteration 子目录的源码树差异已核实只有 app/src/main/AndroidManifest.xml。顶层普通入口为更新后的包，首次对照和保存、后台实测见 iteration。组件自测 APK 的 SHA-256 在修改前后相同，设备 VSYNC 与移动水缘像素用例据此复用，受控矩阵另行重跑。
- 本地辅助签名校验及软件明细工具独立于产品仓原有校验脚本。仅纠正辅助工具的验证目标，仓库门禁保持原样。各 APK 独立签名校验均通过。
