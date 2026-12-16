# KF00 V2.1 R2.3 — 冻结设计权威清单

分支：`codex/kf00-v2.1-visual-quality-b-v1`
基线：`6013c6c`（执行时重新核验，见 R00 记录）
本文件只登记权威来源，不生成替代母版，不使用生产截图作为标准。

## 1. 页面母版

| 文件 | 职责 | SHA256 |
| --- | --- | --- |
| `design/high-fidelity/kf00-home-v2.1/design/kf00_layout.json` | 整页布局几何（Header/Stats/Hero/Carousel/CTA/Orb 的基准 box） | `9e4cd0aed487712a…`（全值见 `KF00_R23/frozen_authority_sha256.json`） |
| `design/high-fidelity/kf00-home-v2.1/design/KF00_HOME_V2_1.svg` | 矢量母版，视觉层级最终依据 | 见 `design/high-fidelity/kf00-home-v2.1/SHA256SUMS.txt` |
| `design/high-fidelity/kf00-home-v2.1/design/responsive_rules.json` | 响应式规则（宽度分档、比例） | `3626dd50c96b69eb…` |
| `design/high-fidelity/kf00-home-v2.1/android-handoff/integration_spec.md` | Android 落地合同（间距、层级、材质） | `66e386e307b5373b…` |
| `design/high-fidelity/kf00-home-v2.1/source/source_asset_manifest.json` | 源资产清单 | `972c92748a086987…` |
| `design/high-fidelity/kf00-home-v2.1/previews/KF00_HOME_V2_1_1080x2400.png` | 1080×2400 标准视口预览（仅作参考，不作验收标准） | 见 SHA256SUMS.txt |

标准视口：**360×800dp**（设计基准），宽度 360dp 时内容宽度上限 440dp（≥600dp 窗口时 480dp）。

## 2. 头像合同（B-01）

| 文件 | 职责 | SHA256 |
| --- | --- | --- |
| `design/pages/home/normal_home/07_avatar_states/README.md` | NH07 V1.1 五状态视觉合同 | `a2108226ef0382fb…` |
| `design/pages/home/normal_home/07_avatar_states/assets/avatar_asset_manifest_v1_1.json` | V1.1 Manifest（GUEST/DEFAULT/LOADING/FAILURE=NH07，REAL=真实头像） | `6027675557f1f577…` |
| `app/src/main/res/drawable-nodpi/nh07_default_avatar_3x_192.png` | 生产头像资产（不修改字节） | `b79dc7eaa6da7872…` |

NH07 光学测量（复用既有测量，不重算）：画布 192×192px，alpha>8 有效区域 148×147px，光学比 **0.7708**。

## 3. Orb 光学合同（B-02）

| 文件 | 职责 | SHA256 |
| --- | --- | --- |
| `recognition-ui/src/main/res/drawable-nodpi/ai_orb_camera_activated_v1.webp` | Janus Orb 正式资产 | `f8114d5d6d1b2211…` |
| `KF00_B/orb_optical_geometry.json` | 光学 bbox 测量记录 | `94b29f83278b6c4f…` |

光学测量：画布 384×384px，alpha>8 bbox (31,34,353,352)=322×318px，光学比 **0.838542**。

## 4. 页面资源绑定

| 文件 | 职责 |
| --- | --- |
| `design/pages/home/normal_home/Page_Resource_Binding_V1.json` | 页面 → 资产/Manifest 绑定（含 nh07_v1_1 条目） |
| `design/pages/home/normal_home/assets/asset_manifest.json` | Normal Home 资产索引 |
| `design/pages/home/normal_home/navigation.json` | 首页导航合同（登录 / 个人中心） |

复核方式：`python3 -c` 逐文件 sha256，结果落在 `KF00_R23/frozen_authority_sha256.json`；本轮未修改上述任何资产字节。

## 5. 明确不做

- 不重新生成 NH07 / Orb / Logo 图片。
- 不修改 `nh07_default_avatar_*.png`、`ai_orb_camera_activated_v1.webp` 的字节、尺寸、通道。
- 不以真机或模拟器截图替代冻结母版。
