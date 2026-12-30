# 第六阶段 · 历史问题复核

按复现、修复、定向复验组织工作。历史失败次数和停测状态不变。以下为 20 项的分流记录，未取得原条件证据的项目继续开放。

## P1 手记

- STORY_CURSOR 在 API 36 原包复现，插入表情后光标预期 3、实际 301。两处编辑框重组时只比较本地文本与父级文本，父级仍是旧值也会重建选区。现在按照片身份和版本记住上次父级值，仅在父级内容变化且与本地不同时接收外部替换，保留本地选区和组字。
- 增量构建 28 秒。ResultStoryLimitTest 5/5，原设备用例 storyInsertAtLimitPreservesTailSelectionAndOverflowNotice 通过，覆盖尾文、提示次数、父级更新时间后的选区与选中替换。
- NOTE_INPUT 历史为 11→6，本轮改前为 11→7，保存前已缺字。两者不能仅凭长度认定同一根因。
- 复验 APK SHA256 为 c6b9a5ae8fab9214e7bbb32a64cc5355a1f037b6fc890c23b3d0fdbbddb6a877。

## 其余 18 项

- P0 CAMERA_FRAME、SHUTTER_TIMEOUT 保留原设备和 API 30 交付条件。FOREIGN_HAND、FOREIGN_LINE、ROUTE 缺原图全帧禁区及完整预标输入，未重启停测。
- P1 AUTH_ENV、UPGRADE_AUTH 缺授权身份和同签升级。BANDS、MODEL_ORIENTATION、POSITIVE_LOW 缺条带断面及预标方向和置信证据。RESIZE、STALL 尚缺窗口恢复和首页长帧证据。
- P2 DETAIL_B、CACHE 有第四阶段旧档重建及第五阶段新档重开证据，不能据此判定历史渲染版本和缓存命中。BRAND_VIS、ONBOARD_VIS、DEMO_CLOCK、PHONE 缺同环境启动、首体验逐帧、时钟和真机证据。

## 普通入口定向复验

同草鱼样本再次实推，返回时间与地点后用相同 ADB 命令一次输入 11 字符。编辑框、鱼境实屏、游客存储、详情均为完整原串，记录 16→17，17 个记录 ID 唯一。鱼境语义树未暴露全部文字，该步由实屏核对。仅覆盖本次快速输入，不代替中文输入法组字验证。
