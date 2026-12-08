# StandaloneServer.kt 编译错误与 IDE 警告

## 现象

`analyze_file StandaloneServer.kt` 报：

- Error：`initial.applicationInfo` 声明为 `ApplicationInfo`，但 SDK stub 标注为可空，类型不匹配。
- Error：`pkg.applicationInfo.uid` 在可空接收者上直接访问。
- Warning：`Looper.prepareMainLooper()` 已过时。
- Warning：`catch (removed: ...)` / `catch (stopped: ...)` 参数未使用。
- Warning：`System.out.println` 应改用 Kotlin `println`。
- Warning：多处 `***`/`System.exit` 及布尔/比较表达式缺少“clarifying parentheses”等 IDE 风格检查。

## 修复

- `checkNotNull(initial.applicationInfo)` 与循环内 `checkNotNull(pkg.applicationInfo)` 收窄为空值，后续统一使用局部 `appInfo`。
- 保留 `Looper.prepareMainLooper()` 语义（standalone `app_process` 需要主 Looper），用 `@Suppress("DEPRECATION")` 标注 `main`。
- 未使用异常参数改为 `catch (_: ...)`；`System.out.println` 改为 `println`。
- `System.exit(...)` 全部替换为 `kotlin.system.exitProcess(...)`；`exitProcess` 返回 `Nothing`，删除其后不可达的 `return`。
- 反射取值 `getField("provider").get(holder)` 改为下标语法 `getField("provider")[holder]`。
- 按 Kotlin 检查器要求补充布尔/比较表达式括号，`PrivilegedServiceContext.create(true)` 改为具名参数 `initializeActivityThread = true`，单行 `if` 改为 `request?.let { ... }`。

## 验证

- `analyze_file StandaloneServer.kt`：无错误/警告输出。
- `./gradlew :app:compileDebugKotlin --offline`：`BUILD SUCCESSFUL`；`StandaloneServer.class` 时间戳晚于源文件编辑时间。

## 备注

修复期间 IDE 缓冲区与磁盘短暂不同步（外部 sed 修改导致 `edit` 报“did not change on disk”），后续改用 IDE 文件工具写入，未再出现冲突。
