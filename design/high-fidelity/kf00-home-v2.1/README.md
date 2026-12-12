# 渔见 KF00 首页视觉资产 V2.1

本目录交付 KF00 的分层视觉源文件、设计样例、多屏幕预览和 Android 接入规范。标准画布为 1080×2400 px，对应 360×800 dp、3×导出。首页文案和统计数字属于设计样例，不能作为生产业务数据。

## 当前状态

`KF00_ASSET_PIPELINE_PARTIAL_SOURCE_GAP`

公开版本不含可识别人物照片或头像。现有鱼获照片的来源/发布权利未核实；任务说明要求在公开仓库发布前取得明确确认。因此公开预览将主照片标成“鱼获照片素材待确认”。本地完整预览与 ZIP 在 Git 工作区之外单独生成，供本次私下审阅。

水晶 Orb、相机图标和左右侧预览只能从扁平参考截图裁取，均明确标记为 `DERIVED_FROM_FLATTENED_SCREENSHOT`。Orb 内部玻璃和背景是合并后的栅格像素；生产冻结前仍需原始独立 Orb 素材。

## 交付入口

- 冻结背景及 5 种纵横比：`../../visual-system/backgrounds/`
- 设计 Token：`../../visual-system/tokens/yujian_design_tokens_v1.json`
- 可编辑 SVG：`design/KF00_HOME_V2_1.svg`
- 布局、响应式规则、样例数据：`design/`
- 多尺寸安全预览：`previews/responsive/`
- Compose 生产交接：`android-handoff/`
- 素材审计和缺口：`reports/` 与 `source/source_asset_manifest.json`
- 合成与校验：`tools/render_kf00.py`、`tools/verify_assets.py`

## 复现

```bash
python -m pip install -r design/high-fidelity/kf00-home-v2.1/tools/requirements.txt
python design/high-fidelity/kf00-home-v2.1/tools/render_kf00.py --generate-backgrounds --all-responsive
python design/high-fidelity/kf00-home-v2.1/tools/verify_assets.py
```

渲染脚本默认生成公开安全预览。只有明确提供 `--private-catch-photo` 或 `--private-avatar` 路径时，才会使用本地个人素材；脚本不会复制这些输入文件。

## 边界

这组输出是静态设计合成，不是 Android 运行截图，也不是华为真机验收。未修改识鱼、数据库、后端、生产 UI 或 APK。视觉源缺口解决并确认 KF00 画面后，才适合进入生产页面实现。
