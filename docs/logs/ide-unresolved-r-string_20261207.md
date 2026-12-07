# IDE 报 `Unresolved reference 'string'`（R 类解析失败）

## 现象

- `HomeScreenContent.kt` 中 `stringResource(R.string.home_loading)` 报 `Unresolved reference 'string'`。
- `analyze_file` 同时检查 `HomeHeader.kt`、`ShizukuPresentation.kt` 等文件，均报同类错误（`R.string` / `R.drawable` 全部无法解析）。

## 原因

- 代码与资源均正常：`app/build/intermediates/compile_and_runtime_not_namespaced_r_class_jar/debug/R.jar` 中 `cn/paperfly/workbench/R$string.class` 已包含 `home_loading`，`R.txt` 中符号存在。
- `:app:compileDebugKotlin` 实际编译可产生 `HomeScreenContentKt.class`。
- 结论：Android Studio 的 Gradle 模型/R 类索引过期，属于 IDE 侧问题，不是源码问题。

## 修复

- 执行 Gradle Sync（`studio_gradle_sync`）刷新 IDE 模型；所有文件的 `R.string` 错误消失。
- 同步后本文件仍残留 `BoxWithConstraints scope is not used`（位于 `val availableWidth = maxWidth`）：最小复现证明这是 Compose IDE 插件的误报（隐式接收者未被识别），改为显式接收者 `this.maxWidth` 即可消除，语义不变。

## 验证

- `analyze_file HomeScreenContent.kt`：无错误/警告输出。
- `:app:compileDebugKotlin`：Build finished successfully，`HomeScreenContentKt.class` 时间戳更新为编辑之后。
