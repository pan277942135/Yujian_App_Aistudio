# P0 启动合同：MagicTouch 复用断言 + 测试 F 单点内存（模拟器）

时间：2026-12-17 22:29　设备：emulator-5554 API36，`-gpu off -memory 3072` 软件渲染，debug 包
用例：`com.yujian.ai.MagicTouchReuseRuntimeTest`

## MagicTouch 不重建（对应测试 C/D 的分割引擎部分）

```
OK (1 test)  Time: 4.339
MagicTouchReuseRuntime MT_REUSE instancesBefore=1 instancesAfter=1
  generationBefore=1 generationAfter=1 warmUpMs=2352
  sha=38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03
```

Application 已单飞预热到 `WARM_READY` 后，再次 `startPreload()`：原生运行时实例数保持 **1**、generation 保持 **1**，未二次初始化；模型 SHA256 与冷启动轮一致。

## 测试 F：首页常驻内存单点（非完整启动轨迹）

正常启动（非 instrument）后等待 40s，首页与后台预热并存时 `dumpsys meminfo`：

| 指标 | KB |
|---|---:|
| TOTAL PSS | 812,926 |
| TOTAL RSS | 948,144 |
| Native Heap Alloc | 557,632 |
| Dalvik Heap Alloc | 77,708 |
| Graphics | 0（软件渲染，无 GPU 内存记账） |

原始：`meminfo-home-warm.txt`、`gfxinfo-home.txt`。

## 边界（不得外推）

- 这是 **debug + x86 软件渲染 + 3GB 模拟器** 的单点，不是启动峰值、不是首帧序列、不含 GC 统计与 GPU/EGL 内存；`Graphics=0` 不代表真机无 GPU 占用。
- 未覆盖：Orb/WaterLight/Glyph 的实例复用计数（三者当前无公开实例计数/完成回执）、相机与选图 UI、Session/Attempt 身份隔离字段、测试 E 后台与 GL Context 丢失恢复、华为 CMS-AL20 真机。
- 绝对内存不能作为华为低内存机型的 OOM 结论；仅用于发现 Native Heap 量级（约 545MB）需在真机用 release 包与 GPU 记账复测。
