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

## 断点：未完成的 Compose 对话框迁移

已 `git stash` 保存（`git stash pop` 可取回）：
**"WIP: Compose 对话框迁移（未完成，body 调用点待迁移）"**

那次改动做了什么：
- 重写 `ui/WorkbenchDialog.kt`：窗口/定位/IME/modal 逻辑保留，`body` 的 `LinearLayout`
  换成 Compose 内容；行/开关/分隔/底部按钮改为 `DialogEntry` 数据模型渲染。
- 新增 `ui/DialogSurface.kt`（对话框外观）、`ui/FlatTextField.kt`（Compose 输入框）。
- `home/WorkspaceManager.kt`、`home/ApplicationSetEditor.kt`、`stage/ParallelSlotPicker.kt`
  已完整重写为 Compose。
- `stage/StageControls.kt` 已改为纯 composable + `StageControlsLayout.forWidth()` 纯函数
  （含 5 个单测，已随 stash 保存）。
- `stage/PortraitLayoutHint.kt` 改为 `PortraitLayoutHintState` + Compose 渲染。

**为什么没提交**：`WorkbenchDialog.body` 被下面这些地方直接 `addView`，新实现不再暴露它，
必须全部迁移完才能编译：

```
app/src/main  workspace/home/WorkspaceStylePanel.kt         1 处
             stage/DockFolderEditor.kt                     1 处
             stage/host/MemoryHost.kt                      2 处
             stage/SplitCardPanel.kt                       1 处
             stage/SplitWindowMenu.kt                      1 处
             stage/StageMenu.kt                            2 处（还用 body.tag 传状态）
app/src/debug DockValidation.kt                            5 处
             WindowCloseValidation.kt                      2 处
```

## 下一步（按顺序）
1. `git stash pop`，逐个改写上面 8 个文件为 `setComposeContent { }`。
   - `StageMenu` 的 `body.tag` 状态改成一个 `mutableStateOf` 字段。
   - 两个 debug 校验类改为读取 Compose 语义树（或让对话框暴露可查询的文本快照）。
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
