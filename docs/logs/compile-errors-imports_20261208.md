# Kotlin 编译失败：重构后包声明与 import 缺失

## 现象

`./gradlew :app:compileDebugKotlin` 报 1313 个错误，集中在 48 个文件：`Unresolved reference 'dp'/'Modifier'/'FlatTheme'/'getValue'`、
`No parameter with name 'title' found`、`Unresolved reference 'viewmodel'/'data'/'domain'`。
单测源集另有 236 个 `assertEquals/Test` 未解析。

`AdbProtocol.java` 本身无错误，只有 `A_SYNC` 缺 `@Deprecated`、`MAX_PAYLOAD` 未使用等警告。

## 原因

上一次 UI 重构把文件移入新目录（`home/data`、`home/domain`、`home/viewmodel`、`activation/ui`、`activation/viewmodel`、
`update/ui`、`update/viewmodel`、`stage`），但：

1. 多数被移动文件仍保留旧包声明（如 `home/data/AppCatalog.kt` 仍是 `package cn.paperfly.workbench.home`），
   而调用方已按新包名 import。
2. 重构顺带删除的 import 中有仍被新代码使用的项：`androidx.compose.runtime.getValue/setValue`、
   `animateDpAsState`、`CircleShape`、`FontWeight`、`FlatTheme`、`ExpressiveMotion`、
   `com.kyant.backdrop.*`（`rememberCanvasBackdrop`/`drawBackdrop`/`vibrancy`/`blur`/`lens`/`Highlight`/`Shadow`）、
   `android.os.Build`、`onWindowChromeRelease`、`pickApp` 等。
3. `FlatComponents.renderDrawableToBitmap` 用了 Compose 内部类 `AndroidCanvas`（`internal`）。

## 修复

- 包声明对齐目录：`home/data/*` → `home.data`、`home/domain/*` → `home.domain`、
  `stage/WorkspaceBackground.kt`/`WorkspaceShortcuts.kt` → `stage`、
  `activation/viewmodel/ActivationViewModel.kt` → `activation.viewmodel`、
  `update/viewmodel/SoftwareUpdateViewModel.kt` → `update.viewmodel`；同步 5 处旧 `home.<Type>` 引用。
- 逐文件补回缺失 import；跨包引用改为 `home.data`/`home.domain`/`activation.ui`/`update.ui`。
- `renderDrawableToBitmap` 改用公开 API：`Canvas(out.asImageBitmap()).nativeCanvas`。
- 单测补回 `org.junit.Assert.*`/`org.junit.Test` 与 `home.domain`、`model.SplitWeights` 引用。

## 验证

- `python3 scripts/check-architecture.py` 通过。
- `:app:testDebugUnitTest`（`--rerun-tasks`）通过。
- `:wireless-adb:testDebugUnitTest`、`:app:assembleDebug` 通过，产出 `app/build/outputs/apk/debug/app-debug.apk`。
- `:app:assembleRelease -x lintVitalAnalyzeRelease -x lintVitalRelease` 通过；直接 `assembleRelease` 仍因既有的
  `NonNullableMutableLiveDataDetector`/`KaCallableMemberCall` lint 崩溃失败（与本次改动无关，见
  `adb-activation-drops_20261207.md`）。