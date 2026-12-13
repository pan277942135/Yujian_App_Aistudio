# P1 性能实验数据身份：ORT 版本自动绑定

状态：**实现完成，运行时读数待设备确认**

## 1. 要解决的真实问题

改动前，`SlimSamSegmenter.ORT_VERSION` 是一个手写常量：

```kotlin
const val ORT_VERSION = "1.29.0"
```

它被三处使用：运行时身份 `RecognitionRuntimeModelIdentity.runtimeVersion`、
`SLIMSAM_NATIVE_LIFECYCLE` 日志行、以及 `SlimSamRuntimeEvent.ortVersion`。
而 APK 里真正打包哪个 ORT，是由 Gradle 属性决定的：

```kotlin
implementation("com.microsoft.onnxruntime:onnxruntime-android:$ortVersion")
```

两者之间没有任何强制关联。后果很具体：用 `-PyujianOrtVersion=1.31.1` 构建候选 APK 时，
只要忘了改那一行 Kotlin，**日志、Receipt、Evidence 会一致地声称 1.29.0**，而实际跑的是 1.31.1。
这种"标签整体漂移"在 A/B 里最危险——它不是数据缺失，是数据说谎。

## 2. 一手确认：`OrtEnvironment` 确实暴露版本

不凭印象写代码。从实际依赖的 AAR 里取 `classes.jar` 反编译确认：

```
javap -classpath classes.jar ai.onnxruntime.OrtEnvironment
  public java.lang.String getVersion();
```

AAR 来源与依赖声明完全一致：
`~/.gradle/caches/.../com.microsoft.onnxruntime/onnxruntime-android/1.29.0/onnxruntime-android-1.29.0.aar`。

## 3. 实现

**声明侧（构建期）**

`application-core/build.gradle.kts` 抽出单一变量，同时供依赖与 BuildConfig 使用：

```kotlin
val ortVersion = providers.gradleProperty("yujianOrtVersion").getOrElse("1.29.0")
buildConfigField("String", "ORT_VERSION_DECLARED", quotedBuildConfig(ortVersion))
implementation("com.microsoft.onnxruntime:onnxruntime-android:$ortVersion")
```

**实际侧（运行期）**

`SlimSamSegmenter.initializeOrtEnvironment()` 之后读取已加载的 native 库：

```kotlin
val resolved = runCatching { environment?.version }.getOrNull()
ortRuntimeVersion = resolved          // 实例级，进 runtime identity 与事件
observedRuntimeVersion = resolved     // companion 级，供 Evidence 装配
```

`ORT_VERSION` 不再是常量，改为只读 getter，语义明确为"本 APK 声明构建的版本"：

```kotlin
val ORT_VERSION: String get() = BuildConfig.ORT_VERSION_DECLARED
```

`SlimSamRuntimeEvent.ortVersion` 的默认值同步改为 `observedRuntimeVersion`，
避免未显式指定的事件回落到声明值。

**不一致时**

```
Log.e TAG "ORT_VERSION_IDENTITY_MISMATCH declared=1.29.0 runtime=1.31.1 apkVersion=... source=..."
```

不自动纠正任何一侧。声明值和实际值各自保留，冲突本身就是证据。

## 4. 三个载体如何自动绑定

| 载体 | 字段 | 来源 |
| --- | --- | --- |
| 日志 | `ortVersion=$ortRuntimeVersion`（`SLIMSAM_NATIVE_LIFECYCLE`、`SlimSamTiming` 事件） | native |
| APK | `libonnxruntime.so` 实际打包内容 + `BuildConfig.SOURCE_REVISION` / `VERSION_NAME` | 构建 |
| Evidence | `build_info.json` 与 manifest 内的 `ortRuntimeVersion` / `ortDeclaredVersion` / `ortVersionIdentity` | 两者对比 |

`ortVersionIdentity` 三态，刻意不合并成布尔值：

- `MATCH`：实际与声明一致
- `MISMATCH`：不一致，此 APK 的 A/B 数据必须按 runtime 值归档
- `UNRESOLVED`：导出时 ORT 尚未初始化，这台设备上没有任何推理发生

`UNRESOLVED` 单独存在的理由：把"没跑过"和"跑的不是声称的版本"混成一个 false，
会让一份空证据看起来像一次失败实验。

## 5. 验证状态

| 项 | 状态 |
| --- | --- |
| `getVersion()` API 存在 | PASS（javap 反编译 AAR 确认） |
| 编译通过 | PASS（`:application-core:compileDebugKotlin`、`:app:assembleDebug`） |
| 单测无回归 | PASS（299 项，仅剩既存的 Windows 无 `sh` 平台性失败） |
| 声明侧随构建参数变化 | PASS（见下方实测） |
| 运行时返回值非空 | **PENDING**（无设备，未观察过真机返回串） |

声明侧的实测证据（`-PyujianOrtVersion` 直接改到 BuildConfig，无需手改 Kotlin）：

```
gradlew :application-core:generateDebugBuildConfig -PyujianOrtVersion=1.31.1
→ ORT_VERSION_DECLARED = "1.31.1"     BUILD SUCCESSFUL in 3s

gradlew :application-core:generateDebugBuildConfig
→ ORT_VERSION_DECLARED = "1.29.0"     （恢复默认后确认，未污染后续构建）
```

本轮本地 APK：`app-debug.apk`，202,719,597 B，
SHA256 `0818257F2813936EC8D3866F6F64884309B8577D70E16DC708533BF8EA2B863D`。

**该 APK 的 `SOURCE_REVISION` 是 `LOCAL_UNVERIFIED`**，因为它是本机构建而非 CI 构建。
按项目规则它只能用于本地排查，不能作为 exact-head 证据；P0 必须使用 GitHub Actions
在同一次提交上产出的制品，否则 `build_info.json` 里的 `sourceSha` 无法与 Main 对应。

如果真机上 `getVersion()` 返回空或抛异常，代码记录 `UNRESOLVED` 并继续，
不会退回到声明值伪装成功——这是设计上刻意选择的失败方向。

## 6. P2 执行时的核对方式

每份 A/B 数据归档前，用 Evidence 里的三个字段对照 APK 内容，而不是相信构建命令：

1. 读 `build_info.json` 的 `ortRuntimeVersion` 与 `ortVersionIdentity`
2. 要求 `ortVersionIdentity == MATCH`；若为 `MISMATCH`，该组数据以 `ortRuntimeVersion` 归档并注明构建参数错误
3. `UNRESOLVED` 直接判该组无效（说明该次运行没走到 SlimSAM）
4. 三组数据必须各自附带不同的 APK SHA256，同一 APK 不能同时充当两个 ORT 版本