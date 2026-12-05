package cn.paperfly.workbench

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import cn.paperfly.workbench.activation.RootActivation
import cn.paperfly.workbench.activation.ShizukuActivation
import cn.paperfly.workbench.activation.WirelessActivationActivity
import cn.paperfly.workbench.data.WorkspacePersistence
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.update.UpdateClient

/** A short entry screen. App selection and window management happen inside the workbench. */
class MainActivity : Activity() {
    private var route: EntryRoute? = null
    private var controller: WorkbenchController? = null
    private var home: HomeScreen? = null
    private var entryLoading: View? = null
    private var entryStatus: TextView? = null
    private var cancelRoot: View? = null
    private var rootActivation: RootActivation? = null
    private var shizukuActivation: ShizukuActivation? = null
    private var recentLoading = false
    private val recentEntry = RecentEntry()
    private var library: WorkspaceLibrary? = null
    private var activeDialog: Dialog? = null
    private var active = false
    private var launching = false
    private var routingStage = false
    private var autoEntryFallback = false
    private var waitingForShizukuAtFallback = false
    private var loadGeneration = 0
    private var entryGeneration = 0
    private var authorized = false
    private var workspaceLoaded = false
    private var shortcutLoaded = false
    private var resumingRetained = false
    private var shortcutId: String? = null
    private val main = Handler(Looper.getMainLooper())
    private val rootChanged = RootActivation.Listener { onRootChanged(it) }
    private val shizukuChanged = Runnable { onShizukuChanged() }
    private val tryAutoShizuku = Runnable {
        if (active && route!!.pending() && !ActivationHost.ready()) {
            shizukuActivation?.activateAutomatically()
        }
    }
    private val autoEntryTimeout = Runnable {
        tryAutoShizuku.run()
        autoEntryFallback = true
        waitingForShizukuAtFallback = shizukuActivation?.isActivating() == true
        if (active && route!!.pending() && !waitingForShizukuAtFallback &&
            rootActivation?.activateAutomatically() == true
        ) {
            return@Runnable
        }
        home?.let { renderEntry() }
    }

    private fun armAutoEntryFallback() {
        autoEntryFallback = false
        waitingForShizukuAtFallback = false
        cancelAutoEntryFallback()
        main.postDelayed(tryAutoShizuku, 1050)
        main.postDelayed(autoEntryTimeout, 1500)
    }

    private fun cancelAutoEntryFallback() {
        main.removeCallbacks(tryAutoShizuku)
        main.removeCallbacks(autoEntryTimeout)
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        shortcutId = intent.getStringExtra(WorkspaceShortcuts.EXTRA_ID)
        val showHome = intent.getBooleanExtra(EXTRA_SHOW_HOME, false)
        if (saved == null && !showHome && shortcutId == null && StageActivity.resumeRetained(this)) {
            resumingRetained = true
            finish()
            return
        }
        route = EntryRoute(if (saved == null) !showHome else saved.getBoolean("auto_entry"))
        rootActivation = RootActivation.get(this)
        shizukuActivation = ShizukuActivation.get(this)
        try {
            Activation.writeScript(this)
        } catch (error: Exception) {
            Toast.makeText(this, "激活脚本未生成，请重开 App 重试", Toast.LENGTH_LONG).show()
        }
        val paper = HomeScreen.paperColor(this)
        window.statusBarColor = paper
        window.navigationBarColor = paper
        home = HomeScreen(this, object : HomeScreen.Actions {
            override fun resume() = enterWorkspace()
            override fun recent() = enterRecent(false)
            override fun open(id: String) = openSet(id)
            override fun create() = createSet()
            override fun manage() = manageSets()
            override fun activate() = openActivation()
            override fun help() = helpPanel()
            override fun retry() = reloadLibrary()
        })
        val entry = FrameLayout(this)
        entry.setBackgroundColor(paper)
        entry.addView(home, FrameLayout.LayoutParams(-1, -1))
        val opening = WorkbenchUi.text(this, getString(R.string.home_entering_workspace), 18, HomeScreen.inkColor(this))
        opening.gravity = Gravity.CENTER
        val icon: Drawable = getDrawable(R.drawable.ic_workbench)!!
        val iconSize = WorkbenchUi.dp(this, 48f)
        icon.setBounds(0, 0, iconSize, iconSize)
        opening.setCompoundDrawables(null, icon, null, null)
        opening.compoundDrawablePadding = WorkbenchUi.dp(this, 14f)
        opening.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        entryStatus = opening
        val loading = LinearLayout(this)
        loading.orientation = LinearLayout.VERTICAL
        loading.gravity = Gravity.CENTER
        loading.addView(opening, LinearLayout.LayoutParams(-2, -2))
        val cancel = WorkbenchUi.button(this, "取消激活", false)
        cancel.setOnClickListener { rootActivation?.cancel() }
        val cancelParams = LinearLayout.LayoutParams(-2, -2)
        cancelParams.topMargin = WorkbenchUi.dp(this, 14f)
        loading.addView(cancel, cancelParams)
        cancelRoot = cancel
        entryLoading = loading
        entry.addView(entryLoading, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        renderEntry()
        setContentView(entry)
        val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(
            if (HomeScreen.isDark(this)) 0 else lightMask, lightMask,
        )
        controller = WorkbenchController(this, object : WorkbenchController.Listener {
            override fun onStatus(message: String, ready: Boolean) {
                authorized = ready
                updateEnter()
            }

            override fun onResult(title: String, detail: String) {
                AlertDialog.Builder(this@MainActivity).setTitle(title).setMessage(detail)
                    .setPositiveButton("完成", null).show()
            }
        })
    }

    private fun enterWorkspace() {
        if (!active || !authorized || !workspaceLoaded || launching) return
        route!!.stayHome()
        if (library!!.shouldAutoImportRecentApps()) {
            enterRecent(true)
        } else {
            launching = true
            updateEnter()
            startStage()
        }
    }

    private fun renderEntry() {
        val root = rootActivation!!.snapshot()
        val waitingRoot = route!!.pending() && root.busy
        val waitingShizuku = route!!.pending() && shizukuActivation?.isActivating() == true
        val routing = EntryPresentation.hideHome(
            route!!.pending(), autoEntryFallback, routingStage,
            BridgeState.service() != null, waitingRoot || waitingShizuku,
        )
        entryStatus?.setText(
            when {
                waitingRoot -> R.string.home_root_activating
                waitingShizuku -> R.string.home_shizuku_activating
                else -> R.string.home_entering_workspace
            },
        )
        cancelRoot?.visibility = if (waitingRoot) View.VISIBLE else View.GONE
        home?.visibility = if (routing) View.INVISIBLE else View.VISIBLE
        entryLoading?.visibility = if (routing) View.VISIBLE else View.GONE
    }

    private fun onRootChanged(state: RootActivation.Snapshot) {
        if (!active || isFinishing || isDestroyed) return
        if (route!!.pending() && state.automatic && !state.busy) {
            autoEntryFallback = true
            if (!ActivationHost.ready()) Toast.makeText(this, state.message, Toast.LENGTH_LONG).show()
        }
        updateEnter()
    }

    private fun onShizukuChanged() {
        if (!active || isFinishing || isDestroyed) return
        if (waitingForShizukuAtFallback && shizukuActivation?.isActivating() != true) {
            waitingForShizukuAtFallback = false
            if (route!!.pending() && rootActivation?.activateAutomatically() == true) return
        }
        updateEnter()
    }

    private fun tryShortcut() {
        if (!authorized || !workspaceLoaded || !active || shortcutLoaded || shortcutId == null || launching) return
        shortcutLoaded = true
        openSet(shortcutId!!)
    }

    private fun enterRecent(automatic: Boolean) {
        if (!active || launching || !authorized || !workspaceLoaded) return
        val request = ++entryGeneration
        launching = true
        recentLoading = !automatic
        updateEnter()
        recentEntry.load(
            { components ->
                if (!active || isFinishing || isDestroyed || request != entryGeneration) return@load
                WorkspacePersistence.get(this).enterRecent(
                    components, automatic,
                    { _ ->
                        if (active && !isFinishing && !isDestroyed && request == entryGeneration) startStage()
                    },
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
        route!!.stayHome()
        if (active) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            reloadLibrary()
            updateEnter()
        }
    }

    private fun openSet(id: String) {
        if (!active || launching || !workspaceLoaded || !authorized) return
        launching = true
        updateEnter()
        StageActivity.closeForLaunch()
        WorkspacePersistence.get(this).activate(
            id,
            { _ ->
                if (!active || isFinishing || isDestroyed) {
                    launching = false
                    return@activate
                }
                startStage()
            },
            { message ->
                launching = false
                shortcutId = null
                if (active) {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                    reloadLibrary()
                }
            },
        )
    }

    private fun startStage() {
        if (!active || isFinishing || isDestroyed) {
            launching = false
            return
        }
        route!!.stayHome()
        routingStage = true
        renderEntry()
        activeDialog?.let { if (it.isShowing) it.dismiss() }
        startActivity(Intent(this, StageActivity::class.java))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        entryGeneration++
        recentEntry.cancel()
        shortcutId = intent.getStringExtra(WorkspaceShortcuts.EXTRA_ID)
        if (!intent.getBooleanExtra(EXTRA_SHOW_HOME, false) && shortcutId == null &&
            StageActivity.resumeRetained(this)
        ) {
            resumingRetained = true
            return
        }
        resumingRetained = false
        route!!.launch(intent.getBooleanExtra(EXTRA_SHOW_HOME, false))
        armAutoEntryFallback()
        shortcutLoaded = false
        launching = false
        recentLoading = false
        routingStage = false
        workspaceLoaded = false
        StageActivity.closeForLaunch()
        renderEntry()
        reloadLibrary()
        controller?.refresh()
    }

    override fun onStart() {
        super.onStart()
        if (resumingRetained) {
            resumingRetained = false
            active = true
            return
        }
        rootActivation?.observe(rootChanged)
        shizukuActivation?.addListener(shizukuChanged)
        armAutoEntryFallback()
        active = true
        launching = false
        recentLoading = false
        routingStage = false
        workspaceLoaded = false
        updateEnter()
        controller?.refresh()
        reloadLibrary()
    }

    private fun reloadLibrary() {
        val generation = ++loadGeneration
        WorkspacePersistence.get(this).library(
            { loaded -> showLibrary(generation, loaded) },
            { message ->
                if (active && !isFinishing && !isDestroyed && generation == loadGeneration) {
                    route!!.stayHome()
                    home?.error(message)
                    workspaceLoaded = false
                    updateEnter()
                }
            },
        )
    }

    private fun showLibrary(generation: Int, loaded: WorkspaceLibrary) {
        if (!active || isFinishing || isDestroyed || generation != loadGeneration) return
        library = loaded
        home?.library(loaded)
        workspaceLoaded = true
        updateEnter()
    }

    private fun setAutoImportRecentApps(enabled: Boolean) {
        val generation = ++loadGeneration
        workspaceLoaded = false
        updateEnter()
        WorkspacePersistence.get(this).setAutoImportRecentApps(
            enabled,
            { loaded -> showLibrary(generation, loaded) },
            { message ->
                if (!active || isFinishing || isDestroyed || generation != loadGeneration) return@setAutoImportRecentApps
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                reloadLibrary()
            },
        )
    }

    private fun createSet() {
        library?.let { ApplicationSetEditor(this, it.current.style, { dialog -> showDialog(dialog) }, { reloadLibrary() }).display() }
    }

    private fun manageSets() {
        val current = library ?: return
        WorkspaceManager(this, current.current, { dialog -> showDialog(dialog) }) { definition ->
            if (!active) return@WorkspaceManager
            if (authorized) {
                launching = true
                updateEnter()
                startStage()
            } else {
                reloadLibrary()
                Toast.makeText(this, "已选择应用组合，请先完成激活", Toast.LENGTH_LONG).show()
            }
        }.display()
    }

    private fun showDialog(dialog: Dialog) {
        activeDialog = dialog
        dialog.setOnDismissListener {
            if (activeDialog === dialog) {
                activeDialog = null
                if (active && !launching) reloadLibrary()
            }
        }
        dialog.show()
    }

    private fun updateEnter() {
        renderEntry()
        home?.state(authorized, workspaceLoaded, launching, recentLoading)
        val entryReady = authorized && rootActivation?.snapshot()?.busy == false
        if (entryReady && workspaceLoaded && !launching) tryShortcut()
        if (route!!.take(active, entryReady, workspaceLoaded, launching, shortcutId != null)) {
            routingStage = true
            enterWorkspace()
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean("auto_entry", route!!.pending())
    }

    override fun onConfigurationChanged(config: Configuration) {
        super.onConfigurationChanged(config)
        home?.requestLayout()
        (activeDialog as? AppPanel)?.configurationChanged()
        (activeDialog as? WorkbenchDialog)?.fit()
    }

    private fun openActivation() {
        startActivity(Intent(this, WirelessActivationActivity::class.java))
    }

    private fun helpPanel() {
        val dialog = WorkbenchDialog(this, "帮助与设置", "开放工作台 · " + BuildConfig.VERSION_NAME, 400)
        if (workspaceLoaded) {
            val enabled = library!!.autoImportRecentApps
            dialog.switchRow(
                WorkbenchIcon.Kind.APPS, getString(R.string.home_auto_import_recent),
                getString(R.string.home_auto_import_recent_detail), enabled,
            ) { setAutoImportRecentApps(!enabled) }
        }
        val updateSource = if (UpdateClient.usesGitHub()) "从 GitHub 检查并安装新版本" else "从 NAS 检查并安装新版本"
        dialog.row(WorkbenchIcon.Kind.NEXT, "软件更新", updateSource, true, false) {
            dialog.dismiss()
            startActivity(Intent(this, SoftwareUpdateActivity::class.java))
        }
        dialog.row(
            WorkbenchIcon.Kind.CHECK, if (authorized) "连接状态" else "激活工作台",
            if (authorized) "已连接，可查看激活设置" else "在这台平板上完成，无需电脑", true, false,
        ) { openActivation() }
        dialog.row(WorkbenchIcon.Kind.SHORTCUT, "USB 激活说明", "使用电脑连接平板激活", true, false) { activation() }
        dialog.divider()
        dialog.row(WorkbenchIcon.Kind.MEMORY, "诊断记录", "查看最近的窗口运行情况", true, false) { report() }
        showDialog(dialog)
    }

    override fun onStop() {
        active = false
        entryGeneration++
        cancelAutoEntryFallback()
        rootActivation?.unobserve(rootChanged)
        shizukuActivation?.removeListener(shizukuChanged)
        recentEntry.cancel()
        super.onStop()
    }

    private fun activation() {
        AlertDialog.Builder(this).setTitle("USB 激活一次")
            .setMessage(
                "1. 平板开启 USB 调试，连接电脑并允许调试。\n2. 在电脑运行随安装包提供的激活脚本，或运行：\n\n" +
                    Activation.COMMAND + "\n\n显示已激活后即可拔线使用。设备重启、更新 APK 或服务被系统终止后，需要再次激活。",
            )
            .setPositiveButton("检查激活") { _, _ -> controller?.refresh() }
            .setNeutralButton("复制命令") { _, _ ->
                getSystemService(ClipboardManager::class.java).setPrimaryClip(
                    ClipData.newPlainText("USB 激活", Activation.COMMAND),
                )
            }.show()
    }

    private fun report() {
        val details = getSharedPreferences("workspace", MODE_PRIVATE)
            .getString("last_stage_report", "尚无窗口记录。")
        AlertDialog.Builder(this).setTitle("最近的窗口记录").setMessage(details)
            .setPositiveButton("完成", null)
            .setNeutralButton("设备诊断") { _, _ -> controller?.diagnose() }.show()
    }

    override fun onDestroy() {
        active = false
        loadGeneration++
        cancelAutoEntryFallback()
        recentEntry.close()
        activeDialog?.dismiss()
        controller?.close()
        home?.close()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SHOW_HOME = "show_workbench_home"
    }
}
