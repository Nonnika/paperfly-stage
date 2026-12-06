# 纸飞工作台 · PaperFly Stage (Kotlin Fork)

> **说明：本仓库是 [businiaoyo/paperfly-stage](https://github.com/businiaoyo/paperfly-stage)（原 Java 实现）的 Kotlin 版本 Fork（当前仓库：`Nonnika/paperfly-stage`）。**
>
> 本 Fork 已将项目自有的全部源码、构建校验代码、单元测试及探针应用迁移为 **Kotlin**，并在保持原有功能与架构边界的前提下进行了部分布局与渲染路径优化。

在 Android 平板上，看视频时可以把时钟留在侧栏，也可以把两个应用并排拉到眼前。轻点侧卡，它就来到主区；原来的主应用退到侧栏，随时可以切回来。

[Kotlin Fork 说明](#kotlin-fork-说明) · [功能概览](#功能概览) · [多任务布局](#多任务布局) · [首次激活](#首次激活) · [从源码构建](#从源码构建) · [源码导航](#源码导航) · **[原版下载 (Upstream Releases)](https://github.com/businiaoyo/paperfly-stage/releases/latest)**

![默认工作台，左侧为实时应用卡，右侧是哔哩哔哩 HD，底部显示 Dock](docs/screens/default.webp)

*小米平板 7S Pro，V1.0.0。进入工作台时，左边是等待切换的应用，右边是主应用，底部 Dock 用来切换和添加应用。*

## Kotlin Fork 说明

本仓库基于上游 [businiaoyo/paperfly-stage](https://github.com/businiaoyo/paperfly-stage)（V1.1.2 / `069ec1e`）进行 Kotlin 化重构与维护，主要差异如下：

- **自有代码全量 Kotlin 化（共 258 个 `.kt` 文件，0 个自有 `.java` 源码）**：
  - `app/src/main`：169 个 `.kt` 文件（主应用源码 100% Kotlin 化）
  - `app/src/debug` 与 `app/src/release`：各 8 个 `.kt` 文件（调试与发布校验代码全部迁移）
  - `app/src/test`：72 个 `.kt` 文件（全部 JVM 单元测试迁移）
  - `validation/probe`：1 个 `.kt` 文件及 Gradle Kotlin 配置
- **第三方模块保留 Java**：`third_party/libadb-android-bc`（`:wireless-adb`，32 个 `.java` 文件）保留原 Java 实现，便于与上游协议库保持同步。
- **工具链与架构脚本**：
  - 使用 Kotlin `2.0.21`（`org.jetbrains.kotlin.android`）、AGP `8.2.2`、`compileSdk 34` / `minSdk 30`、`jvmTarget = 17`
  - 更新 [scripts/check-architecture.py](scripts/check-architecture.py)，支持对 `.kt` 源码执行分层依赖与关键约束检查
- **布局与渲染优化**：在完成 Kotlin 迁移后，优化了 `StageActivity`、`StageLayout`、`StageCardPose`、`ParallelDividers`、`StageBackGesture` 等路径，减少冗余重绘与对象分配。
- **获取方式说明**：本 Fork 主要面向 Kotlin 源码学习、维护与自行构建；如需直接安装原版签名 APK，可前往上游 [businiaoyo/paperfly-stage/releases](https://github.com/businiaoyo/paperfly-stage/releases)。

## 功能概览

### 侧栏与 Dock

默认侧栏方便看预览。横屏写作或看视频时，可以把侧栏收紧；只想保留切换入口时，可以切到仅图标。

| 紧凑侧栏 | 仅图标侧栏 |
| --- | --- |
| [![紧凑侧栏](docs/screens/compact.webp)](docs/screens/compact.webp) | [![仅图标侧栏](docs/screens/icons.webp)](docs/screens/icons.webp) |

Dock 可以单独隐藏。想减少侧栏应用的活动时，也可以关闭「侧栏保持活跃」，再点侧卡时恢复。

关闭侧栏活跃后，普通和紧凑侧卡会保留最后一帧。读屏会提示暂停状态与点按恢复。

![隐藏 Dock](docs/screens/hide-dock.webp)

### 分屏与自由窗口

把侧卡拖进主区，两张卡就能合成分屏。拖中间的分隔条，把更多宽度给正在用的应用；切换到另一张卡时，分屏组可以一起退回侧栏。自由布局允许分别移动和缩放窗口。

| 并排分屏 | 拖动后重新分配宽度 |
| --- | --- |
| [![并排分屏](docs/screens/split.webp)](docs/screens/split.webp) | [![拖动后重新分配宽度](docs/screens/split-resized.webp)](docs/screens/split-resized.webp) |

![自由窗口，哔哩哔哩 HD 和时钟窗口错开放置](docs/screens/freeform.webp)

## 多任务布局

想直接操作每个窗口，可以点左上角的多任务图标。下面是双窗、三窗和四窗的全部 12 种布局。点图可以放大；在 App 里，用 Dock 右侧的布局按钮切换。

| 左右双分 | 上下双分 |
| --- | --- |
| [![左右双分](docs/screens/two-columns.webp)](docs/screens/two-columns.webp) | [![上下双分](docs/screens/two-rows.webp)](docs/screens/two-rows.webp) |

| 左一右二 | 左二右一 | 三列并排 |
| --- | --- | --- |
| [![左一右二](docs/screens/three-left.webp)](docs/screens/three-left.webp) | [![左二右一](docs/screens/three-right.webp)](docs/screens/three-right.webp) | [![三列并排](docs/screens/three-columns.webp)](docs/screens/three-columns.webp) |

| 上一下二 | 上二下一 |
| --- | --- |
| [![上一下二](docs/screens/three-top.webp)](docs/screens/three-top.webp) | [![上二下一](docs/screens/three-bottom.webp)](docs/screens/three-bottom.webp) |

| 四宫格 | 上三下一 | 上一下三 |
| --- | --- | --- |
| [![四宫格](docs/screens/four-grid.webp)](docs/screens/four-grid.webp) | [![上三下一](docs/screens/four-top-three.webp)](docs/screens/four-top-three.webp) | [![上一下三](docs/screens/four-bottom-three.webp)](docs/screens/four-bottom-three.webp) |

| 左一右三 | 左三右一 |
| --- | --- |
| [![左一右三](docs/screens/four-right-three.webp)](docs/screens/four-right-three.webp) | [![左三右一](docs/screens/four-left-three.webp)](docs/screens/four-left-three.webp) |

### 应用组合

把一起使用的应用保存成组合。下次在启动页点一下就能一起打开，也可以把组合添加到桌面快捷方式。

![启动页展示上次使用的工作台和已保存的应用组合](docs/screens/combinations.webp)

## 首次激活

1. 自行从源码构建安装 APK（或从上游发布页下载原版 APK 安装），打开工作台，进入无线激活。系统需要 Android 11 或更高版本。
2. 在系统开发者选项中打开无线调试，选择「使用配对码配对设备」。保持配对弹窗打开，在工作台的无线激活通知中输入六位配对码。
3. 回到工作台，确认服务已连接，再添加第一个应用。重启设备或覆盖安装后，如提示服务未连接，可用已配对身份重新连接。

空工作台默认打开应用选择器。需要自动加入最近的后台应用时，可在管理首页的「帮助与设置」中开启「自动添加后台应用」。

无线和 USB 激活通过本机 ADB 启动辅助服务，用于管理工作台里的应用窗口和输入，无需 Root。无线配对仅连接本机回环地址。使用电脑也可通过 [macOS USB 激活脚本](scripts/activate-usb.command) 激活。已安装 Shizuku 13+ 的主用户可选择 Shizuku 激活，已 Root 的 Android 14+ 主用户可通过现有 Root 管理器授权激活。

## 兼容性

开发期间在荣耀平板、小米平板 7 系列、联想小新平板 Pro GT 上验证过部分场景。系统版本和应用本身会影响软键盘、旋转与窗口尺寸变化。例如荣耀部分设备的微信全屏会保持原生比例，可能留边。每版验证范围见上游对应的 GitHub 发布说明。

上游自 V1.1.0 起支持在「管理首页 → 帮助与设置 → 软件更新」检查、下载并校验 GitHub 上的正式版，随后由系统安装器确认安装；若自行从本 Fork 构建并签名安装，请留意签名差异与更新来源配置。上游历史版本可从 [Upstream Releases](https://github.com/businiaoyo/paperfly-stage/releases) 获取，覆盖安装保留工作台配置，重新打开后可按提示激活。

## 从源码构建

准备 JDK 17 和 Android SDK Platform 34，将 `ANDROID_HOME` 指向 SDK 目录（Kotlin `2.0.21` 插件由 Gradle 自动解析），在项目根目录运行以下命令：

```sh
python3 scripts/check-architecture.py
./gradlew :app:testDebugUnitTest :wireless-adb:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。

## 源码导航

| 入口 | 负责的工作 |
| --- | --- |
| [model](app/src/main/java/cn/paperfly/workbench/model) 与 [data](app/src/main/java/cn/paperfly/workbench/data) | 工作台、卡片和成员的稳定身份，草稿与保存组合的读写和迁移（Kotlin） |
| [StageLayout.kt](app/src/main/java/cn/paperfly/workbench/StageLayout.kt) 与 [CardSession.kt](app/src/main/java/cn/paperfly/workbench/CardSession.kt) | 工作台几何、卡片归属、焦点、合并与拆分（Kotlin） |
| [StageActivity.kt](app/src/main/java/cn/paperfly/workbench/StageActivity.kt) | 工作台主界面、手势交互与多窗口渲染调度（Kotlin） |
| [WorkbenchService.kt](app/src/main/java/cn/paperfly/workbench/WorkbenchService.kt) | 创建自有虚拟显示器、管理应用任务与输入（Kotlin） |
| [check-architecture.py](scripts/check-architecture.py) | 分层依赖与关键不变量静态检查脚本（支持 Kotlin/Java） |
| [无线 ADB 模块](third_party/libadb-android-bc/UPSTREAM.md) | 本机配对、连接和协议测试，保留上游 Java 实现与许可说明 |

## 上游与致谢

感谢原作者与上游仓库 [businiaoyo/paperfly-stage](https://github.com/businiaoyo/paperfly-stage) 提供原始 Java 实现、产品设计及文档截图。
