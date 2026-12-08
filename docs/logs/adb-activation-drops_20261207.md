# 无线调试 / Shizuku 授权莫名掉线

## 现象

- 使用一段时间后首页回到「未连接」，工作台无法进入；无线调试与 Shizuku 两种方式都能复现。
- 诊断轨迹（`wireless_activation.xml`）里出现过 `AdbPairingRequiredException`：adbd 已不认旧配对身份。

## 原因

1. 掉线后没有任何自动恢复：`HomeViewModel` 只在「待自动进入」时尝试 Shizuku/Root，无线没有任何自动重连。
2. 无线重连即使被触发也找不到端口：mDNS 发现的所有者只有激活页与配对前台服务，首页发起的 `activate(0)` 没有发现者，且从未回退到上次成功的 `connected_port`。
3. Shizuku UserService 使用 `daemon(false)`，服务随应用进程一起死亡；荣耀 MagicOS 回收后台进程后授权即丢失。
   设备实测为 HONOR YLP-W00 / Android 17 / MagicOS 11.0.0.125（此前误记为小米，已更正）。
4. 配对身份被 adbd 遗忘（关闭/重开无线调试、重启设备）时，重试无意义。

## 修复

- `activation/WirelessActivation.kt`
  - `activate()` 在本次尝试期间持有 mDNS 发现所有权，结束即释放。
  - 发现候选为空时回退到上次成功的 `connected_port`。
- `activation/ActivationRecoveryPolicy.kt`（新增）与 `home/HomeViewModel.kt`
  - 首页可见且未连接时按 0s → 4s → 15s 重试上次成功的通道，最多 3 次；连接成功即重置。
  - 无线在 `last_error_type == AdbPairingRequiredException` 时不再自动重试，等待用户重新配对。
  - 无线在 `adb_wifi_enabled == 0` 时不再空转，弹一次性提示（荣耀/华为的 `connectionHint` 会引导开启
    「仅充电模式下允许 ADB 调试」与「USB 调试」；两者为未知值时不拦截）。
- `activation/ShizukuActivation.kt`
  - 用户实际使用 Shizuku（Stellar 管理器），掉线主因是 `daemon(false)`：Shizuku 文档明确「非 daemon 模式下应用进程死亡即停止 UserService」。
  - UserService 改为 `daemon(true)`（Shizuku API 的默认值）：应用进程被杀后服务存活，新进程重新绑定同一 Binder；重绑超时仍会 `unbind(remove = true)` 清掉服务，可重新启动。
  - Shizuku 文档同时说明「无论 daemon 与否，Shizuku 服务停止或重启都会杀掉 UserService」。因此在 `managerChanged()` 里补了自动重绑：管理器恢复且 `auto` 开着、未连接、权限 READY 时立即 `start(false)`；显式选择无线/`auto=false` 时不抢通道。

## 验证

- `python3 scripts/check-architecture.py` 通过；`:app:testDebugUnitTest`、`:wireless-adb:testDebugUnitTest`、`:app:assembleDebug` 通过（518 + 26 个测试）。
- 设备（YLP-W00）：kill 掉 `cn.paperfly.workbench:shizuku_workbench` 后，轨迹出现新的 `shizuku attached uid=2000`，首页恢复「已连接」。
- `am force-stop` 后 daemon 服务进程（pid 15086）存活，应用重启为 pid 13910 时服务仍在；锁屏状态无法完成前台重绑的最终确认。
- 设备当前 ADB 开关：`adb_wifi_enabled=1`、`adb_enabled=0`、`allow_charging_adb=null`（荣耀上 USB 调试关闭时无线仍可工作，因此不能拿 `usb/charging` 当作重试门槛）。
- `assembleRelease` 在排除 `lintVital*` 时通过；`lintVitalAnalyzeRelease` 因 `androidx.lifecycle.lint.NonNullableMutableLiveDataDetector` 的 `IncompatibleClassChangeError` 崩溃，与本次改动无关（lint 与 lifecycle 版本不匹配）。
