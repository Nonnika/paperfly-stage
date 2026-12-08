package cn.paperfly.workbench.home.viewmodel

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.AndroidViewModel
import cn.paperfly.workbench.activation.ActivationRecoveryPolicy
import cn.paperfly.workbench.activation.AdbDebugState
import cn.paperfly.workbench.activation.RootActivation
import cn.paperfly.workbench.activation.ShizukuActivation
import cn.paperfly.workbench.activation.WirelessActivation
import cn.paperfly.workbench.bridge.Activation
import cn.paperfly.workbench.bridge.ActivationHost
import cn.paperfly.workbench.bridge.BridgeState
import cn.paperfly.workbench.bridge.WorkbenchController
import cn.paperfly.workbench.data.WorkspacePersistence
import cn.paperfly.workbench.home.data.HomeAppAssets
import cn.paperfly.workbench.home.data.RecentEntry
import cn.paperfly.workbench.home.domain.EntryPresentation
import cn.paperfly.workbench.home.domain.EntryRoute
import cn.paperfly.workbench.home.ui.HomeUiState
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.stage.StageScreen
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/** One-shot requests from the home screen logic that only an Activity can carry out. */
internal sealed interface HomeEffect {
    data class ShowToast(val text: String) : HomeEffect

    /** Open the stage (the multi-window workbench) and close any open dialogs. */
    object OpenStage : HomeEffect

    /** Show the result of a device diagnostic. */
    data class ShowResult(val title: String, val detail: String) : HomeEffect
}

/**
 * Decides what the home screen does when the app opens: wait for activation, load the saved workspaces,
 * then either enter the stage automatically or stay on the home screen for the user to choose.
 *
 * The Activity tells it when the screen is visible ([onStart]/[onStop]); it answers with [uiState] and [effects].
 */
internal class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val root = RootActivation.get(application)
    private val shizuku = ShizukuActivation.get(application)
    private val wireless = WirelessActivation.get(application)
    private val recovery = ActivationRecoveryPolicy()
    private val persistence get() = WorkspacePersistence.get(getApplication<Application>())
    private val assetLoader = HomeAppAssets(application)
    private val recentEntry = RecentEntry()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _uiState = MutableStateFlow(HomeUiState())
    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
    val effects = _effects.receiveAsFlow()

    private var controller: WorkbenchController? = null
    private var entryRoute = EntryRoute(false)

    var library: WorkspaceLibrary? = null
        private set
    private var assets: Map<String, HomeAppAssets.Entry> = emptyMap()
    private var errorMessage: String? = null

    /** True between [onStart] and [onStop]: the home screen is visible and may start things. */
    var isActive = false
        private set
    val isAuthorized get() = authorized
    private var initialized = false
    private var closed = false

    private var authorized = false
    private var workspaceLoaded = false
    private var launching = false
    private var recentLoading = false
    private var routingStage = false
    private var shortcutLoaded = false
    private var shortcutId: String? = null

    private var autoEntryFallback = false
    private var waitingForShizukuAtFallback = false
    private var loadGeneration = 0
    private var entryGeneration = 0
    private var wirelessHintShown = false

    private val rootListener = RootActivation.Listener { onRootChanged(it) }
    private val shizukuListener = Runnable { onShizukuChanged() }

    private val tryAutoShizuku = Runnable {
        if (isActive && entryRoute.pending() && !ActivationHost.ready()) shizuku.activateAutomatically()
    }
    /**
     * Reconnects the last working channel after the helper drops.
     *
     * Wireless shell helpers outlive the app process and Shizuku UserServices do not, so a restart or
     * a background kill shows up as "not connected" until either side is reached again. Retrying here
     * keeps the saved activation usable without making the user open the activation screen.
     */
    private val recoverActivation = Runnable {
        if (!isActive || closed || ActivationHost.ready()) return@Runnable
        val method = storedActivationMethod()
        val allowed = when (method) {
            // adbd forgets the paired key when wireless debugging is toggled or the device
            // reboots. Retrying then only burns time; the user has to pair again.
            "wireless" -> wirelessReady()
            "shizuku" -> shizuku.autoEnabled()
            "root" -> root.autoEnabled()
            else -> false
        }
        if (!allowed || !recovery.take()) return@Runnable
        when (method) {
            "wireless" -> wireless.activate(0)
            "shizuku" -> shizuku.activateAutomatically()
            "root" -> root.activateAutomatically()
        }
        scheduleRecovery()
    }

    private val autoEntryTimeout = Runnable {
        tryAutoShizuku.run()
        autoEntryFallback = true
        waitingForShizukuAtFallback = shizuku.isActivating()
        val startedRoot = isActive && entryRoute.pending() && !waitingForShizukuAtFallback &&
            root.activateAutomatically()
        if (!startedRoot) render()
    }

    // region Lifecycle

    /** Runs once per process-lifetime of this ViewModel. [autoEnter] is true for a normal launch. */
    fun initialize(autoEnter: Boolean, shortcutId: String?) {
        this.shortcutId = shortcutId
        if (initialized) return
        initialized = true
        entryRoute = EntryRoute(autoEnter)
        try {
            Activation.writeScript(getApplication())
        } catch (error: Exception) {
            toast("激活脚本未生成，请重开 App 重试")
        }
        controller = WorkbenchController(getApplication(), object : WorkbenchController.Listener {
            override fun onStatus(text: String, authorized: Boolean) {
                this@HomeViewModel.authorized = authorized
                if (authorized) recovery.reset() else scheduleRecovery()
                updateEntry()
            }

            override fun onResult(title: String, detail: String) = send(HomeEffect.ShowResult(title, detail))
        })
        render()
    }

    /** The home screen became visible. [skipEntry] is true when the retained stage is being resumed instead. */
    fun onStart(skipEntry: Boolean) {
        if (skipEntry) {
            isActive = true
            return
        }
        root.observe(rootListener)
        shizuku.addListener(shizukuListener)
        armAutoEntryFallback()
        isActive = true
        launching = false
        recentLoading = false
        routingStage = false
        workspaceLoaded = false
        updateEntry()
        controller?.refresh()
        reloadLibrary()
        scheduleRecovery()
    }

    /** The home screen is no longer visible (stopped, or covered by another screen). */
    fun onStop() {
        isActive = false
        entryGeneration++
        cancelAutoEntryFallback()
        mainHandler.removeCallbacks(recoverActivation)
        root.unobserve(rootListener)
        shizuku.removeListener(shizukuListener)
        recentEntry.cancel()
    }

    /** The retained stage took over; drop any entry still in flight. */
    fun cancelPendingEntry() {
        entryGeneration++
        recentEntry.cancel()
    }

    /** A new launch intent arrived: start the entry sequence again, as if the app had just opened. */
    fun restartEntry(showHome: Boolean, shortcutId: String?) {
        entryGeneration++
        recentEntry.cancel()
        this.shortcutId = shortcutId
        entryRoute.launch(showHome)
        armAutoEntryFallback()
        shortcutLoaded = false
        launching = false
        recentLoading = false
        routingStage = false
        workspaceLoaded = false
        StageScreen.closeForLaunch()
        render()
        reloadLibrary()
        controller?.refresh()
    }

    override fun onCleared() {
        closed = true
        isActive = false
        loadGeneration++
        cancelAutoEntryFallback()
        mainHandler.removeCallbacks(recoverActivation)
        root.unobserve(rootListener)
        shizuku.removeListener(shizukuListener)
        recentEntry.close()
        controller?.close()
        assetLoader.close()
    }

    // endregion

    // region Home actions

    fun enterWorkspace() {
        if (!isActive || !authorized || !workspaceLoaded || launching) return
        entryRoute.stayHome()
        if (library!!.shouldAutoImportRecentApps()) {
            enterRecent(automatic = true)
        } else {
            launching = true
            updateEntry()
            startStage()
        }
    }

    fun enterRecentApps() = enterRecent(automatic = false)

    fun openWorkspace(id: String) {
        if (!isActive || launching || !workspaceLoaded || !authorized) return
        launching = true
        updateEntry()
        StageScreen.closeForLaunch()
        persistence.activate(
            id,
            { _ ->
                if (!isActive) {
                    launching = false
                    return@activate
                }
                startStage()
            },
            { message ->
                launching = false
                shortcutId = null
                if (isActive) {
                    toast(message)
                    reloadLibrary()
                }
            },
        )
    }

    fun cancelRoot() = root.cancel()

    fun shizukuQuickActivate() {
        shizuku.activate()
        render()
    }

    // endregion

    // region Dialog callbacks (the dialogs themselves live in the Activity)

    /** A dialog was closed; refresh the workspace list in case it changed something. */
    fun onDialogDismissed() {
        if (isActive && !launching) reloadLibrary()
    }

    /** The workspace manager applied a workspace. */
    fun onWorkspaceChosen() {
        if (!isActive) return
        if (authorized) {
            launching = true
            updateEntry()
            startStage()
        } else {
            reloadLibrary()
            toast("已选择应用组合，请先完成激活")
        }
    }

    fun reloadLibrary() {
        val generation = ++loadGeneration
        persistence.library(
            { loaded -> showLibrary(generation, loaded) },
            { message ->
                if (isActive && generation == loadGeneration) {
                    entryRoute.stayHome()
                    errorMessage = message
                    workspaceLoaded = false
                    updateEntry()
                }
            },
        )
    }

    fun setAutoImportRecentApps(enabled: Boolean) {
        val generation = ++loadGeneration
        workspaceLoaded = false
        updateEntry()
        persistence.setAutoImportRecentApps(
            enabled,
            { loaded -> showLibrary(generation, loaded) },
            { message ->
                if (!isActive || generation != loadGeneration) return@setAutoImportRecentApps
                toast(message)
                reloadLibrary()
            },
        )
    }

    fun refreshConnection() = controller?.refresh()

    fun diagnose() = controller?.diagnose()

    // endregion

    // region Entry sequence

    private fun enterRecent(automatic: Boolean) {
        if (!isActive || launching || !authorized || !workspaceLoaded) return
        val request = ++entryGeneration
        launching = true
        recentLoading = !automatic
        updateEntry()
        recentEntry.load(
            { components ->
                if (!isActive || request != entryGeneration) return@load
                persistence.enterRecent(
                    components, automatic,
                    { _ -> if (isActive && request == entryGeneration) startStage() },
                    { message -> if (request == entryGeneration) recentFailed(message) },
                )
            },
            { message ->
                if (request != entryGeneration) return@load
                if (automatic) startStage() else recentFailed(message)
            },
        )
    }

    private fun recentFailed(message: String) {
        launching = false
        recentLoading = false
        routingStage = false
        entryRoute.stayHome()
        if (isActive) {
            toast(message)
            reloadLibrary()
            updateEntry()
        }
    }

    private fun openShortcutWorkspace() {
        val id = shortcutId
        if (!authorized || !workspaceLoaded || !isActive || shortcutLoaded || id == null || launching) return
        shortcutLoaded = true
        openWorkspace(id)
    }

    private fun startStage() {
        if (!isActive) {
            launching = false
            return
        }
        entryRoute.stayHome()
        routingStage = true
        render()
        send(HomeEffect.OpenStage)
    }

    private fun showLibrary(generation: Int, loaded: WorkspaceLibrary) {
        if (!isActive || generation != loadGeneration) return
        library = loaded
        errorMessage = null
        workspaceLoaded = true
        updateEntry()
        assetLoader.load(loaded) { resolved ->
            if (!closed) {
                assets = resolved
                render()
            }
        }
    }

    /** Re-evaluates everything after any input changed, and enters the stage when all conditions are met. */
    private fun updateEntry() {
        render()
        val entryReady = authorized && !root.snapshot().busy
        if (entryReady && workspaceLoaded && !launching) openShortcutWorkspace()
        if (entryRoute.take(isActive, entryReady, workspaceLoaded, launching, shortcutId != null)) {
            routingStage = true
            enterWorkspace()
        }
    }

    // endregion

    // region Automatic activation on launch

    private fun armAutoEntryFallback() {
        autoEntryFallback = false
        waitingForShizukuAtFallback = false
        cancelAutoEntryFallback()
        mainHandler.postDelayed(tryAutoShizuku, 1050)
        mainHandler.postDelayed(autoEntryTimeout, 1500)
    }

    private fun cancelAutoEntryFallback() {
        mainHandler.removeCallbacks(tryAutoShizuku)
        mainHandler.removeCallbacks(autoEntryTimeout)
    }

    private fun storedActivationMethod(): String? = wirelessPreferences().getString("method", null)

    private fun wirelessNeedsPairing(): Boolean =
        wirelessPreferences().getString("last_error_type", null) == "AdbPairingRequiredException"

    /**
     * The wireless transport can be switched off behind our back (Honor/Huawei especially turn it
     * off when their charging-mode ADB switches change). Say it once instead of retrying a port that
     * cannot answer; unknown values are not treated as disabled.
     */
    private fun wirelessReady(): Boolean {
        if (wirelessNeedsPairing()) return false
        val state = AdbDebugState.read(getApplication())
        if (state.wireless != 0) {
            wirelessHintShown = false
            return true
        }
        if (!wirelessHintShown) {
            wirelessHintShown = true
            toast(state.connectionHint())
        }
        return false
    }

    private fun wirelessPreferences() =
        getApplication<Application>().getSharedPreferences("wireless_activation", Context.MODE_PRIVATE)

    private fun scheduleRecovery() {
        if (!isActive || closed) return
        val delay = recovery.nextDelayMs()
        if (delay < 0) return
        mainHandler.removeCallbacks(recoverActivation)
        mainHandler.postDelayed(recoverActivation, delay)
    }

    private fun onRootChanged(state: RootActivation.Snapshot) {
        if (!isActive) return
        if (entryRoute.pending() && state.automatic && !state.busy) {
            autoEntryFallback = true
            if (!ActivationHost.ready()) toast(state.message)
        }
        updateEntry()
    }

    private fun onShizukuChanged() {
        if (!isActive) return
        if (waitingForShizukuAtFallback && !shizuku.isActivating()) {
            waitingForShizukuAtFallback = false
            if (entryRoute.pending() && root.activateAutomatically()) return
        }
        updateEntry()
    }

    // endregion

    // region UI state

    private fun render() {
        val pending = entryRoute.pending()
        val waitingRoot = pending && root.snapshot().busy
        val waitingShizuku = pending && shizuku.isActivating()
        _uiState.value = HomeUiState(
            routing = EntryPresentation.hideHome(
                pending, autoEntryFallback, routingStage, BridgeState.service() != null, waitingRoot || waitingShizuku,
            ),
            waitingRoot = waitingRoot,
            waitingShizuku = waitingShizuku,
            authorized = authorized,
            workspaceLoaded = workspaceLoaded,
            launching = launching,
            recentLoading = recentLoading,
            shizukuQuickLabel = shizukuQuickLabel(),
            library = library,
            assets = assets,
            error = errorMessage,
        )
    }

    private fun shizukuQuickLabel(): String? {
        if (authorized || launching || shizuku.isActivating()) return null
        return when (shizuku.state()) {
            ShizukuActivation.State.NEEDS_PERMISSION -> "Shizuku 授权激活"
            ShizukuActivation.State.READY -> "使用 Shizuku 激活"
            else -> null
        }
    }

    // endregion

    private fun toast(text: String) = send(HomeEffect.ShowToast(text))

    private fun send(effect: HomeEffect) {
        _effects.trySend(effect)
    }
}
