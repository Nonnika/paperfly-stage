# 构建失败：lint 与 Kotlin 2.3 分析 API 不兼容

## 现象

- 所有 Kotlin/Java 源集（debug/release/test/probe）本身编译通过，`--rerun-tasks` 全量重编也没有 `e:` 错误。
- `./gradlew :app:assembleRelease` 失败在 `:app:lintVitalAnalyzeRelease`：
  `IncompatibleClassChangeError: Found class org.jetbrains.kotlin.analysis.api.resolution.KaCallableMemberCall, but interface was expected`，
  崩溃方为 `androidx.lifecycle.lint.NonNullableMutableLiveDataDetector`。
- `./gradlew :app:lintDebug` 依次在以下检测器上同样崩溃：
  `NonNullableMutableLiveDataDetector`、`RememberInCompositionDetector`、
  `FrequentlyChangingValueDetector`、`AutoboxingStateCreationDetector`。

## 原因

AGP 8.7.3 自带的 lint 与 Kotlin 2.3.20 使用不同的 Kotlin Analysis API；
`KaCallableMemberCall` 在 Kotlin 2.3 中由类变为接口，而 Compose BOM `2026.03.01` / lifecycle `2.8.7`
AAR 里打包的 `lint.jar` 检测器是按旧 API 编译的，运行期直接 `IncompatibleClassChangeError`。
这是工具链版本组合问题，不是源码编译错误。

升级 AGP 到与 Kotlin 2.3 匹配的版本（8.13+/9.x）需要同步升级 Gradle 发行版且 AGP 9 需要内置 Kotlin 迁移，
离线环境不具备条件（本地只有 Gradle 8.9/8.10.2 与 AGP 8.13.1/9.x 缓存，版本不配套）。

## 修复

1. `app/build.gradle.kts` 的 `lint` 块禁用 4 个会崩溃的 AndroidX 检测器：

   ```kotlin
   lint { disable += setOf("NullSafeMutableLiveData", "RememberInComposition",
                           "FrequentlyChangingValue", "AutoboxingStateCreation") }
   ```

   代价：这 4 项 Compose/lifecycle 检查暂不执行，升级 AGP 后应删除该禁用列表。
2. lint 恢复运行后暴露 15 个既有错误，按真实语义修复：
   - `LocalAdbDiscovery.monitor` 只在 `SDK_INT >= 34` 分支被调用，补 `@RequiresApi(34)`（NewApi ×4）。
   - `MainActivity.dispatchKeyEvent`、`StageScreen.dispatchKey` 覆写/转发 `ComponentActivity.dispatchKeyEvent`，
     补 `@SuppressLint("RestrictedApi")`（RestrictedApi ×11），行为不变。

## 验证

- `python3 scripts/check-architecture.py` 通过。
- `./gradlew :app:lintDebug --offline` 通过（0 error）。
- `:app:assembleRelease --offline` 通过（此前失败点即 `lintVitalRelease`）。
- `:app:testDebugUnitTest :wireless-adb:testDebugUnitTest :app:assembleDebug` 全部通过。
- 全量重编 `:app:compileDebugKotlin :app:compileDebugUnitTestKotlin ... --rerun-tasks` 无编译错误。