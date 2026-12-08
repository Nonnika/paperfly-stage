package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.Dialog
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import cn.paperfly.workbench.activation.viewmodel.ActivationViewModel
import cn.paperfly.workbench.bridge.Activation
import cn.paperfly.workbench.home.ui.AppPickerDialog
import cn.paperfly.workbench.home.ui.ApplicationSetEditor
import cn.paperfly.workbench.home.ui.HomeActions
import cn.paperfly.workbench.home.ui.HomeEntryRoot
import cn.paperfly.workbench.home.ui.WorkspaceManagerDialog
import cn.paperfly.workbench.home.viewmodel.HomeEffect
import cn.paperfly.workbench.home.viewmodel.HomeViewModel
import cn.paperfly.workbench.navigation.AppNavigator
import cn.paperfly.workbench.navigation.AppRoot
import cn.paperfly.workbench.navigation.AppScreen
import cn.paperfly.workbench.stage.StageImagePicker
import cn.paperfly.workbench.stage.StageScreen
import cn.paperfly.workbench.stage.StageScreenHost
import cn.paperfly.workbench.stage.WorkspaceShortcuts
import cn.paperfly.workbench.ui.FlatWorkbenchTheme
import cn.paperfly.workbench.ui.HomePaper
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.update.UpdateClient
import cn.paperfly.workbench.update.viewmodel.SoftwareUpdateViewModel
import kotlinx.coroutines.launch

/**
 * The app's only Activity. It hosts the home screen, the workbench scene, the activation wizard and
 * the software update page, and keeps just the Android-specific work: window setup, dialogs, system
 * bars and routing. All decisions live in the ViewModels and in [StageScreen].
 */
class MainActivity : ComponentActivity(), StageScreenHost {
    private val navigator: AppNavigator by viewModels()
    private val homeViewModel: HomeViewModel by viewModels()
    private val activationViewModel: ActivationViewModel by viewModels()
    private val updateViewModel: SoftwareUpdateViewModel by viewModels()

    private val main = Handler(Looper.getMainLooper())
    private var activeDialog: Dialog? = null
    private var stage: StageScreen? = null
    private var stageContainer: FrameLayout? = null
    /**
     * Registered eagerly at Activity creation.
     *
     * ActivityResult contracts must be registered before the Activity reaches STARTED, but the scene
     * they feed is only created when the user enters the workbench.
     */
    private lateinit var backgroundPicker: StageImagePicker

    /** The retained scene was brought back to the front; the home entry sequence must not run. */
    private var resumingRetained = false

    // region Lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        backgroundPicker = StageImagePicker(this) { result, data -> stage?.onBackgroundImagePicked(result, data) }
        val shortcutId = intent.getStringExtra(WorkspaceShortcuts.EXTRA_ID)
        val opensActivation = intent.getBooleanExtra(EXTRA_OPEN_ACTIVATION, false)
        val showHome = intent.getBooleanExtra(EXTRA_SHOW_HOME, false) || opensActivation
        val retainedStage = savedInstanceState == null && !showHome && shortcutId == null && StageScreen.isRetained()
        homeViewModel.initialize(autoEnter = savedInstanceState == null && !showHome && !retainedStage, shortcutId = shortcutId)

        setContent {
            FlatWorkbenchTheme {
                val homeState by homeViewModel.uiState.collectAsState()
                AppRoot(
                    navigator = navigator,
                    updateViewModel = updateViewModel,
                    activationViewModel = activationViewModel,
                    onCloseSubScreen = ::closeSubScreen,
                    onLeaveActivation = ::leaveActivation,
                ) {
                    HomeEntryRoot(state = homeState, actions = homeActions)
                }
            }
        }
        applySystemBars()
        lifecycleScope.launch { homeViewModel.effects.collect(::handleHomeEffect) }
        if (opensActivation && savedInstanceState == null) openActivation(returnAfterActivation = true)
        if (!opensActivation && StageLaunchHook.shouldOpenStage(intent)) openStage()
    }

    override fun onStart() {
        super.onStart()
        val skipEntry = resumingRetained
        resumingRetained = false
        if (skipEntry) {
            homeViewModel.onStart(skipEntry = true)
        } else if (navigator.current == AppScreen.Home) {
            homeViewModel.onStart(skipEntry = false)
        }
        stage?.let { if (!it.ending) it.onHostStart() }
    }

    override fun onResume() {
        super.onResume()
        registerQuickSettingsTile()
        stage?.let { if (!it.ending) it.onHostResume() }
    }

    /**
     * Asks the system to place the workbench tile in the Quick Settings panel (the software control
     * centre). One request per install: the system remembers a denial and stops prompting.
     */
    private fun registerQuickSettingsTile() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val prefs = getSharedPreferences("workspace", MODE_PRIVATE)
        if (prefs.getBoolean(KEY_TILE_REQUESTED, false)) return
        val manager = getSystemService(StatusBarManager::class.java) ?: return
        prefs.edit().putBoolean(KEY_TILE_REQUESTED, true).apply()
        runCatching {
            manager.requestAddTileService(
                ComponentName(this, WorkbenchTileService::class.java),
                "开放工作台",
                Icon.createWithResource(this, R.drawable.ic_workbench),
                mainExecutor,
                java.util.function.Consumer { },
            )
        }.onFailure { prefs.edit().putBoolean(KEY_TILE_REQUESTED, false).apply() }
    }

    override fun onPause() {
        stage?.let { it.onHostPause() }
        super.onPause()
    }

    override fun onStop() {
        stage?.let { it.onHostStop() }
        homeViewModel.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        stage?.detach()
        stage = null
        activeDialog?.dismiss()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_ACTIVATION, false)) {
            // Tapped the pairing notification: just show the wizard, leave the home entry flow alone.
            if (navigator.current == AppScreen.Activation) {
                activationViewModel.keepReturningAfterActivation()
            } else {
                openActivation(returnAfterActivation = true)
            }
            return
        }
        if (StageLaunchHook.shouldOpenStage(intent)) {
            openStage()
            return
        }
        val showHome = intent.getBooleanExtra(EXTRA_SHOW_HOME, false)
        val shortcutId = intent.getStringExtra(WorkspaceShortcuts.EXTRA_ID)
        if (!showHome && shortcutId == null && StageScreen.isRetained() && navigator.current == AppScreen.Stage) {
            // Already showing the retained workbench: nothing to restart.
            return
        }
        navigator.back()
        homeViewModel.restartEntry(showHome, shortcutId)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && !homeViewModel.isActive) {
            homeViewModel.onStart(skipEntry = false)
        }
    }

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        if (navigator.current == AppScreen.Home) applySystemBars()
        (activeDialog as? AppPickerDialog)?.configurationChanged()
        (activeDialog as? WorkbenchDialog)?.fit()
        stage?.onHostConfigurationChanged()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (navigator.current == AppScreen.Stage) {
            // The scene owns its own back gesture (rail step, split cancel, …).
            stage?.requestSystemBack()
            return
        }
        super.onBackPressed()
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val scene = stage
        if (scene != null && navigator.current == AppScreen.Stage && scene.dispatchKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    // endregion

    // region Navigation

    private val homeActions = object : HomeActions {
        override fun resume() = homeViewModel.enterWorkspace()
        override fun recent() = homeViewModel.enterRecentApps()
        override fun open(id: String) = homeViewModel.openWorkspace(id)
        override fun create() = showCreateWorkspace()
        override fun manage() = showWorkspaceManager()
        override fun activate() = openActivation()
        override fun shizukuQuickActivate() = homeViewModel.shizukuQuickActivate()
        override fun help() = showHelp()
        override fun retry() = homeViewModel.reloadLibrary()
        override fun cancelRoot() = homeViewModel.cancelRoot()
    }

    private fun openActivation(returnAfterActivation: Boolean = false) {
        homeViewModel.onStop()
        activationViewModel.begin(returnAfterActivation)
        navigator.open(AppScreen.Activation)
    }

    private fun openSoftwareUpdate() {
        homeViewModel.onStop()
        updateViewModel.onScreenOpened()
        navigator.open(AppScreen.SoftwareUpdate)
    }

    /** Back from a simple sub-screen: show home again as if the app had just come to the foreground. */
    private fun closeSubScreen() {
        navigator.back()
        homeViewModel.onStart(skipEntry = false)
    }

    /** The activation wizard finished: go home, and continue into the workbench if it was connected. */
    private fun leaveActivation(enterWorkbench: Boolean) {
        navigator.back()
        homeViewModel.restartEntry(showHome = !enterWorkbench, shortcutId = null)
        homeViewModel.onStart(skipEntry = false)
    }

    private fun handleHomeEffect(effect: HomeEffect) {
        when (effect) {
            is HomeEffect.ShowToast -> Toast.makeText(this, effect.text, Toast.LENGTH_LONG).show()
            is HomeEffect.ShowResult -> AlertDialog.Builder(this).setTitle(effect.title).setMessage(effect.detail)
                .setPositiveButton("完成", null).show()
            HomeEffect.OpenStage -> openStage()
        }
    }

    /** Shows the workbench scene in place of the home screen, keeping every sibling view alive. */
    private fun openStage() {
        activeDialog?.let { if (it.isShowing) it.dismiss() }
        val existing = stage
        val scene = if (existing != null && existing.isAlive) existing else createStage()
        stage = scene
        stageContainer?.visibility = FrameLayout.VISIBLE
        setHomeInteractionEnabled(false)
        scene.start()
        navigator.open(AppScreen.Stage)
        applyStageSystemBars()
    }

    private fun createStage(): StageScreen {
        // A finished scene cannot be revived; drop it before building the replacement.
        stage?.let { old ->
            old.detach()
            stageContainer?.removeView(old)
        }
        stageContainer?.let { removeViewFromContent(it) }
        val container = FrameLayout(this).also {
            it.layoutParams = FrameLayout.LayoutParams(-1, -1)
            stageContainer = it
        }
        val scene = StageScreen(this)
        scene.screenHost = this
        scene.attach(null)
        container.addView(scene, FrameLayout.LayoutParams(-1, -1))
        // Host the scene in the Activity's own content frame, *below* the Compose view, so the
        // home screen keeps drawing its fade-out while the workbench takes over.
        val content = findViewById<android.view.ViewGroup>(android.R.id.content)
        content.addView(container, 0, FrameLayout.LayoutParams(-1, -1))
        applyStageSystemBars()
        return scene
    }

    /** Hides the retained scene when the user returns to Home; the live windows stay parked. */
    private fun hideStage() {
        stageContainer?.visibility = FrameLayout.GONE
        applySystemBars()
    }

    /** Removes a previously added stage container from the Activity's content view. */
    private fun removeViewFromContent(view: FrameLayout) {
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        stageContainer = null
    }

    /** The Compose home stays mounted underneath; it must not receive input while the scene runs. */
    private fun setHomeInteractionEnabled(enabled: Boolean) {
        val content = findViewById<android.view.ViewGroup>(android.R.id.content)
        for (index in 0 until content.childCount) {
            val child = content.getChildAt(index)
            if (child !== stageContainer) child.isEnabled = enabled
        }
    }

    // endregion

    // region StageScreenHost

    /** The scene ended by itself (helper lost, configuration rejected, user exited from the menu). */
    override fun onStageLeave() {
        restoreHostWindow()
        setHomeInteractionEnabled(true)
        hideStage()
        navigator.back()
        homeViewModel.restartEntry(showHome = true, shortcutId = null)
        homeViewModel.onStart(skipEntry = false)
    }

    override fun onStageBackgroundImagePick(intent: Intent) {
        backgroundPicker.launch(intent)
    }

    override fun onStageToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    // endregion

    // region Dialogs

    private fun showDialog(dialog: Dialog) {
        activeDialog = dialog
        dialog.setOnDismissListener {
            if (activeDialog === dialog) {
                activeDialog = null
                homeViewModel.onDialogDismissed()
            }
        }
        dialog.show()
    }

    private fun showCreateWorkspace() {
        val library = homeViewModel.library ?: return
        ApplicationSetEditor(this, library.current.style, ::showDialog) { homeViewModel.reloadLibrary() }.display()
    }

    private fun showWorkspaceManager() {
        val library = homeViewModel.library ?: return
        WorkspaceManagerDialog(this, library.current, ::showDialog) { homeViewModel.onWorkspaceChosen() }.display()
    }

    private fun showHelp() {
        val dialog = WorkbenchDialog(this, "帮助与设置", "开放工作台 · " + BuildConfig.VERSION_NAME, 400)
        val library = homeViewModel.library
        if (library != null) {
            val enabled = library.autoImportRecentApps
            dialog.switchRow(
                WorkbenchIcon.Kind.APPS, getString(R.string.home_auto_import_recent),
                getString(R.string.home_auto_import_recent_detail), enabled,
            ) { homeViewModel.setAutoImportRecentApps(!enabled) }
        }
        val authorized = homeViewModel.isAuthorized
        val updateSource = if (UpdateClient.usesGitHub()) "从 GitHub 检查并安装新版本" else "从 NAS 检查并安装新版本"
        dialog.row(WorkbenchIcon.Kind.NEXT, "软件更新", updateSource, true, false) {
            dialog.dismiss()
            openSoftwareUpdate()
        }
        dialog.row(
            WorkbenchIcon.Kind.CHECK, if (authorized) "连接状态" else "激活工作台",
            if (authorized) "已连接，可查看激活设置" else "在这台平板上完成，无需电脑", true, false,
        ) { openActivation() }
        dialog.row(WorkbenchIcon.Kind.SHORTCUT, "USB 激活说明", "使用电脑连接平板激活", true, false) { showUsbActivationGuide() }
        dialog.divider()
        dialog.row(WorkbenchIcon.Kind.MEMORY, "诊断记录", "查看最近的窗口运行情况", true, false) { showDiagnostics() }
        showDialog(dialog)
    }

    private fun showUsbActivationGuide() {
        AlertDialog.Builder(this).setTitle("USB 激活一次")
            .setMessage(
                "1. 平板开启 USB 调试，连接电脑并允许调试。\n2. 在电脑运行随安装包提供的激活脚本，或运行：\n\n" +
                    Activation.COMMAND + "\n\n显示已激活后即可拔线使用。设备重启、更新 APK 或服务被系统终止后，需要再次激活。",
            )
            .setPositiveButton("检查激活") { _, _ -> homeViewModel.refreshConnection() }
            .setNeutralButton("复制命令") { _, _ ->
                getSystemService(ClipboardManager::class.java).setPrimaryClip(
                    ClipData.newPlainText("USB 激活", Activation.COMMAND),
                )
            }.show()
    }

    private fun showDiagnostics() {
        val details = getSharedPreferences("workspace", MODE_PRIVATE)
            .getString("last_stage_report", "尚无窗口记录。")
        AlertDialog.Builder(this).setTitle("最近的窗口记录").setMessage(details)
            .setPositiveButton("完成", null)
            .setNeutralButton("设备诊断") { _, _ -> homeViewModel.diagnose() }.show()
    }

    // endregion

    // region System bars

    /**
     * The scene needs a chromeless window (transparent bars, no decor fitting, IME layering flags).
     * Everything it changed is restored here so the Compose home screen gets a normal window back.
     */
    private fun restoreHostWindow() {
        window.setDecorFitsSystemWindows(true)
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        window.insetsController?.systemBarsBehavior =
            WindowInsetsController.BEHAVIOR_DEFAULT
        window.insetsController?.show(android.view.WindowInsets.Type.systemBars())
        applySystemBars()
    }

    private fun applySystemBars() {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val paper = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val scheme = if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
            scheme.surface.toArgb()
        } else {
            if (dark) 0xff11131b.toInt() else HomePaper
        }
        window.statusBarColor = paper
        window.navigationBarColor = paper
        val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (dark) 0 else lightMask, lightMask)
    }

    private fun applyStageSystemBars() {
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        window.insetsController?.setSystemBarsAppearance(
            0,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
        )
    }

    // endregion

    companion object {
        const val EXTRA_SHOW_HOME = "show_workbench_home"
        const val EXTRA_OPEN_ACTIVATION = "open_activation_wizard"
        private const val KEY_TILE_REQUESTED = "quick_settings_tile_requested"
    }
}
