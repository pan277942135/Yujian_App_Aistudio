# YuJian Design Source of Truth

This directory is the design source of truth for YuJian / 渔见.

## Principles
1. Frozen visuals are product inputs, not suggestions.
2. Product behavior and visual hierarchy must not be silently redesigned during implementation.
3. Shared tokens/components are preferred over page-local lookalikes.
4. Empty Home and Normal Home are the highest-priority visual baselines.
5. Nature → real catch → memory → information → interaction → data → achievement is the required visual hierarchy.
6. 1080×1920 / 9:16 is the design reference canvas; runtime layouts must remain adaptive.
7. Design source/reference assets do not ship inside the APK unless explicitly mapped to runtime assets.
8. For page-state expansion, **关键内容独立出图；辅助状态、组件状态、边界状态按内容合并出图**.

## Core UI V1
- Empty Home
- Normal Home
- Recognition Result
- FishRecordDetail
- My Catches
- Fish Guide

System specification: `design/system/core_visual_v1/YuJian_Core_Visual_System_V1.md`.

## Empty Home V2 runtime source

`design/pages/home/empty_home` is the frozen Empty Home V2 design-to-runtime source of truth.
It contains the original visual source, reproducible reusable masters, contracts, validation
outputs, and Android evidence. The Android runtime is the only platform represented by this V2
delivery; no iOS or HarmonyOS readiness claim is implied.

## Normal Home V1 design package

`design/pages/home/normal_home` is the Design Frozen page package for the Home state with one or more valid FishRecords.

Its canonical visual remains `design/system/core_visual_v1/reference/normal_home_v1.png`.
Behavior, visual interpretation, motion, haptic, sound, assets, authority ordering and freeze status are versioned inside the page package.

Design Manager 二级菜单：
`design/pages/home/normal_home/navigation.json`

Current Normal Home menu:
- NH01 主页面｜多鱼获状态 — current Frozen visual authority
- NH02 第一条鱼首页 — independent Hi-Fi to add
- NH03 页面状态与异常 — combined board
- NH04 组件状态与内容边界 — combined board
- NH05 响应式与交互 — combined board
- NH06 背景与环境权威 — authority board / Morning Lake source relationship

Normal Home package V1.1 closes NH06: `Morning_Lake_Master_V1.png` is the background bitmap authority and the Frozen NH01 reference remains composition authority. Runtime uses a byte-identical source copy with centered viewport crop.

## Recognition Result V1 design package

`design/pages/recognition/result` is the Design Frozen 3+2 package for the Recognition Result bridge.

Design Manager 二级菜单：
`design/pages/recognition/result/navigation.json`

Current Recognition Result menu:
- RR00 结果总览 — 3+2 shared rules / final closure board
- RR01 高置信结果 — independent Frozen Hi-Fi
- RR02 中置信结果 — independent Frozen Hi-Fi
- RR03 低置信结果 — independent Frozen Hi-Fi
- RR04 未检测到鱼 — independent Frozen Hi-Fi
- RR05 图片质量不足 — independent Frozen Hi-Fi

The five state-level Frozen references remain under `design/pages/recognition/design/05–09`.
The system-level `recognition_result_v1.png` defines shared Result visual language, while the five state references define state-specific composition.

Design closure and Android Runtime alignment are tracked separately.

## Recognition Capture · 首次拍照教学 V1.2

`design/pages/recognition/first_use_camera_guide` 是 Recognition Capture 的首次进入教学 Overlay，已于 2026-10-16 冻结。

Design Manager 二级菜单：
`识别过程 → 07 · 首次拍照教学`

子菜单：
- P01 · 竖屏拍摄示意 — FROZEN
- P02 · 竖拍鱼类拍摄示意 — FROZEN
- 原 P03「横屏拍摄示意」— 历史归档，不属于活动教学
- 资源 — Design Manager 静态资源目录，仅展示两张活动 Frozen 页面与八张活动候选素材

两步均要求手机保持竖屏。每页 Hero 为唯一正确示范；下方固定三个错误示范：鱼头不在画面 / 鱼体过小 / 遮挡过多。P01 使用横向鱼体素材，P02 使用竖直鱼体素材。P01 使用「下一张」，P02 使用「开始拍摄」；开始拍摄只关闭教学并回到 Capture Ready，不自动触发快门。

当前权威为 `design/pages/recognition/first_use_camera_guide/First_Use_Camera_Guide_Spec_V1_2.md`、`PRODUCT_OWNER_DECISION_20261103.md` 与活动 manifest。原 P03 Frozen PNG 保留历史字节，不再展示为活动页面。

## Recognition Full Flow & Model Responsibilities

The Design Manager entry is `识别过程 → 09 · 识别全流程-和模型`. It includes the flowchart, model responsibility boundaries, quality/size decision branches, and the end-to-end acceptance matrix.

- `design/system_v3/00_Product_Master_Flow/subflows/Recognition_Full_Flow_Models_V1.md`
- `design/system_v3/00_Product_Master_Flow/subflows/Recognition_Full_Flow_Models_V1.json`
- `design/system_v3/00_Product_Master_Flow/subflows/Recognition_Full_Flow_Models_V1.svg`

This is a DESIGN_ONLY technical/business flow reference. It does not add a product Processing state or change the current production model default.


## Recognition High-Fidelity Flow｜KF00–KF03

`design/high-fidelity/recognition-flow` 是 KF00 首页、KF01 拍照识鱼、KF01→KF02 五帧按钮形变、KF02 照片理解及 KF03 Orb 动态运行的产品视觉合同入口。

- `design/high-fidelity/recognition-flow/README.md`
- `design/high-fidelity/recognition-flow/KF01_KF02_BUTTON_TO_AI_ORB_5KF_V1.md`
- `design/high-fidelity/recognition-flow/KF03_ORB_RUNNING_CONTRACT_V1.md`
- `design/high-fidelity/recognition-flow/recognition_flow_contract_v1.json`

状态约束：
- KF00 V2.1、KF01 V2.3、KF02 V2.2、T01–T05 V1.0：产品负责人已冻结。
- KF03 ORB_RUNNING V1.0：合同已定义，仍为 READY_FOR_REVIEW_NOT_FROZEN；不得提前标记冻结。
- KF03 直接复用 KF02/T05，不单独生成静态页面图。
- KF01 Camera 成功与 Gallery 选图成功均触发同一 T01–T05 按钮→Orb 形变；取消或失败不触发。
- KF03 的 L1 Core 与 L2 Resident 持续运行；L3 Task Energy 到 KF04 才允许输出。
- 旧 ORB_WAKE 仅作为待审计的历史技术标识，不再代表新的用户可见“苏醒”阶段。

本页面族使用 1080×2400 px / 9:20 专用设计母版。这是 KF00–KF02 页面级例外，不修改本文件前述全局 Core UI 1080×1920 / 9:16 设计基准。Android 生产布局必须响应式适配，不得把整张截图缩放为页面。

原始 KF01、KF02、T01–T05 图片文件及新版 Orb 源资产的 GitHub 路径/SHA 必须逐项注册；未注册前不得声称二进制资产已入库或生产实现已完成。

## Aistudio repository boundary

This checkout is governed independently by `pan277942135/Yujian_App_Aistudio` on `main`. Applicable design authorities in this tree were inherited as static product references from `pan277942135/Yujian_App` at source commit `38e7230dfe6e5409c511bd41386d5f3af3cf0d56`. Any embedded source-repository CI, runtime, APK, acceptance, or task-status record remains historical reference data; it is not Aistudio verification. Aistudio's current status and evidence are owned by the local control plane and must be verified against Aistudio commits.
