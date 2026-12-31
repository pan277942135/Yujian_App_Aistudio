# 渔见 AI · AC_DEV_02｜Android 珐琅徽章接入、缓存与版本管理

## 0 · 立即执行

2026-12-31｜两仓并行。接到本文件启动指令后，直接在当前仓实现下面的专属范围，完成自测、定位、修复、回归、推送和回报。另一仓由另一实例负责，使用同一版本 AC-V1.0-R2.2 夹具独立开工。不得等待另一仓出包才开始。未完成真实联调须单列，不用夹具结果替代。

- 本次唯一可写数据环境为新建、可销毁的隔离 PostgreSQL 15 或应用隔离测试目录。只用合成账号、脱敏夹具与本机假媒体，禁读写生产库、共享库、GCS、真实对象存储和生产接口，不部署、不发版、不跑生产迁移、不触发含云写入步骤的工作流。不加载生产 .env、服务账号、签名密钥、ADC 或线上备份。测试进程断外网，回环连接白名单。核实当前目标及隔离性后再执行写命令。发现错误环境立即停止该路径，继续离线任务。
- 初核基线为 Android [8a1a26e9](https://github.com/pan277942135/Yujian_App_Aistudio/commit/8a1a26e96ae0019969b74bff2fdde4fb1c57c573) 与后端 [26f47747](https://github.com/pan277942135/Yujian/commit/26f47747d00a7e4c7ee1a414fe1f9ff640a4e507)。交付前已在 Android `d9398135baf646daf29cb242bc84a17a4a76363c` 与后端 `3f7819823b80ec399a51e4b26b864f7e4f20f1e5` 重核本文涉及的保存、游客、接口、模型、构建入口和两份 DDL，内容与初核一致。启动时读取当前仓 AGENTS 及本地约束，检查 remotes、status、HEAD、fetch origin main，干净主线只做快进。记录实际 SHA 与本基线的入口、模型、迁移、构建及 CI 差异，保留用户及并行改动。动态 Main 优先，禁止回退到参考 SHA、强推、重写历史、建业务分支、清空现场或接管其他专项。
- 合同与开发素材放在 docs 下。禁止让构建器或迁移器递归扫描整个目录。下列命令在仓库根目录同一 Bash 会话运行，使用 Python 3.10+，不带 -O。临时目录只归本次任务持有。不得提交解包副本或将原图写入日志。

```bash
set -eu
P=docs/achievements/AC_DEV_01_02
W=$(mktemp -d)
K="$W/kit"
echo "d95634a8736b7c73bc8a781760f6b5fc3d7a2f09d02cbd1280d99d5b6ddb0545  $P/AC_V1.zip" | sha256sum -c -
python3 -m zipfile -e "$P/AC_V1.zip" "$K"
python3 "$K/check.py"
python3 "$K/routes.py"
```

## 1 · 共同口径与交付接口

1. 逐页读包内 reference/Catalog.md、reference/Engine.md。前者给产品定义和 Q01–26，后者给数据模型、八类操作、证据、46 项身份及回滚。旧审阅措辞按本合同收口。spec/contract.json 是机器可读准入清单，覆盖编号、身份、证据、时间、门槛、20 个稳定鱼种键及主题。spec/badge_asset_manifest.json 是唯一正式美术映射，map90.csv 用于逐文件核对。entry.json、rules46.csv、motion.json、sequence.csv、edge90.json 为演出与连贯性参考。示例成员序号、画面文字和素材名不能用作判定依据。
2. 61 个编号只启用 46 个，A/B/T/C/D/E 各 7/8/10/8/6/7。4 随页、6 暂缓、5 预研全部排除。95 历史资源键扣掉 B09、T10–T13 得 90。31 个可佩戴编号，50 个收藏位，69 款可佩戴图案，25 个自动卡片候选编号。A02 每种一位，E05 一位二十种有效外观，中性图只兜底。B03+B04 为组合呈现，单独键无佩戴和独立上卡资格，仅在两个真实候选同中时合并。D01 五档都是印记。D05、E03 仅手账。三件成长作品 A05/A06/A08 留首版和现版。全部有效时刻进手账，日历仍覆盖普通鱼获。代表章只允许本人主动设置，失效清空，恢复不代选。
3. 以 fixtures/wire.json 为增量字段示例，保留已有字段与鉴权。版本采用 AC-V1.0-R2.2。服务端提供 code、scope、event_id、catch_id、group_id、slot、variant、asset_key、state、revision、work 及服务端选出的 primary/card。允许 slot、variant、work、card、primary 缺省。客户端按版本与白名单核验，不能从图片反推授权。老端忽略扩展，老服务未声明能力时客户端不发新字段。异常版本只跳过未知展示，保留鱼获与当前一致快照。
4. 先算全部事实与复合条件，再选演出和鱼获卡。优先级 E08 → T01/T08/T05/T04/T02/T06/T07 → A08/A06/A05 → E07/E05/E06 → B03+B04 → B03/B04 → A02 → 其他按级别与编号。主项至多一项、摘要至多两项，L0 不抢主位。卡片另筛同条有效且未限频候选，头像左侧代表章独立。routes.py 只验证已筛选示例，不承担规则判定。分享、海报、全套页面、正式动效开发及 iOS 均不在本轮。
5. 两仓均需覆盖 fixtures/acceptance.json 与 traces.json 中本仓负责的断言。先跑固定夹具，再接本机隔离响应。关键组 TX3 第五种翘嘴鲌取 T04，同时保留 A02/A05。TX4 草鱼首次同时完成 T01 与 T08 取 E08。交换契约用脱敏 JSON 及版本散列，无服务时记录联调待验，不改公开 API 来讨好测试。

## 2 · AC_DEV_02 Android 独占范围

仓库 pan277942135/Yujian_App_Aistudio。交付 R2.2 全量本机资源、索引解析、缓存、版本切换、故障回退、可复用原生渲染组件、离线对照和自动测试。对端 [AC_DEV_01](https://github.com/pan277942135/Yujian/tree/main/docs/achievements/AC_DEV_01_02) 独立实现服务端规则与同步。本轮 Android 用本地已确认回执或 mock 接口输入，预留数据适配层，不实现第二套账号判定器，不改生产保存协议，不启用线上成就入口。

### 2.1 先检查工作区，再验证原件

- 先读 AGENTS.md、CONTROL_PLANE_REGISTRY.yaml 及其指定的 PROJECT_MASTER_STATE.yaml、WORK_EXECUTION_STATE.json 等权威文件。执行 python scripts/validate_control_plane_admission.py，核对当前授权、精确来源与可修改范围，遵守仓库 checkpoint 流程。交付前 WORK_EXECUTION_STATE.json 顶层状态为 BLOCKED，保留 HOME_REALM_R3 等专项未通过项，不能覆盖其状态、替它报通过或重置其他任务。若准入只允许旧范围，先完成离线核验、测试夹具和差异报告，写明真实阻塞，不借旧任务编号改产品。按 harness/FAST_DEVELOPMENT.md 和 tools/visual_dev/README.md 复用在运行的模拟器与实绘工具。
- 从项目根沿用前面 P、W、K。以下命令离线合并 17 个 512 分片，校验各段、整体 ZIP、180 个文件散列、CRC 和 RGBA 尺寸后再写到全新目录。失败时禁止发布半包。打开输出的 review.html 可在 16/24/32/96 下查看同一图并点开 512。此对照页只提供原图基准。

```bash
python3 "$K/check.py" "$P" "$W/art"
python3 "$K/gallery.py" "$W/art"
echo "$W/art/review.html"
```

### 2.2 接入与缓存

1. 先核对 settings.gradle.kts、app/build.gradle.kts 的现有资产目录、v101Root、noCompress、生成任务及 APK 体积。将纯数据模型、解析器、查表与版本逻辑放入现有合适模块，Android 解码、缓存和 UI 放 app。建议 BadgeCatalog、BadgeResolver、BadgeStore、BadgeImage 作为职责分界，优先复用等价对象。业务代码不读取 docs 路径。构建阶段通过声明输入输出的增量任务从本仓已校验包生成专属 assets/achievements/r22，缓存无变更构建，禁止将整个 docs 或 ZIP 带入 APK，禁止同名覆盖、重复提交解包图片。构建不依赖开发机绝对路径、网络或私有盘。
2. 96 作为本地基础图，512 作为本地高精图供 debug 和离线验收。默认发布构建按当前未开放策略隔离高精包，不允许因缺 512 触网。报告 debug/release 实际体积增量和可用档位，给出后续选装清单，不上传 GCS。版本索引包含 art_version、asset_key、purpose、slot_key、variant_key、species_key、wear_allowed、card_allowed、fallback_only、文件与 SHA-256。固定支持 R2.2，未来版本仅从已信任本地来源导入。分版本校验、临时目录、成功后原子切换，保留上一完整版本。哈希错、路径穿越、重复键、未知版本、空间不足、断写均回退。版本换图不能变更事件、解锁或佩戴状态。
3. 对外只接受稳定键与已校验上下文，标准 species_key 以 spec/contract.json 为准，逐种核对 Main 字典，显式别名表，缺失列出差异。禁止按数组索引、中文模糊匹配、识别置信度或示例序号猜鱼种。输入至少含 version、code、slot/variant、asset_key、用途、目标物理像素、领取状态与已解锁外观。输出明确成功、同键降级、不可用与原因。D01 严格映射 10/50/100/500/1000。A02 不串种，E05 只有已证双破才解锁相应外观，中性回退不可佩戴或独立上卡。组合图只有服务端同条 B03 和 B04 双命中时使用。失败先同键另一档，再合法兜底，最后保留文本与布局或不显示卡片章，禁止借图。
4. 以目标 px 选档，小图优先 96，大图按需采样 512。透明等比适配，预乘 alpha，避免边缘、底座裁切及二次金边。解码和校验在后台，相同请求合并，受限并发。缓存键包含美术版本、资源键、尺寸桶及内容散列，按实际字节 LRU，低内存回收。账号解锁、组、佩戴和游标缓存按 owner、epoch、会话代次隔离，公用静态图片只读共享。列表键稳定，取消过期加载，避免快速翻动串图、切号回写、每帧解码或一次载入 90 张大图。资源热更新不得引发重复获得。不得让高精加载阻塞首屏或保存。

### 2.3 当前生产链路的保护边界

- 在 application-core/src/main/java/com/yujian/ai/catches/ 核对 CatchRepository.kt 的 savePhoto、saveCatch、findVerifiedByClientRecordId 与 confirmedSpecies。clientRecordId 是提交与回读关联键。成功后仍须核验归属、稳定 ID 与会话。GuestCatchRepository.kt 继续用 verifiedPhoto、migrateToRemote、reconcile，游客来源 ID 不能替换成草稿 ID。CatchLocalOverlayStore.kt 的 saveEdit 只代表本机覆盖，removeMedia 不能推导整条鱼获删除。
- 逐点定位 app/src/main/java/com/yujian/ai/YujianApp.kt。基线约 3199–3263 为 saveOwnerScope、保存与成功 ID，随后 RealmMaster 归档、effectiveRecord 和统计，约 3423–3512 为保存完成、SaveDestinationKey 与首页锚点。按符号复核动态行号。仅在 debug 适配器重放相同状态。严禁依赖日志字串、识别结束、上传成功、统计超时或卡片出现发奖。关闭开关或无能力时不增网络调用、保存等待或跳转。保护原有鱼境、识鱼、游客、定位、详情、手账和相册链路。
- 唯一首页目标为[新版首页水境 R3](https://yujian-prototype-lab.pan277942135.chatgpt.site/#/review/homewater/R3?run=play)。以 spec/entry.json 的锚点与跳转约束做 debug 预览，不替换首页、不引入底部 Tab。鱼获卡在同条鱼名后最多一枚，个人代表章在头像左侧由用户主动设置。仅 sameCatch、visible、valid、eligible、laidOut 同时满足才交接，否则淡出。为后续演出保留 850+210 ms 及减弱动效 200+160 ms 参数，不提前改现有动效。避免把旧首页截图、用户原照或 Demo 直接打进工程。
- 验收覆盖六系、全部 20 个 A02、20 个 E05、5 档 D01、组合图、缺图、错图、损坏包、低内存、版本回滚、切号、快速滚动与重复入场。逐项对比资源键、收藏位、卡片和佩戴资格。9 组选主夹具逐项比对，TX3/TX4 加载每个原件。16/20/24/32/48 dp 与大图 160/240 dp 按实际密度实绘并对照。重点审鳡鱼、红眼鳟、白条、翘嘴鲌、T04 和底座边缘。保留透明边界与高光，不能拿低清放大冒充 512。
- 跑实际模块相关单测、debug 构建、lint 及可用设备的 instrumentation。先采无章基线，再同场景实绘，核对屏幕变化与操控回执，定位首个差异、热调、回写源码、常规入口回归。报告设备与密度、冷暖加载 P50/P95、峰值内存、缓存命中/淘汰、掉帧、I/O、包体、外部请求数和失败键。无 AVD 时保留构建和离线证据并标视觉 BLOCKED，禁止把网页对照算成真机通过。保护并行任务正在使用的模拟器与证据。

## 收口和提交

- 工作方式为快速开发、实时对比、精准修复。每个里程碑运行最小相关检查并保留差异。完成后做一轮完整自测，只修本任务的确定性根因，再做一轮定向回归。基础设施受阻时继续可跑部分。不得删除断言、篡改基线、用截图覆盖实绘、压制错误或修改无关功能。
- 提交最小必要源码、可复现实验和脱敏报告到本仓。报告路径为本目录下 REPORT.md，含实际基线、职责与文件、运行指令、环境、前后对照、逐用例 PASS/FAIL/BLOCKED/NOT_RUN、未达原因、回滚开关、隔离证据及后续联调缺口。大体积运行证据另存受控位置，公开仓不得出现真实鱼获、定位、用户身份、凭证、数据库转储。保留合同、资源原件和已通过成果。
- 提交前刷新 origin/main，若有并发变化仅整合本任务差异并重跑受影响项。只暂存本任务路径。检查 git diff --cached 和仓库约束。通过与未通过情况都如实提交，未达标功能保持禁用，禁止推送破坏默认链路或违反仓库准入的改动。直推 git push origin HEAD:main，不走 PR、不强推。校验远端包含提交，按该 SHA 查询 GitHub Actions，报告链接、排队/运行/完成或未触发原因。CI 后台运行，不重复建空提交或取消其他任务。不得宣称未执行的测试通过。
