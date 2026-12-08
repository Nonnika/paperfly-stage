package cn.paperfly.workbench.activation.viewmodel

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.lifecycle.AndroidViewModel
import cn.paperfly.workbench.bridge.ActivationHost
import cn.paperfly.workbench.R
import cn.paperfly.workbench.activation.ActivationPresentation
import cn.paperfly.workbench.activation.AdbPrerequisites
import cn.paperfly.workbench.activation.PairingInput
import cn.paperfly.workbench.activation.RootActivation
import cn.paperfly.workbench.activation.ShizukuActivation
import cn.paperfly.workbench.activation.ShizukuPresentation
import cn.paperfly.workbench.activation.WirelessActivation
import cn.paperfly.workbench.activation.WirelessActivationService
import cn.paperfly.workbench.activation.ui.ActivationActions
import cn.paperfly.workbench.activation.ui.ActivationUiState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update

/** One-shot requests that need an Activity (dialogs, permission prompts, other apps). */
internal sealed interface ActivationEffect {
    data class ShowToast(val text: String) : ActivationEffect
    object OpenWirelessDebuggingSettings : ActivationEffect
    data class OpenShizukuManager(val packageName: String) : ActivationEffect
    object RequestNotificationPermission : ActivationEffect
    data class ConfirmShizukuDisconnect(val onConfirm: () -> Unit) : ActivationEffect
    data class ShowLicenses(val text: String) : ActivationEffect

    /** Close the activation screen; [enterWorkbench] says whether to continue into the workbench. */
    data class LeaveScreen(val enterWorkbench: Boolean) : ActivationEffect
}

/**
 * Drives the connection wizard. It combines three activation methods (wireless ADB, Shizuku, root)
 * into one [ActivationUiState] and turns button taps ([ActivationActions]) into model calls.
 */
internal class ActivationViewModel(application: Application) :
    AndroidViewModel(application), ActivationActions, WirelessActivation.Listener {

    private val wireless = WirelessActivation.get(application)
    private val root = RootActivation.get(application)
    private val shizuku = ShizukuActivation.get(application)

    private val _uiState = MutableStateFlow(
        ActivationUiState(
            rootSupported = RootActivation.supported(),
            showChargingGuide = AdbPrerequisites.needsChargingGuide(Build.MANUFACTURER),
        ),
    )
    private val _effects = Channel<ActivationEffect>(Channel.BUFFERED)

    val uiState: StateFlow<ActivationUiState> = _uiState.asStateFlow()
    val effects = _effects.receiveAsFlow()

    private val rootListener = RootActivation.Listener { refresh() }
    private val shizukuListener = Runnable { refresh() }

    private var observing = false
    private var screenResumed = false
    private var returnAfterActivation = false
    private var leaving = false
    private var advancedVisible = false
    private var rootRequested = false
    private var shizukuRequested = false
    private var openSettingsAfterNotificationPermission = false

    private fun text(id: Int) = getApplication<Application>().getString(id)

    // region Screen lifecycle

    /** Starts a new wizard visit. [returnAfterActivation] means "continue into the workbench once connected". */
    fun begin(returnAfterActivation: Boolean) {
        this.returnAfterActivation = returnAfterActivation
        leaving = false
        advancedVisible = false
        rootRequested = false
        shizukuRequested = false
        _uiState.update {
            it.copy(
                advancedVisible = false,
                autoShizukuEnabled = shizuku.autoEnabled(),
                autoRootEnabled = root.autoEnabled(),
            )
        }
    }

    /** A notification tap while the wizard is already open. */
    fun keepReturningAfterActivation() {
        returnAfterActivation = true
        refresh()
    }

    fun onScreenStarted() {
        if (observing) return
        observing = true
        root.observe(rootListener)
        shizuku.addListener(shizukuListener)
        wireless.discover(this, true)
        wireless.observe(this)
    }

    fun onScreenStopped() {
        if (!observing) return
        observing = false
        root.unobserve(rootListener)
        shizuku.removeListener(shizukuListener)
        wireless.unobserve(this)
        wireless.discover(this, false)
    }

    fun onScreenResumed() {
        screenResumed = true
        refresh()
    }

    fun onScreenPaused() {
        screenResumed = false
    }

    override fun onCleared() = onScreenStopped()

    // endregion

    // region Button handlers

    override fun home() = leave(enterWorkbench = false)

    override fun cancel() {
        if (root.snapshot().busy) root.cancel() else startService(WirelessActivationService.CANCEL)
    }

    override fun primaryConnectOrEnter() {
        val action = ActivationPresentation.primaryAction(wireless.snapshot().ready)
        if (action == ActivationPresentation.PrimaryAction.ENTER_WORKBENCH) {
            leave(enterWorkbench = true)
        } else {
            startService(WirelessActivationService.CONNECT)
        }
    }

    override fun requestPreparation() {
        val app = getApplication<Application>()
        val needsPermission = Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            openSettingsAfterNotificationPermission = true
            send(ActivationEffect.RequestNotificationPermission)
        } else {
            prepare()
        }
    }

    fun onNotificationPermissionResult(granted: Boolean) {
        if (!openSettingsAfterNotificationPermission) return
        openSettingsAfterNotificationPermission = false
        if (granted) {
            prepare()
        } else {
            advancedVisible = true
            _uiState.update { it.copy(advancedVisible = true) }
            toast("通知未开启，可在高级选项中手动配对")
        }
    }

    override fun openSettings() = send(ActivationEffect.OpenWirelessDebuggingSettings)

    override fun toggleAdvanced() {
        advancedVisible = !advancedVisible
        _uiState.update { it.copy(advancedVisible = advancedVisible) }
    }

    override fun pair(portText: String, codeText: String): Boolean = try {
        val port = PairingInput.port(portText)
        PairingInput.parse(codeText, port)
        startService(WirelessActivationService.PAIR, codeText, port)
        true
    } catch (error: IllegalArgumentException) {
        toast(error.message.orEmpty())
        false
    }

    override fun connectPort(portText: String) {
        try {
            startService(WirelessActivationService.CONNECT, port = PairingInput.port(portText))
        } catch (error: IllegalArgumentException) {
            toast(error.message.orEmpty())
        }
    }

    override fun setAutoShizuku(enabled: Boolean) {
        shizuku.setAutoEnabled(enabled)
        _uiState.update { it.copy(autoShizukuEnabled = enabled) }
    }

    override fun setAutoRoot(enabled: Boolean) {
        root.setAutoEnabled(enabled)
        _uiState.update { it.copy(autoRootEnabled = enabled) }
    }

    override fun rootActivate() {
        shizukuRequested = false
        rootRequested = true
        returnAfterActivation = false
        if (!root.activate()) {
            rootRequested = false
            toast(if (ActivationHost.ready()) "已有连接，可以进入工作台" else "已有激活操作正在处理，请稍候")
        }
    }

    override fun showLicenses() {
        try {
            val notices = readAsset("third_party_notices.txt") + "\n\n" + readAsset("licenses/Shizuku-MIT.txt")
            send(ActivationEffect.ShowLicenses(notices))
        } catch (error: Exception) {
            toast("无法读取组件许可")
        }
    }

    // endregion

    // region Shizuku actions

    override fun shizukuAction() {
        when (val state = shizuku.state()) {
            ShizukuActivation.State.NOT_INSTALLED -> {
                shizuku.refresh()
                if (shizuku.state() == ShizukuActivation.State.NOT_INSTALLED) {
                    toast("未检测到运行中的 Shizuku / Stellar 服务")
                }
            }
            ShizukuActivation.State.NOT_RUNNING -> openShizukuManager()
            ShizukuActivation.State.PERMISSION_DENIED ->
                if (shizuku.canRequestPermission()) startShizuku() else openShizukuManager()
            ShizukuActivation.State.UNSUPPORTED ->
                if (shizuku.installedManagerPackage() != null) openShizukuManager() else shizuku.refresh()
            ShizukuActivation.State.CONNECTED, ShizukuActivation.State.IN_USE -> confirmShizukuDisconnect(state)
            ShizukuActivation.State.NEEDS_PERMISSION,
            ShizukuActivation.State.READY,
            ShizukuActivation.State.FAILED,
            -> startShizuku()
            else -> Unit
        }
    }

    override fun shizukuSecondaryAction() {
        when (shizuku.state()) {
            ShizukuActivation.State.NOT_RUNNING -> shizuku.refresh()
            ShizukuActivation.State.PERMISSION_DENIED ->
                if (shizuku.canRequestPermission()) openShizukuManager() else shizuku.refresh()
            else -> openShizukuManager()
        }
    }

    private fun startShizuku() {
        shizukuRequested = true
        rootRequested = false
        returnAfterActivation = false
        shizuku.activate()
        refresh()
    }

    private fun openShizukuManager() {
        send(ActivationEffect.OpenShizukuManager(shizuku.installedManagerPackage() ?: ShizukuActivation.MANAGER_PACKAGE))
    }

    private fun confirmShizukuDisconnect(stateWhenAsked: ShizukuActivation.State) {
        val binderWhenAsked: IBinder = ActivationHost.connectedHelper() ?: return
        send(
            ActivationEffect.ConfirmShizukuDisconnect {
                val unchanged = shizuku.state() == stateWhenAsked &&
                    ActivationHost.connectedHelper() === binderWhenAsked
                if (unchanged) {
                    shizukuRequested = false
                    rootRequested = false
                    returnAfterActivation = false
                    shizuku.disconnect()
                }
            },
        )
    }

    // endregion

    // region Model updates

    override fun changed(state: WirelessActivation.Snapshot) = publish(state)

    private fun refresh() = publish(wireless.snapshot())

    private fun publish(wirelessState: WirelessActivation.Snapshot) {
        val rootState = root.snapshot()
        val shizukuState = shizuku.state()
        val shizukuConnecting = shizukuState == ShizukuActivation.State.CONNECTING
        val shizukuConnected = shizukuState == ShizukuActivation.State.CONNECTED
        if (!shizukuConnecting && !shizukuConnected) shizukuRequested = false

        val nativeBusy = wirelessState.busy || rootState.busy
        val busy = nativeBusy || shizukuConnecting
        val ready = wirelessState.ready && !busy

        _uiState.update {
            it.copy(
                ready = ready,
                busy = busy,
                nativeBusy = nativeBusy,
                statusHeadline = headline(ready, shizukuConnecting, nativeBusy),
                statusDetail = detail(wirelessState, rootState, shizukuConnecting || shizukuConnected),
                primaryLabel = primaryLabel(ready, busy, wirelessState.message),
                shizukuVisible = true,
                shizukuPrioritized = ShizukuPresentation.isPrioritized(shizukuState),
                shizukuBadge = ShizukuPresentation.badge(shizukuState),
                shizukuBadgePositive = ShizukuPresentation.isBadgePositive(shizukuState),
                shizukuStatus = text(ShizukuPresentation.statusText(shizukuState, wirelessState.ready)),
                shizukuActionLabel = labelOrNull(
                    ShizukuPresentation.actionText(
                        shizukuState, wirelessState.ready, shizuku.canRequestPermission(), hasManagerApp(),
                    ),
                ),
                shizukuPrimaryAction = !ready && ShizukuPresentation.actionIsPrimary(shizukuState, shizuku.canRequestPermission()),
                shizukuSecondaryActionLabel = labelOrNull(
                    ShizukuPresentation.secondaryActionText(shizukuState, shizuku.canRequestPermission(), hasManagerApp()),
                ),
                autoShizukuEnabled = shizuku.autoEnabled(),
                rootVisibleButton = !wirelessState.ready,
                autoRootEnabled = root.autoEnabled(),
                advancedVisible = advancedVisible,
            )
        }

        if (screenResumed && ready && isConnectionFromThisVisit(shizukuConnected, rootState)) {
            leave(enterWorkbench = true)
        }
    }

    /** Only continue into the workbench for the connection method the user actually started. */
    private fun isConnectionFromThisVisit(shizukuConnected: Boolean, rootState: RootActivation.Snapshot): Boolean = when {
        shizukuRequested -> shizukuConnected
        rootRequested -> rootState.successful && ActivationHost.rootReady()
        else -> returnAfterActivation
    }

    private fun headline(ready: Boolean, shizukuConnecting: Boolean, nativeBusy: Boolean) = when {
        ready -> "连接已就绪"
        shizukuConnecting -> "正在处理连接"
        nativeBusy -> "正在连接"
        else -> "还需要一次连接"
    }

    private fun detail(
        wirelessState: WirelessActivation.Snapshot,
        rootState: RootActivation.Snapshot,
        shizukuInvolved: Boolean,
    ): String = when {
        shizukuInvolved -> text(R.string.activation_shizuku_method)
        rootState.busy || rootRequested && rootState.message.isNotEmpty() -> rootState.message
        else -> wirelessState.message
    }

    private fun primaryLabel(ready: Boolean, busy: Boolean, message: String) = when {
        ready -> "进入工作台"
        busy -> "正在连接…"
        message.contains("未接受") || message.contains("失败") -> "重试连接"
        else -> "连接并继续"
    }

    private fun hasManagerApp() = shizuku.installedManagerPackage() != null

    private fun labelOrNull(id: Int): String? = if (id != 0) text(id) else null

    // endregion

    // region Helpers

    private fun prepare() {
        startService(WirelessActivationService.PREPARE)
        openSettings()
    }

    private fun startService(action: String, code: String? = null, port: Int = 0) {
        shizukuRequested = false
        rootRequested = false
        returnAfterActivation = action != WirelessActivationService.CANCEL
        val app = getApplication<Application>()
        val intent = Intent(app, WirelessActivationService::class.java).setAction(action).putExtra("port", port)
        if (code != null) intent.putExtra("code", code)
        try {
            app.startForegroundService(intent)
        } catch (error: RuntimeException) {
            toast("无法启动连接，请保持 App 在前台后重试")
        }
    }

    private fun leave(enterWorkbench: Boolean) {
        if (leaving) return
        leaving = true
        send(ActivationEffect.LeaveScreen(enterWorkbench))
    }

    private fun toast(message: String) = send(ActivationEffect.ShowToast(message))

    private fun send(effect: ActivationEffect) {
        _effects.trySend(effect)
    }

    private fun readAsset(path: String): String =
        getApplication<Application>().assets.open(path).use { it.readBytes().toString(Charsets.UTF_8) }

    // endregion
}
