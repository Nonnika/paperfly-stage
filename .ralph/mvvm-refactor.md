# paperfly-stage 重构：单 Activity + MVVM + Compose

## 用户的两个明确要求
1. **单 Activity**（已完成）
2. **所有框架都用 Compose**，不要用 View 手写（进行中）
   - 用户原话：「哪有什么 view 性能高于 compose 的说法」——这条纠正了之前的错误判断。
   - 唯一必须保留平台 Surface 的地方：实时应用画面（虚拟显示器 → `SurfaceTexture` →
     生产者/消费者契约要求 `TextureView`）。这不是"性能偏好"，是 API 约束。

## 已完成（均已提交，每个 commit 都通过 510 单测 + architecture 检查）

| commit | 内容 |
|---|---|
| `41e7083` | 单 Activity：删除 `StageActivity`，工作台改为 `StageScreen`，Manifest 只剩一个 activity |
| `7a80ce9` | 首页 1196 行 → `home/ui/` 下 17 个 20–120 行文件 |
| `07be669` | `live/DisplayPresentation`、`live/DisplayResize`、`bridge/FreeformWindowTools` |
| `3c9a842` | 运行时修复：helper 断开回首页、场景容器遮挡、ActivityResult 注册时机 |
| `eb7f83a` `a8fea5d` | 状态对象收敛（`ParallelUiState`/`WindowDragState`/`RailGestureState`）+ 5 个单测 |
| `b575a9d` | `stage/host` 244 个扩展函数按职责切成 25 个文件 |

额外清理：删除死代码 `home/HomeScreen.kt`（799 行，0 引用）。

## 验证命令（可重跑）
```
cd /Users/nonnika/Code/paperfly-stage
python3 scripts/check-architecture.py
./gradlew :app:testDebugUnitTest :wireless-adb:testDebugUnitTest \
     :app:assembleDebug :app:assembleRelease --offline
```
当前结果：architecture 通过、510 + 26 单测通过、debug/release 均可构建。
模拟器 `Pixel_Tablet`（emulator-5554）已通过 `scripts/activate-usb.command` 激活，可用于验证工作台。

## 已完成（续）
- `c74a919` 导航胶囊（StageControls）与方向提示（PortraitLayoutHint）迁移到 Compose，
  含 StageChrome/StageChromeState，522 单测通过。
- `d7c16c1` WorkbenchDialog 内容层全部迁移到 Compose：所有 13 处 `dialog.body` 调用点
  （含 2 个 debug 校验类，走 `bodyText()`/`clickBodyLabel()` 查询语义树）。
  注意坑：`panelSurface()` 必须返回自身，否则链式调用后变量类型退化为 Unit。

## 下一步（按顺序）
2. 自底向上迁移剩余 View 组件到 Compose（依赖少→多）：
   - `stage/WindowChrome`(135)、`stage/RailAppBadge`(84)、`stage/ParallelDockHandle`(195)
   - `stage/ParallelLayoutPicker`(187)、`stage/WindowArrangementPanel`(243)
   - `stage/SplitDivider`(427)、`stage/ParallelDividers`(461)、`stage/ParallelWindowControls`(417)
   - `stage/DockDragOverlay`(430)、`stage/DockPopover`(504)
   - `stage/StageDock`(789) — 含 tile 的自定义触摸/拖拽判定，最难，放最后
   - `home/WorkspaceStylePanel`(222)、`home/AppPanel`(638)
3. `StageSceneBuilder` 里逐段删除 `scene.addView(...)`，改为 Compose 层。
   保留：live 卡片（`StageScene` 的 TextureView 宿主）、`InsetBackdropHost`（insets + 模糊节点）。
4. 中文硬编码串迁到 `res/values/`；`README.md` 源码导航 + 新增 `docs/architecture.md`。
5. `:app:lintDebug` 需联网拉 `androidx.core:1.13.0`（离线缓存缺失），联网环境补跑。

## 约束
- 保留 `third_party/libadb-android-bc` 与 AIDL 协议不变。
- 每完成一个文件就 `./gradlew :app:compileDebugKotlin --offline`，不要攒到最后。
- 提交信息用中文，一次提交只做一件事。
