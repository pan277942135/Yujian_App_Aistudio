# KF00 源素材状态与待办

状态：KF00 静态设计资产与交接合同收敛；真实用户媒体仍由用户在运行时提供。

## 已确认且可复用

1. NH07 母图和 Android 192px 导出均已存在且字节冻结。NH07 是 KF00 唯一登录默认头像权威。
2. REAL / DEFAULT / LOADING / FAILURE / GUEST 五种头像状态在源清单、布局 JSON 和 Android 交接中一致。
3. Orb 已有 HomeCameraButton、AIOrbCore、CaptureButtonRasterAssets 与 Primary Capture Button V1.1；KF00 不缺 Orb 生产实现。
4. 公共冻结背景与设计 Token 均有独立来源；本次只校验并引用，不重写。
5. 主鱼获照片由用户上传，生产字段为 FishRecord.photoUri；左右侧卡读相邻 FishRecord 的真实照片。
6. 未提供授权审阅照时，主卡和侧卡静态预览均使用明确占位。仓库中的历史样例不作为 KF00 正式照片。

## 本次已处理的旧链路

- KF00 旧默认头像副本已退役并删除，活动清单与引用链路改为 NH07。
- Python 渲染器与 SVG 模板统一读取 NH07 母图。
- 独立素材生成脚本限制在 KF00 清单范围，不写公共背景、全局 Token 或未经授权的照片。
- 背景生成命令改为只校验冻结背景版本，不覆盖公共冻结资源。
- 主预览及八种响应式预览由同一渲染器和 NH07 母图生成。
- 防回归验证覆盖头像、旧引用、照片/Orb 合同、SVG 路径、预览尺寸和完整 SHA256SUMS。

## 仍属运行时输入或后续 Android 工作

- 真实鱼获照片及左右相邻记录由用户实际上传与保存；没有用户照片时占位属于预期状态。
- Android 生产页面绑定、动态 FishRecord 读取、APK 和华为真机验收需要后续 Android 工作单独实施与验收。
- 这两项不属于 KF00 静态设计源资产缺失，也未在本轮虚报为 PASS。
