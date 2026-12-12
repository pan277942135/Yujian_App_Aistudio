# KF00 合成与视觉保真报告（资产权威修订 V2）

- 背景权威：复用冻结公共母图；没有重绘、调色、裁切替换或覆盖既有比例版本。
- 页面排版：保留 KF00 原有统计、最近鱼获卡片、按钮和安全区设计，中文由真实 Noto CJK 字体渲染。
- 默认头像：Python 预览与 SVG 默认头像均直接引用 NH07 母图。保留透明通道、比例、内置圆形蒙版和白色细边；没有二次白边。
- 头像状态：REAL、DEFAULT、LOADING、FAILURE、GUEST 在资源合同与 Android 交接中分别定义；Guest 不会回退到 NH07。
- 鱼获图片：主卡绑定用户原图 FishRecord.photoUri；左右侧卡绑定相邻 FishRecord。没有授权照片时，PNG 和 SVG 使用明确占位。
- Orb：继续使用截图派生图作为静态参考外观；生产映射指向现有 HomeCameraButton / AIOrbCore / CaptureButtonRasterAssets。没有新增第二套 Orb。
- 生成一致性：SVG 模板和提交的 SVG 通过逐字节一致性验证；八张响应式 PNG 和主 PNG 通过像素级重新渲染一致性验证。
- 页面预览是静态设计合成，不是 Android 运行截图；没有声称业务数据接入、APK 或真机 PASS。
