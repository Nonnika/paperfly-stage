# 窗口合并变成独立窗口；自由窗口无法拖动/缩放

## 现象

- 「合并」两个侧栏卡片后，工作台直接变成左右（或上下）分屏卡片：只有一个矩形，中间是分隔条，
  无法单独移动或缩放其中某个窗口。
- 即使卡片处于「自由」排列，窗口标题栏与右下角的缩放手柄拖动没有任何反应。

## 原因

1. 合并语义写死在分屏上：`CardSession.mergeIntoPrimary()` / `moveMember()` 只把应用并进同一个
   `WorkspaceCard`，保留 `freeform = false`，渲染层就按 `PaneLayout` 切分屏。
2. Compose 迁移把窗口标题栏（原 `WindowChrome` View）改成覆盖层后，只合成了 `ACTION_MOVE`：
   `dragWindow()` 只在 `ACTION_DOWN` 里设置 `windowDrag.windowId/original`，后续 MOVE 一律
   `if (windowDrag.windowId != w.id) return`。旧 View 转发的是完整 MotionEvent（含 DOWN），
   迁移时丢失，导致标题拖动和缩放手柄全部失效。

## 修复

- `stage/CardSession.kt`
  - `mergeIntoPrimary(id, horizontal)`、`moveMember(id, targetId, horizontal)` 在合并后调用
    `independent()`：把组切换成 `freeform = true`，并把原分屏权重换算成每个窗口的初始
    `WindowPlacement`（左右或上下），所以视觉上还是原来的排列，但每个窗口独立、可拖动、可缩放。
  - 已经是自由排列的组不重排，保留用户摆放的位置；`WindowPlacement.bounded` 兜住权重低于
    15% 的小分屏（否则 `WindowPlacement` 会拒绝构造）。
  - 调用点（`RailDrag`、`WorkspaceHost.editGroup`、`WindowGestures`、`DockDrag` ×4）传入
    `scene.width > scene.height` 作为自动排列方向的依据。
- `stage/host/WindowOverlayEvents.kt`
  - 拖动开始时补发 `ACTION_DOWN`（按下点 = 场景原点 + Compose 偏移），松手/取消时补发
    `ACTION_UP` / `ACTION_CANCEL`，恢复 `dragWindow()` 的状态机。
- `stage/WindowOverlays.kt`
  - 标题栏与缩放手柄的 `detectDragGestures` 接上 `onDragStart` 的偏移、`onDragEnd`、
    `onDragCancel`。
- 文案：`split_card_merge_section` →「加入当前窗口组」，`split_card_merge_detail` →「合并为独立窗口」。
- 调试校验：`SplitValidation` 在合并后显式 `freeform(id, false)`，它验证的是分隔条本身；
  `ParityValidation` 补上方向参数。

## 验证

- `python3 scripts/check-architecture.py` 通过。
- `./gradlew :app:testDebugUnitTest`：520 个用例 0 失败，含新增
  `mergeSeedsIndependentWindowsFromSplitShares` 与 `mergeClampsSharesBelowThePlacementMinimum`。
- `./gradlew :app:assembleDebug` 通过。
- 设备（HONOR YLP-W00）无线连接已断开（`Android_QGDBV0RS.local` 无法解析），本轮未做真机
  拖拽/缩放确认。