# P1-06 Mask PNG 与轮廓交接优化

状态：**实现完成（减少往返转换），几何复用按安全边界保守处理，收益待真机测量**

## 1. Mask READY → FishPath READY 的真实路径（基线 `4511b71`）

```
SlimSamSegmenter.segment()
  ├─ selectedMask: ByteArray（ROI 二值 0xFF/0）        ← 可信 Mask 本体
  ├─ 三候选质量门 + LCC + boundary trace（postProcess 内已完成）
  ├─ source.getPixels(ROI) → 按 mask 置 alpha → createBitmap
  ├─ PNG 压缩落盘 → sha256(file)
  └─ FishSubjectResult(bitmapPath, maskSha256, geometry)

RecognizingScreen
  ├─ BitmapFactory.decodeFile(路径)                  ← 第 1 次读文件
  ├─ RecognitionMaskIntegrity.sha256File(路径)       ← 第 2 次读文件
  ├─ recordMaskArtifact(File, bitmap, …)            ← 第 3 次读文件 + 第 2 次 getPixels
  └─ RecognitionMaskContourExtractor.extract(bitmap)
        ├─ 逐行 getPixels（1024 行 = 1024 次 JNI）
        ├─ alpha → 二值化 → 最大连通区域 → boundary trace → Bezier
```

## 2. 本轮改动

**2.1 文件只读一次**

`RecognizingScreen` 改为 `readBytes()` 一次，同一份字节供三处使用：
`decodeByteArray`、`sha256Bytes`、`recordMaskArtifact(preloadedBytes = …)`。

新增 `RecognitionMaskIntegrity.sha256Bytes()`：对已有字节求 SHA-256。
与 `sha256File()` 结果按定义相同（都作用于文件内容），校验语义不变。

`recordMaskArtifact()` 增加可选 `preloadedBytes` / `preloadedAlpha`，
默认 `null` 时与原行为完全一致，向后兼容。

`RecognitionSubjectAttemptRunner`（Result-only 校验路径）同样改为单次读取 + 单次哈希。

**2.2 Alpha 平面只遍历一次**

新增 `RecognitionMaskContourExtractor.extractAlpha(bitmap)`，按 64 行分带 `getPixels`：
1024 行 ROI 从 1024 次 JNI 调用降到 16 次；临时内存受限于 64 行
（ROI 可能等于整张照片，不能一次性 `IntArray(w*h)`，否则 4000×3000 会要 48 MB）。

取值与原实现等价：原 `Color.alpha(pixel)`，现 `(pixel ushr 24)`，同为高位字节。

同一份 alpha 同时供：轮廓提取 + Evidence 的 Alpha 直方图
（`alphaMin` / `alphaMax` / `alphaNonZeroCount` / `alphaAt255Count` 等全部字段保持）。

## 3. 刻意没有做的事

| 任务书方向 | 是否采用 | 原因 |
| --- | --- | --- |
| A. 直接复用 Attempt 内可信 Mask Buffer 做几何 | 未采用 | 会把“下游独立验证 Mask”变成“信任上游自报”，与“不得绕过可信验证”冲突 |
| C. 减少重复二值化 / LCC | 未采用 | LCC 与 boundary trace 是独立校验的一部分，跳过等于接受上游自证 |
| E. PNG 不作为内部几何必经步骤 | 部分采用 | 几何输入改为内存 alpha 平面，但 PNG 仍落盘、仍算 SHA、仍作 Evidence |
| D. 复用 Mask Buffer | 见 A | 同上 |

保留的完整证据链不变：原图 PNG、`original_mask.png`、`alpha_statistics.json`、Mask SHA、
宽高、来源、Alpha 分布、IoU、Area Ratio、连通区域统计、Boundary Trace、闭合状态、
FishPath 几何、Session / Attempt 身份。

生命周期红线遵守：
- `loaded` 仍只在未被 Compose 接管时 `recycle()`（`maskBitmapPublishedToCompose` 判断未改）。
- 传给下游的 alpha 每次新建，不跨 Attempt 共享可变数组。
- `maskBytes` / `alphaPlane` 都是本次 Attempt 局部值，不缓存、不可能被下一张照片复用。
- 质量门阈值未改一个字节。

## 4. 结论

P1-06 = **实现 PASS（往返转换减少）/ 收益幅度 PENDING**。

预期收益形态：省 2 次文件读 + 约 1000 次 JNI 边界 + 1 次整幅像素遍历。
具体毫秒必须用 `MASK_PNG_DECODE` / `MASK_SHA_VERIFY` / `CONTOUR_EXTRACT` 三段事件
在 ARM64 上对比前后得出，本轮不预填数字。