package cn.paperfly.workbench.home.ui

import android.app.Activity
import android.app.Dialog
import android.content.ComponentName
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import cn.paperfly.workbench.BuildConfig
import cn.paperfly.workbench.R
import cn.paperfly.workbench.home.data.AppCatalog
import cn.paperfly.workbench.home.data.RecentEntry
import cn.paperfly.workbench.home.domain.AppListOrder
import cn.paperfly.workbench.home.domain.AppPanelGeometry
import cn.paperfly.workbench.stage.UiMotion
import cn.paperfly.workbench.ui.ComposeDialogHost
import cn.paperfly.workbench.ui.FlatWorkbenchTheme
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.Locale
import java.util.function.Consumer
import java.util.function.Supplier
import kotlin.math.max

/** Searchable app library powered by Jetpack Compose with frosted backdrop blur. */
internal class AppPickerDialog @JvmOverloads constructor(
    private val activity: Activity,
    private val host: Host,
    private val confirmSelection: Runnable? = null,
) : Dialog(activity, R.style.AppDrawerTheme) {
    class Item(
        @JvmField val id: Int,
        @JvmField val component: String,
        @JvmField val name: String,
        @JvmField val primary: Boolean,
        @JvmField val ready: Boolean,
        @JvmField val failed: Boolean,
        @JvmField val slot: Int,
        @JvmField val cardCount: Int,
    )

    interface Host {
        fun selected(): List<Item>
        fun add(component: String)
        fun remove(id: Int)
        fun move(id: Int, delta: Int)
        fun select(id: Int)
    }

    private val catalog = AppCatalog.get(activity)
    private val main = Handler(Looper.getMainLooper())
    private val uiState = AppPickerUiState()
    private val gridState = LazyGridState()
    private var iconVersion by mutableIntStateOf(0)
    private val selectedByPackage = HashMap<String, Item>()
    private val applyPending = Runnable { applyDirectoryUpdates() }

    private val observer = object : AppCatalog.Observer {
        override fun directoryChanged(snapshot: AppCatalog.Snapshot) {
            if (snapshot === directory && !orderDirty) return
            pendingDirectory = snapshot
            applyWhenIdle()
        }

        override fun iconChanged(component: String) {
            iconVersion++
        }

        override fun installDatesChanged() {
            if (order == AppListOrder.Mode.INSTALLED) {
                orderDirty = true
                applyWhenIdle()
            }
        }
    }

    private var composeRoot: ComposeView? = null
    private var panelBackground: GradientDrawable? = null
    private var crossWindowBlurListener: Consumer<Boolean>? = null
    private var boundedDim: View? = null
    private val blurredHostViews = ArrayList<View>()
    private var blurAnimator: android.animation.ValueAnimator? = null
    private var legacyRecents: RecentEntry? = null
    private var recentSource: Supplier<List<String>>? = null
    private var recent: List<String> = emptyList()
    private var ordered: List<AppCatalog.Entry> = emptyList()
    private val filtered = ArrayList<AppCatalog.Entry>()
    private var directory: AppCatalog.Snapshot? = null
    private var pendingDirectory: AppCatalog.Snapshot? = null
    private var order = AppListOrder.Mode.NAME
    private var pinning = false
    private var bounded = false
    private var folder = false
    private var observed = false
    private var replacement: String? = null
    private var replacementAny = false
    private var pointerHeld = false
    private var orderDirty = false
    private var lastWidth = 0
    private var lastHeight = 0
    private var shownAt = 0L

    fun forPins(): AppPickerDialog {
        pinning = true
        bounded()
        order = AppListOrder.Mode.NAME
        return this
    }

    fun forWorkbench(recentComponents: Supplier<List<String>>): AppPickerDialog =
        bounded().recentApps(recentComponents)

    fun forFolder(): AppPickerDialog {
        folder = true
        return bounded()
    }

    fun recentApps(recentComponents: Supplier<List<String>>): AppPickerDialog {
        recentSource = recentComponents
        return this
    }

    fun replacing(card: String): AppPickerDialog {
        replacement = card
        return this
    }

    fun replacingAny(): AppPickerDialog {
        replacementAny = true
        return this
    }

    private fun bounded(): AppPickerDialog {
        context.theme.applyStyle(R.style.BoundedAppPickerTheme, true)
        bounded = true
        order = AppListOrder.Mode.RECENT
        return this
    }

    private fun choosing(): Boolean = confirmSelection != null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ComposeDialogHost.attach(this, activity)
        uiState.choosing = choosing()
        uiState.pinning = pinning
        uiState.folder = folder
        uiState.bounded = bounded
        uiState.order = order

        val actions = object : AppPickerActions {
            override fun onDone() {
                if (choosing() && host.selected().isEmpty()) {
                    Toast.makeText(activity, "至少选择一个应用", Toast.LENGTH_SHORT).show()
                    return
                }
                dismiss()
                if (choosing()) confirmSelection?.run()
            }

            override fun onSearchChange(query: String) {
                uiState.searchQuery = query
                filter()
            }

            override fun onOrderChange(mode: AppListOrder.Mode) = selectOrder(mode)

            override fun onTapApp(entry: AppCatalog.Entry) {
                if (!isShowing) return
                val existing = selectedByPackage[entry.packageName]
                if (choosing()) {
                    if (existing == null) host.add(entry.component) else host.remove(existing.id)
                    refresh()
                } else {
                    dismiss()
                    if (existing == null) host.add(entry.component) else host.select(existing.id)
                }
            }

            override fun onRetryCatalog() = catalog.retry()

            override fun loadIcon(component: String): Drawable? =
                catalog.icon(component, activity.resources, true)

            override fun iconVersion(): Int = this@AppPickerDialog.iconVersion
        }

        val view = ComposeView(activity).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                FlatWorkbenchTheme {
                    AppPickerComposeScreen(state = uiState, gridState = gridState, actions = actions)
                }
            }
        }
        composeRoot = view
        configureWindow(view)

        val initial = catalog.current()
        if (initial.entries.isNotEmpty()) {
            directory = initial
            if (order == AppListOrder.Mode.INSTALLED) catalog.loadInstallDates()
            ordered = AppListOrder.sorted(initial.entries, order, recent, catalog.installDates())
        }
        initializeCopy()
        if (ordered.isNotEmpty()) filter()
    }

    private fun initializeCopy() {
        uiState.title = when {
            folder -> "选择应用"
            pinning -> "固定应用"
            choosing() -> "选择组合应用"
            else -> "应用程序"
        }
        uiState.hintText = when {
            folder -> "已固定的应用将在保存后移入此文件夹"
            choosing() -> "点图标选择或取消，选好后保存组合"
            else -> ""
        }
        updateIndex()
        updateStatus()
        refresh()
    }

    private fun configureWindow(root: ComposeView) {
        val window = window!!
        window.setFormat(PixelFormat.TRANSLUCENT)
        val radiusPx = if (bounded) dp(32f).toFloat() else 0f
        val blurCapable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val initialFill = frostedFill(blurCapable)
        val bg = GradientDrawable().apply {
            setColor(initialFill)
            cornerRadius = radiusPx
        }
        panelBackground = bg
        window.setBackgroundDrawable(bg)
        if (blurCapable) {
            window.setBackgroundBlurRadius(dp(36f))
        }
        @Suppress("DEPRECATION")
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
        )
        setContentView(root)
        if (bounded) {
            setCanceledOnTouchOutside(true)
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            )
            window.setGravity(Gravity.CENTER)
            val metrics = activity.windowManager.currentWindowMetrics
            val bounds = metrics.bounds
            val safe = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            val safeWidth = bounds.width() - safe.left - safe.right
            val safeHeight = bounds.height() - safe.top - safe.bottom
            val panelWidth = AppPanelGeometry.width(safeWidth, safeHeight, dp(840f))
            val panelHeight = AppPanelGeometry.height(safeHeight, safeHeight, dp(16f))
            lastWidth = panelWidth
            lastHeight = panelHeight
            window.setLayout(panelWidth, panelHeight)
        } else {
            window.setDecorFitsSystemWindows(false)
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setLayout(-1, -1)
        }
        root.setOnApplyWindowInsetsListener { _, insets ->
            root.post { fitVisibleArea() }
            insets
        }
    }

    override fun show() {
        if (isShowing) return
        shownAt = if (BuildConfig.DEBUG) SystemClock.uptimeMillis() else 0L
        var deferFocus = false
        var hostBarsHidden = false
        var hostAppearance = 0
        if (bounded) {
            val hostWindow = activity.window
            val hostInsets = hostWindow.decorView.rootWindowInsets
            hostBarsHidden = hostInsets != null && !hostInsets.isVisible(WindowInsets.Type.systemBars())
            val hostBars = hostWindow.insetsController
            if (hostBars != null) hostAppearance = hostBars.systemBarsAppearance
            if (hostBarsHidden && window != null) {
                window!!.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                deferFocus = true
            }
        }
        try {
            recentSource?.let { recent = ArrayList(it.get()) }
            super.show()
            val bars = window?.insetsController
            if (!bounded) {
                window!!.setLayout(-1, -1)
                val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                bars?.setSystemBarsAppearance(mask, mask)
            } else {
                if (bars != null) {
                    if (hostBarsHidden) {
                        bars.systemBarsBehavior =
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        bars.hide(WindowInsets.Type.systemBars())
                    } else {
                        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                        bars.setSystemBarsAppearance(hostAppearance and mask, mask)
                    }
                }
                if (deferFocus) {
                    window!!.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                }
                attachBoundedDim()
                composeRoot?.let { UiMotion.springPopIn(it, dp(14f).toFloat(), 0.94f, 260L) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && crossWindowBlurListener == null) {
                val listener = Consumer<Boolean> { enabled ->
                    panelBackground?.setColor(frostedFill(enabled))
                }
                crossWindowBlurListener = listener
                activity.windowManager.addCrossWindowBlurEnabledListener(listener)
            }
            fitVisibleArea()
            observed = true
            catalog.observe(observer)
            if (order == AppListOrder.Mode.RECENT && recentSource == null) loadLegacyRecents()
        } catch (error: RuntimeException) {
            if (deferFocus && window != null) {
                window!!.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            }
            dismiss()
            throw error
        }
    }

    private fun fitVisibleArea() {
        if (!isShowing) return
        val metrics = activity.windowManager.currentWindowMetrics
        val bounds = metrics.bounds
        val width = bounds.width()
        val height = bounds.height()
        val insets = window!!.decorView.rootWindowInsets
        val safe = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        val keyboardBottom = max(
            metrics.windowInsets.getInsets(WindowInsets.Type.ime()).bottom,
            insets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0,
        )
        var panelWidth = width
        var panelHeight = height
        if (bounded) {
            val safeWidth = width - safe.left - safe.right
            val safeHeight = height - safe.top - safe.bottom
            val availableHeight = height - safe.top - max(safe.bottom, keyboardBottom)
            panelWidth = AppPanelGeometry.width(safeWidth, safeHeight, dp(840f))
            panelHeight = AppPanelGeometry.height(safeHeight, availableHeight, dp(16f))
        }
        if (panelWidth != lastWidth || panelHeight != lastHeight) {
            lastWidth = panelWidth
            lastHeight = panelHeight
            window!!.setLayout(if (bounded) panelWidth else -1, if (bounded) panelHeight else -1)
        }
    }

    override fun dismiss() {
        if (observed) {
            catalog.removeObserver(observer)
            observed = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            crossWindowBlurListener?.let {
                activity.windowManager.removeCrossWindowBlurEnabledListener(it)
            }
            crossWindowBlurListener = null
        }
        legacyRecents?.close()
        legacyRecents = null
        main.removeCallbacks(applyPending)
        composeRoot?.animate()?.cancel()
        detachBoundedDim()
        super.dismiss()
    }

    private fun attachBoundedDim() {
        if (boundedDim != null) return
        val hostContent = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        blurredHostViews.clear()
        for (i in 0 until hostContent.childCount) {
            val child = hostContent.getChildAt(i)
            if (child.visibility == View.VISIBLE) blurredHostViews.add(child)
        }
        if (blurredHostViews.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            blurAnimator?.cancel()
            blurAnimator = UiMotion.animateBlur(
                blurredHostViews,
                fromRadiusPx = 0f,
                toRadiusPx = dp(12f).toFloat(),
                fromScale = 1f,
                toScale = 0.985f,
                durationMs = 200L,
                interpolator = UiMotion.EMPHASIZED_DECEL,
            )
        }
        val scrim = View(activity)
        scrim.setBackgroundColor(0x280f172a)
        scrim.translationZ = dp(90f).toFloat()
        scrim.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        hostContent.addView(scrim, ViewGroup.LayoutParams(-1, -1))
        if (UiMotion.animatorsEnabled()) {
            scrim.alpha = 0f
            scrim.animate().alpha(1f).setDuration(200L).setInterpolator(UiMotion.EMPHASIZED_DECEL).start()
        }
        boundedDim = scrim
    }

    private fun detachBoundedDim() {
        blurAnimator?.cancel()
        blurAnimator = null
        if (blurredHostViews.isNotEmpty()) {
            UiMotion.stopBlur(blurredHostViews)
            blurredHostViews.clear()
        }
        val scrim = boundedDim ?: return
        boundedDim = null
        scrim.animate().cancel()
        if (scrim.isAttachedToWindow && UiMotion.animatorsEnabled()) {
            scrim.animate().alpha(0f).setDuration(140L).setInterpolator(UiMotion.EMPHASIZED_ACCEL)
                .withEndAction { (scrim.parent as? ViewGroup)?.removeView(scrim) }.start()
        } else {
            (scrim.parent as? ViewGroup)?.removeView(scrim)
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) pointerHeld = true
        val handled = super.dispatchTouchEvent(event)
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            pointerHeld = false
            applyWhenIdle()
        }
        return handled
    }

    fun refreshRecents() {
        val source = recentSource ?: return
        if (order != AppListOrder.Mode.RECENT) return
        val updated = source.get()
        if (recent == updated) return
        recent = ArrayList(updated)
        orderDirty = true
        applyWhenIdle()
    }

    private fun loadLegacyRecents() {
        if (recentSource != null || legacyRecents != null) return
        val loader = RecentEntry()
        legacyRecents = loader
        loader.load(
            { apps ->
                if (!isShowing) return@load
                recent = apps
                if (order != AppListOrder.Mode.RECENT) return@load
                orderDirty = true
                applyWhenIdle()
            },
            { },
        )
    }

    private fun selectOrder(mode: AppListOrder.Mode) {
        order = mode
        uiState.order = mode
        recentSource?.let { recent = ArrayList(it.get()) }
        if (order == AppListOrder.Mode.RECENT) loadLegacyRecents()
        orderDirty = true
        applyDirectoryUpdates()
    }

    private fun applyWhenIdle() {
        if (!isShowing || pointerHeld || (pendingDirectory == null && !orderDirty)) return
        main.removeCallbacks(applyPending)
        if (directory?.entries.isNullOrEmpty()) applyDirectoryUpdates() else main.postDelayed(applyPending, 140)
    }

    private fun applyDirectoryUpdates() {
        if (!isShowing || pointerHeld) return
        val changed = orderDirty || pendingDirectory != null
        pendingDirectory?.let {
            directory = it
            pendingDirectory = null
        }
        orderDirty = false
        val current = directory ?: return
        if (!changed) return
        if (order == AppListOrder.Mode.INSTALLED) catalog.loadInstallDates()
        ordered = AppListOrder.sorted(current.entries, order, recent, catalog.installDates())
        filter()
        updateStatus()
    }

    fun refresh() {
        val list = ArrayList(host.selected())
        selectedByPackage.clear()
        val map = HashMap<String, Item>()
        for (item in list) {
            val component = ComponentName.unflattenFromString(item.component) ?: continue
            selectedByPackage.putIfAbsent(component.packageName, item)
            map.putIfAbsent(component.packageName, item)
        }
        uiState.selectedByPackage = map
        val count = list.size
        val selected = when {
            pinning -> "已固定"
            choosing() -> "已选择"
            else -> "已加入"
        }
        var summary = "$selected $count 个应用"
        if (pinning) {
            summary += " · 点选只固定应用"
        } else if (choosing() && !folder) {
            summary += " · 保存后可一键打开"
        }
        uiState.subtitle = when {
            bounded && replacement != null -> activity.getString(R.string.stage_parallel_picker_target, replacement)
            bounded && replacementAny -> activity.getString(R.string.stage_parallel_picker_choose_target)
            !bounded -> summary
            else -> ""
        }
        updateEmpty()
    }

    fun configurationChanged() {
        lastWidth = 0
        lastHeight = 0
        fitVisibleArea()
        catalog.prewarm()
    }

    fun hasAppDirectory(): Boolean = directory?.state == AppCatalog.State.READY

    fun visibleAppCount(): Int = filtered.size

    private fun filter() {
        val query = uiState.searchQuery.trim().lowercase(Locale.ROOT)
        filtered.clear()
        for (entry in ordered) {
            if (entry.searchKey.contains(query)) filtered.add(entry)
        }
        uiState.filtered = ArrayList(filtered)
        updateIndex()
        updateEmpty()
    }

    private fun updateIndex() {
        val show = order == AppListOrder.Mode.NAME && uiState.searchQuery.isEmpty() && filtered.isNotEmpty()
        uiState.showIndex = show
        if (!show) {
            uiState.sections = emptyList()
            return
        }
        val sections = LinkedHashMap<String, Int>()
        for (i in filtered.indices) sections.putIfAbsent(filtered[i].section, i)
        uiState.sections = sections.entries.map { it.key to it.value }
    }

    private fun updateStatus() {
        var message = ""
        var retry = false
        val current = directory
        if (current != null) {
            if (current.state == AppCatalog.State.FAILED && current.entries.isNotEmpty()) {
                message = "应用目录更新失败 · 重试"
                retry = true
            } else if (order == AppListOrder.Mode.INSTALLED && catalog.readingInstallDates()) {
                message = "正在读取安装时间…"
            }
        }
        uiState.statusText = message
        uiState.statusRetry = retry
    }

    private fun updateEmpty() {
        val queryLen = uiState.searchQuery.length
        var retry = false
        val current = directory
        val message = when {
            current == null || current.state == AppCatalog.State.LOADING -> "正在读取应用…"
            current.state == AppCatalog.State.FAILED -> {
                retry = true
                "无法读取应用 · 点此重试"
            }
            current.indexing && queryLen > 0 -> "正在准备拼音搜索…"
            current.entries.isEmpty() -> "没有可添加的应用"
            else -> "没有找到匹配的应用"
        }
        uiState.emptyText = message
        uiState.emptyRetry = retry
    }

    private fun isNightMode(): Boolean =
        (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun frostedFill(blurEnabled: Boolean): Int = if (isNightMode()) {
        if (blurEnabled) DARK_FROSTED_BLUR_FILL else DARK_FROSTED_SOLID_FILL
    } else {
        if (blurEnabled) FROSTED_BLUR_FILL else FROSTED_SOLID_FILL
    }

    private fun dp(value: Float): Int = (value * activity.resources.displayMetrics.density).toInt()

    companion object {
        @JvmField val INK = WorkbenchUi.INK
        @JvmField val MUTED = WorkbenchUi.MUTED
        @JvmField val ACCENT = WorkbenchUi.ACCENT
        @JvmField val TILE = WorkbenchUi.TILE
        private val FROSTED_BLUR_FILL = 0xb8f3f2fc.toInt()
        private val FROSTED_SOLID_FILL = 0xf4faf8ff.toInt()
        private val DARK_FROSTED_BLUR_FILL = 0xba191b23.toInt()
        private val DARK_FROSTED_SOLID_FILL = 0xf411131b.toInt()
    }
}
