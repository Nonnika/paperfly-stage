package cn.paperfly.workbench

import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import cn.paperfly.workbench.activation.ActivationViewModel
import cn.paperfly.workbench.bridge.Activation
import cn.paperfly.workbench.home.AppPanel
import cn.paperfly.workbench.home.ApplicationSetEditor
import cn.paperfly.workbench.home.HomeEffect
import cn.paperfly.workbench.home.HomeScreen
import cn.paperfly.workbench.home.HomeViewModel
import cn.paperfly.workbench.home.WorkspaceManager
import cn.paperfly.workbench.home.WorkspaceShortcuts
import cn.paperfly.workbench.ui.AppNavigator
import cn.paperfly.workbench.ui.AppRoot
import cn.paperfly.workbench.ui.AppScreen
import cn.paperfly.workbench.ui.FlatWorkbenchTheme
import cn.paperfly.workbench.ui.HomeActions
import cn.paperfly.workbench.ui.HomeEntryRoot
import cn.paperfly.workbench.ui.WorkbenchDialog
import cn.paperfly.workbench.ui.WorkbenchIcon
import cn.paperfly.workbench.update.SoftwareUpdateViewModel
import cn.paperfly.workbench.update.UpdateClient
import kotlinx.coroutines.launch

/**
 * The app's only entry Activity. It hosts every screen (home, activation wizard, software update) through
 * [AppNavigator] and keeps just the Android-specific work: window setup, dialogs and starting the stage.
 * All decisions live in the ViewModels.
 */
class MainActivity : ComponentActivity() {
    private val navigator: AppNavigator by viewModels()
    private val homeViewModel: HomeViewModel by viewModels()
    private val activationViewModel: ActivationViewModel by viewModels()
    private val updateViewModel: SoftwareUpdateViewModel by viewModels()

    private var activeDialog: Dialog? = null

    /** The retained stage was brought back to the front; the home entry sequence must not run. */
    private var resumingRetained = false

    // region Lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shortcutId = intent.getStringExtra(WorkspaceShortcuts.EXTRA_ID)
        val opensActivation = intent.getBooleanExtra(EXTRA_OPEN_ACTIVATION, false)
        val showHome = intent.getBooleanExtra(EXTRA_SHOW_HOME, false) || opensActivation
        if (savedInstanceState == null && !showHome && shortcutId == null && StageActivity.resumeRetained(this)) {
            resumingRetained = true
            finish()
            return
        }
        homeViewModel.initialize(autoEnter = savedInstanceState == null && !showHome, shortcutId = shortcutId)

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
    }

    override fun onStop() {
        homeViewModel.onStop()
        super.onStop()
    }

    override fun onDestroy() {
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
        val showHome = intent.getBooleanExtra(EXTRA_SHOW_HOME, false)
        val shortcutId = intent.getStringExtra(WorkspaceShortcuts.EXTRA_ID)
        if (!showHome && shortcutId == null && StageActivity.resumeRetained(this)) {
            homeViewModel.cancelPendingEntry()
            resumingRetained = true
            return
        }
        resumingRetained = false
        navigator.back()
        homeViewModel.restartEntry(showHome, shortcutId)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) && !homeViewModel.isActive) {
            homeViewModel.onStart(skipEntry = false)
        }
    }

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        applySystemBars()
        (activeDialog as? AppPanel)?.configurationChanged()
        (activeDialog as? WorkbenchDialog)?.fit()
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

    private fun openStage() {
        activeDialog?.let { if (it.isShowing) it.dismiss() }
        startActivity(Intent(this, StageActivity::class.java))
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, android.R.anim.fade_in, android.R.anim.fade_out)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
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
        WorkspaceManager(this, library.current, ::showDialog) { homeViewModel.onWorkspaceChosen() }.display()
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

    private fun applySystemBars() {
        val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val paper = if (dark) 0xff0f172a.toInt() else HomeScreen.PAPER
        window.statusBarColor = paper
        window.navigationBarColor = paper
        val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (dark) 0 else lightMask, lightMask)
    }

    // endregion

    companion object {
        const val EXTRA_SHOW_HOME = "show_workbench_home"
        const val EXTRA_OPEN_ACTIVATION = "open_activation_wizard"
    }
}
