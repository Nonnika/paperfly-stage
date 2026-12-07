# paperfly-stage 重构：单 Activity + MVVM + Compose

## 用户要求
1. **单 Activity** —— 已完成
2. **所有框架 UI 用 Compose** —— 已完成
   - 用户原话：「哪有什么 view 性能高于 compose 的说法」
   - 唯一平台例外（不是性能偏好，是 API 契约）：
     - `TextureView` 承载实时应用画面（`SurfaceTexture` 生产者/消费者）
     - `FrameLayout` 作为场景/insets 宿主与 `RenderNode` 模糊记录载体
     - `ComposeView` 作为 Compose 挂载点

## 完成的迁移（每步都通过 architecture + 522 单测）

| 提交 | 内容 |
|---|---|
| `c74a919` | 导航胶囊、方向提示 → Compose（含布局纯函数单测） |
| `d7c16c1` | WorkbenchDialog 内容层 → Compose（13 处 `dialog.body` 调用点） |
| `f4a6ddb` | 沉浸角落菜单按钮、Dock 显示胶囊 → Compose |
| `eb05537` | WindowChrome（窗口标题栏）+ RailAppBadge → Compose |
| `b8ae330` | SplitDivider（分屏分隔条）→ Compose |
| `7b97a97` | ParallelDividers（多任务分隔条）→ Compose |
| `9b6a0d6` | ParallelDockHandle（多任务悬浮把手）→ Compose |
| `d3219db` | ParallelWindowControls（格位把手/挑选）→ Compose |
| `a72b32b` | DockDragOverlay（拖拽浮层）→ Compose |
| `b5eb333` | StageLoadingView（加载封面）→ Compose |
| `f4e22e9` | 全屏冻结预览帧 → Compose |
| `3685600` | 返回手势指示器 → Compose |
| `ab70c32` | StageDock（Dock 栏 789 行）→ Compose |
| `e02b454` | DockPopover（Dock 弹层 504 行）→ Compose |
| `eff300b` | WorkbenchUi 546 → 68 行（删掉 20+ 无引用的 View 构造器） |

## 迁移模式（后续维护照此办理）
每个组件都拆成三件：
1. **状态对象**（`*State.kt`）：只持可观察数据，不依赖 Android Context，可在 JVM 测
2. **Compose 渲染层**（`*Layer.kt`）：只读状态、上报手势
3. **stage 侧回调/几何**：所有布局决策仍留在 stage（必须与交给 helper 进程的矩形一致）

触摸桥接：Compose 手势 → 合成 `MotionEvent` → 复用既有 stage 入口（`WindowOverlayEvents.kt` 等）。

## 已知坑
- `panelSurface()` 必须返回自身，否则链式调用后变量类型退化为 `Unit`
- Kotlin 增量编译会报假错：`--rerun-tasks` 可消除
- `AbstractComposeView.onMeasure` 是 final：需要夹高的地方用包裹 FrameLayout
- `semantics {}` 内部不是 Composable 作用域，`stringResource` 要先取出来

## 验证命令（干净 shell）
```
cd /Users/nonnika/Code/paperfly-stage
python3 scripts/check-architecture.py \
  && ./gradlew :app:testDebugUnitTest :wireless-adb:testDebugUnitTest \
       :app:assembleDebug :app:assembleRelease --offline
```
当前结果：architecture 通过、522 + 26 单测通过、debug/release 均产出 APK。

## 下一步
1. **模拟器实测**（尚未做）：首页 → 工作台 → Dock → 菜单 → 分屏拖动 → 多任务 → 返回
2. 拆剩余大文件：`WorkbenchService`(784)、`LiveWindowEngine`(761)、`ActivationComposeScreen`(695)、`StageScreen`(659)、`AppPanel`(638)
3. ViewModel 统一 `onAction(UiAction)` / `UiEvent` 入口
4. `README.md` 源码导航 + `docs/architecture.md`
5. `:app:lintDebug` 需联网补依赖
