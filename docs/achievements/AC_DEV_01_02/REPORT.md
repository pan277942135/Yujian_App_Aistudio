# AC_DEV_02 · Android 集成台账

- [R014 本地索引与回执](../../../harness/reports/MAIN_CLOSURE_09/R014.md)。冻结资源原包只读。生产开关保持未接入，未接保存、游客迁移、远端写入、手账或导航，不依据图片判定获得。服务端规则、回放及隔离库矩阵见[对端记录](https://github.com/pan277942135/Yujian/blob/e54623dfa25a08ad84043cb4f8207ffecf7e6923/docs/achievements/AC_DEV_01_02/REPORT.md)。
- 签发后复查 CatchRepository 的 savePhoto/saveCatch、findVerifiedByClientRecordId 和 confirmedSpecies，GuestCatchRepository 的 verifiedPhoto/migrateToRemote/reconcile，YujianApp 的 saveOwnerScope、保存回读、归档、SaveDestinationKey。仅在 Debug 用拥有者、档案代次、登录会话、服务代次、客户端记录和鱼获主键全部一致的确认回执重放。未声明能力时不发请求。旧覆盖层不等同删除。生效范围为资源包和可复用组件。
- 适用断言分层。TX3、TX4 使用对端断网 PG15 的脱敏合成输出。服务端 Q01–26、TX1–10 结果只计对端。Android 不执行规则或历史迁移，A02/E05/D01、特殊组合、卡片白名单、领取和撤销保护分列。账户冷恢复、真实跨端授权、断点同步与实体设备待验。调试接入依赖上游已确认身份，不做线上发奖。旧首页、分享、海报和完整动效均未启用。
- [R017 首次实绘](../../../harness/reports/MAIN_CLOSURE_09/R017.md) 42 幅已绘制。E05 中性回退断言失败，T04 小图有采样损失，未签。
- [R018 定向回归](../../../harness/reports/MAIN_CLOSURE_09/R018.md) 90 键两档、42 幅、切号和低内存检查通过。16dp T04 偏差上升，保留人审，普通入口另验。
