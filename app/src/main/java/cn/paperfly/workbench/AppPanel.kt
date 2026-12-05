package cn.paperfly.workbench

import android.app.Activity
import android.app.Dialog
import android.content.ComponentName
import android.graphics.Color
import android.graphics.Insets
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import java.util.Collections
import java.util.Locale
import java.util.function.Supplier
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Searchable app library and editable selection in an independently focusable dialog. */
internal class AppPanel @JvmOverloads constructor(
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
    private val libraryAdapter = LibraryAdapter()
    private val selectedAdapter = SelectedAdapter()
    private val backdrop = WallpaperBackdrop()
    private val selectedByPackage = HashMap<String, Item>()
    private val applyPending = Runnable { applyDirectoryUpdates() }
    private val timingDraw = ViewTreeObserver.OnPreDrawListener { reportDraw() }
    private val observer = object : AppCatalog.Observer {
        override fun directoryChanged(snapshot: AppCatalog.Snapshot) {
            if (snapshot === directory && !orderDirty) return
            pendingDirectory = snapshot
            applyWhenIdle()
        }

        override fun iconChanged(component: String) {
            refreshVisibleIcon(grid, component)
            refreshVisibleIcon(selectedList, component)
        }

        override fun installDatesChanged() {
            if (order == AppListOrder.Mode.INSTALLED) {
                orderDirty = true
                applyWhenIdle()
            }
        }
    }

    private var hostBackdrop: PickerBackdrop? = null
    private var boundedDim: View? = null
    private var legacyRecents: RecentEntry? = null

    private var recentSource: Supplier<List<String>>? = null
    private var recent: List<String> = emptyList()
    private var selection: List<Item> = emptyList()
    private var ordered: List<AppCatalog.Entry> = emptyList()
    private val filtered = ArrayList<AppCatalog.Entry>()
    private var directory: AppCatalog.Snapshot? = null
    private var pendingDirectory: AppCatalog.Snapshot? = null
    private var order = AppListOrder.Mode.NAME
    private lateinit var box: LinearLayout
    private lateinit var index: LinearLayout
    private lateinit var searchRow: LinearLayout
    private lateinit var search: EditText
    private lateinit var grid: GridView
    private lateinit var selectedList: ListView
    private lateinit var title: TextView
    private var subtitle: TextView? = null
    private lateinit var empty: TextView
    private lateinit var hint: TextView
    private lateinit var status: TextView
    private lateinit var selectedTab: Button
    private lateinit var sortButton: Button
    private var sortPopup: PopupWindow? = null
    private var managing = false
    private var compact = false
    private var pinning = false
    private var bounded = false
    private var folder = false
    private var observed = false
    private var replacement: String? = null
    private var replacementAny = false
    private var pointerHeld = false
    private var listMoving = false
    private var flinging = false
    private var gridUsed = false
    private var orderDirty = false
    private var lastWidth = 0
    private var lastHeight = 0
    private var columns = 0
    private var shownAt = 0L
    private var reportedWindow = false
    private var reportedItems = false
    private var reportedIcons = false

    fun forPins(): AppPanel {
        pinning = true
        bounded()
        order = AppListOrder.Mode.NAME
        return this
    }

    fun forWorkbench(recentComponents: Supplier<List<String>>): AppPanel =
        bounded().recentApps(recentComponents)

    fun forFolder(): AppPanel {
        folder = true
        return bounded()
    }

    fun recentApps(recentComponents: Supplier<List<String>>): AppPanel {
        recentSource = recentComponents
        return this
    }

    fun replacing(card: String): AppPanel {
        replacement = card
        return this
    }

    fun replacingAny(): AppPanel {
        replacementAny = true
        return this
    }

    private fun bounded(): AppPanel {
        context.theme.applyStyle(R.style.BoundedAppPickerTheme, true)
        bounded = true
        order = AppListOrder.Mode.RECENT
        return this
    }

    private fun choosing(): Boolean = confirmSelection != null

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(if (bounded) 16f else 28f), dp(if (bounded) 8f else 14f), dp(if (bounded) 16f else 28f), dp(12f))
        box.isFocusableInTouchMode = true

        val heading = row()
        val words = LinearLayout(activity)
        words.orientation = LinearLayout.VERTICAL
        title = if (bounded) WorkbenchUi.text(activity, "", 22, INK) else text("", 28, INK)
        title.typeface = if (bounded) {
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        } else {
            Typeface.DEFAULT_BOLD
        }
        title.isAccessibilityHeading = true
        if (bounded) {
            title.isSingleLine = true
            title.ellipsize = TextUtils.TruncateAt.END
        }
        words.addView(title)
        if (!bounded) {
            val sub = text("", 12, MUTED)
            subtitle = sub
            words.addView(sub)
        }
        heading.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        selectedTab = if (bounded) WorkbenchUi.button(activity, "已加入", false) else action("已加入", INK)
        if (bounded) {
            selectedTab.textSize = 13f
            selectedTab.isSingleLine = true
            selectedTab.setPaddingRelative(dp(10f), 0, dp(10f), 0)
            selectedTab.background = WorkbenchUi.touchBorder(activity, WorkbenchUi.FIELD, WorkbenchUi.LINE, 22f)
        }
        selectedTab.setOnClickListener { tab(!managing) }
        val selectedSpace = LinearLayout.LayoutParams(dp(if (bounded) 78f else 90f), dp(48f))
        if (bounded) selectedSpace.marginStart = dp(6f)
        heading.addView(selectedTab, selectedSpace)
        val done = headerAction()
        val doneSpace = LinearLayout.LayoutParams(
            dp(if (bounded) (if (choosing()) 72f else 44f) else 58f), dp(48f),
        )
        if (bounded) doneSpace.marginStart = dp(4f)
        heading.addView(done, doneSpace)
        heading.minimumHeight = dp(if (bounded) 56f else 72f)
        box.addView(heading, LinearLayout.LayoutParams(-1, -2))

        addSearchControls()

        val statusView = text("", 12, MUTED)
        statusView.setPadding(dp(4f), dp(3f), dp(4f), 0)
        statusView.visibility = View.GONE
        status = statusView
        box.addView(status)
        val contents = FrameLayout(activity)
        val contentLp = LinearLayout.LayoutParams(-1, 0, 1f)
        contentLp.topMargin = dp(if (bounded) 10f else 16f)
        box.addView(contents, contentLp)

        grid = GridView(activity)
        grid.horizontalSpacing = dp(if (bounded) 8f else 12f)
        grid.verticalSpacing = dp(if (bounded) 4f else 8f)
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.clipToPadding = false
        grid.isVerticalFadingEdgeEnabled = true
        grid.setFadingEdgeLength(dp(24f))
        grid.selector = ColorDrawable(Color.TRANSPARENT)
        grid.adapter = libraryAdapter
        grid.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(list: AbsListView, state: Int) {
                listMoving = state != AbsListView.OnScrollListener.SCROLL_STATE_IDLE
                flinging = state == AbsListView.OnScrollListener.SCROLL_STATE_FLING
                if (listMoving) {
                    gridUsed = true
                } else {
                    for (i in 0 until grid.childCount) (grid.getChildAt(i) as LibraryTile).bindIcon()
                    applyWhenIdle()
                }
            }

            override fun onScroll(list: AbsListView?, first: Int, visible: Int, count: Int) {}
        })
        contents.addView(grid, FrameLayout.LayoutParams(-1, -1))
        index = LinearLayout(activity)
        index.orientation = LinearLayout.VERTICAL
        index.gravity = Gravity.CENTER
        contents.addView(index, FrameLayout.LayoutParams(dp(25f), -1, Gravity.END))
        selectedList = ListView(activity)
        selectedList.divider = ColorDrawable(Color.TRANSPARENT)
        selectedList.dividerHeight = dp(8f)
        selectedList.adapter = selectedAdapter
        contents.addView(selectedList, FrameLayout.LayoutParams(-1, -1))
        val emptyView = text("正在读取应用…", 14, MUTED)
        emptyView.gravity = Gravity.CENTER
        emptyView.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        empty = emptyView
        contents.addView(emptyView, FrameLayout.LayoutParams(-1, -1))
        hint = text("", if (bounded) 12 else 11, MUTED)
        hint.setPadding(dp(if (bounded) 4f else 0f), dp(if (bounded) 8f else 5f), 0, 0)
        box.addView(hint)

        configureWindow()
        val initial = catalog.current()
        if (initial.entries.isNotEmpty()) {
            directory = initial
            if (order == AppListOrder.Mode.INSTALLED) catalog.loadInstallDates()
            ordered = AppListOrder.sorted(initial.entries, order, recent, catalog.installDates())
        }
        box.viewTreeObserver.addOnGlobalLayoutListener { fitVisibleArea() }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = filter(false)
            override fun afterTextChanged(e: Editable?) {}
        })
        tab(false)
        if (ordered.isNotEmpty()) filter(false)
        box.requestFocus()
    }

    private fun headerAction(): View {
        val done: View = when {
            bounded && !choosing() -> {
                WorkbenchUi.iconButton(activity, WorkbenchIcon.Kind.CLOSE, "关闭").also {
                    it.background = WorkbenchUi.touch(activity, WorkbenchUi.FIELD, 22f)
                }
            }
            bounded -> WorkbenchUi.button(activity, "选好了", true).also {
                it.textSize = 13f
                it.setPaddingRelative(dp(8f), 0, dp(8f), 0)
            }
            else -> action(if (choosing()) "选好了" else "完成", ACCENT)
        }
        done.setOnClickListener {
            if (choosing() && host.selected().isEmpty()) {
                Toast.makeText(activity, "至少选择一个应用", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            dismiss()
            if (choosing()) confirmSelection?.run()
        }
        return done
    }

    private fun addSearchControls() {
        searchRow = row()
        search = EditText(activity)
        search.isSingleLine = true
        search.textSize = 15f
        search.setTextColor(INK)
        search.setHintTextColor(MUTED)
        search.hint = if (bounded) "搜索应用、拼音" else "搜索应用 · 支持拼音"
        search.contentDescription = "搜索应用"
        if (bounded) {
            val field = row()
            field.setPaddingRelative(dp(14f), 0, dp(10f), 0)
            field.background = WorkbenchUi.field(activity, 23f)
            field.addView(
                WorkbenchUi.icon(activity, WorkbenchIcon.Kind.SEARCH, MUTED),
                LinearLayout.LayoutParams(dp(18f), dp(18f)),
            )
            search.setPaddingRelative(dp(8f), 0, 0, 0)
            search.background = null
            field.addView(search, LinearLayout.LayoutParams(0, -1, 1f))
            searchRow.addView(field, LinearLayout.LayoutParams(0, dp(46f), 1f))
            val button = WorkbenchUi.button(activity, "", false)
            button.textSize = 13f
            button.isSingleLine = true
            button.setPaddingRelative(dp(12f), 0, dp(12f), 0)
            button.background = WorkbenchUi.touchBorder(activity, WorkbenchUi.FIELD, WorkbenchUi.LINE, 23f)
            val chevron: Drawable = WorkbenchIcon(WorkbenchIcon.Kind.CHEVRON_DOWN, MUTED)
            chevron.setBounds(0, 0, dp(16f), dp(16f))
            button.setCompoundDrawablesRelative(null, null, chevron, null)
            button.compoundDrawablePadding = dp(6f)
            sortButton = button
        } else {
            search.setPadding(dp(12f), 0, dp(12f), 0)
            search.background = round(0x30ffffff, 15f)
            searchRow.addView(search, LinearLayout.LayoutParams(0, dp(44f), 1f))
            sortButton = action("", INK)
        }
        sortButton.setOnClickListener { showSortChoices(it) }
        val sortSpace = LinearLayout.LayoutParams(dp(if (bounded) 108f else 104f), dp(if (bounded) 46f else 48f))
        sortSpace.marginStart = dp(if (bounded) 8f else 6f)
        searchRow.addView(sortButton, sortSpace)
        box.addView(searchRow, LinearLayout.LayoutParams(-1, -2))
        updateSortButton()
    }

    private fun configureWindow() {
        val window = window!!
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
        )
        if (bounded) {
            box.background = WorkbenchUi.glassPanel(activity, 24f, false)
            box.clipToOutline = true
            setContentView(box)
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
            val panelWidth = boundedWidth(safeWidth, safeHeight)
            val panelHeight = AppPanelGeometry.height(safeHeight, safeHeight, dp(16f))
            lastWidth = panelWidth
            lastHeight = panelHeight
            columns = max(
                2,
                min(
                    if (bounds.width() < bounds.height()) 6 else 8,
                    (panelWidth - box.paddingLeft - box.paddingRight) / dp(90f),
                ),
            )
            grid.numColumns = columns
            window.setLayout(panelWidth, panelHeight)
            return
        }
        val backgroundHost = InsetBackdropHost(activity)
        backgroundHost.avoidIme()
        backgroundHost.scene.addView(box, FrameLayout.LayoutParams(-1, -1))
        setContentView(backgroundHost)
        window.setDecorFitsSystemWindows(false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.navigationBarDividerColor = Color.TRANSPARENT
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
        window.addFlags(
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
        )
        window.attributes = window.attributes.also { it.fitInsetsTypes = 0 }
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        backdrop.apply(window, activity.windowManager, backgroundHost, true)
    }

    override fun show() {
        if (isShowing) return
        shownAt = if (BuildConfig.DEBUG) SystemClock.uptimeMillis() else 0L
        reportedWindow = false
        reportedItems = false
        reportedIcons = false
        if (!bounded) hostBackdrop = PickerBackdrop(activity)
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
                bars?.setSystemBarsAppearance(
                    0,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                )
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
            }
            fitVisibleArea()
            observed = true
            catalog.observe(observer)
            if (order == AppListOrder.Mode.RECENT && recentSource == null) loadLegacyRecents()
            if (BuildConfig.DEBUG) box.viewTreeObserver.addOnPreDrawListener(timingDraw)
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
            if (insets == null) 0 else insets.getInsets(WindowInsets.Type.ime()).bottom,
        )
        val keyboard = keyboardBottom > safe.bottom ||
            insets != null && insets.isVisible(WindowInsets.Type.ime())
        subtitle?.visibility = if (keyboard) View.GONE else View.VISIBLE
        if (compact != keyboard) {
            compact = keyboard
            libraryAdapter.notifyDataSetChanged()
        }
        updateHintVisibility()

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
            val newColumns = if (bounded) {
                max(
                    2,
                    min(
                        if (width < height) 6 else 8,
                        (panelWidth - box.paddingLeft - box.paddingRight) / dp(90f),
                    ),
                )
            } else {
                max(3, min(10, (width - dp(78f)) / dp(100f)))
            }
            if (newColumns != columns) {
                columns = newColumns
                grid.numColumns = columns
            }
            window!!.setLayout(if (bounded) panelWidth else -1, if (bounded) panelHeight else -1)
        }
    }

    private fun boundedWidth(width: Int, height: Int): Int = AppPanelGeometry.width(width, height, dp(840f))

    override fun dismiss() {
        dismissSortPopup()
        if (observed) {
            catalog.removeObserver(observer)
            observed = false
        }
        legacyRecents?.close()
        legacyRecents = null
        if (this::box.isInitialized) {
            box.animate().cancel()
            box.removeCallbacks(applyPending)
            if (BuildConfig.DEBUG) box.viewTreeObserver.removeOnPreDrawListener(timingDraw)
        }
        hostBackdrop?.close()
        hostBackdrop = null
        detachBoundedDim()
        backdrop.close()
        super.dismiss()
    }

    private fun attachBoundedDim() {
        if (boundedDim != null) return
        val hostContent = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val scrim = View(activity)
        scrim.setBackgroundColor(0x2e080a0e)
        scrim.translationZ = dp(90f).toFloat()
        scrim.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        hostContent.addView(scrim, ViewGroup.LayoutParams(-1, -1))
        boundedDim = scrim
    }

    private fun detachBoundedDim() {
        val scrim = boundedDim ?: return
        (scrim.parent as? ViewGroup)?.removeView(scrim)
        boundedDim = null
    }

    override fun onBackPressed() {
        if (dismissSortPopup()) return
        val insets = search.rootWindowInsets
        if (insets != null && insets.isVisible(WindowInsets.Type.ime())) {
            val input = activity.getSystemService(InputMethodManager::class.java)
            input?.hideSoftInputFromWindow(search.windowToken, 0)
            search.clearFocus()
            box.requestFocus()
            return
        }
        super.onBackPressed()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            pointerHeld = true
            if (!managing) {
                val origin = IntArray(2)
                grid.getLocationOnScreen(origin)
                val x = event.rawX - origin[0]
                val y = event.rawY - origin[1]
                if (x >= 0 && x < grid.width && y >= 0 && y < grid.height) gridUsed = true
            }
        }
        val handled = super.dispatchTouchEvent(event)
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            pointerHeld = false
            applyWhenIdle()
        }
        return handled
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && grid.hasFocus()) gridUsed = true
        return super.dispatchKeyEvent(event)
    }

    fun refreshRecents() {
        val source = recentSource ?: return
        if (order != AppListOrder.Mode.RECENT || gridUsed) return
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
                if (order != AppListOrder.Mode.RECENT || gridUsed) return@load
                orderDirty = true
                applyWhenIdle()
            },
            { },
        )
    }

    private fun showSortChoices(anchor: View) {
        if (bounded) {
            showBoundedSortChoices(anchor)
            return
        }
        val choices = PopupMenu(activity, anchor)
        val modes = AppListOrder.Mode.entries
        for (i in modes.indices) {
            choices.menu.add(0, i, i, modes[i].label).isChecked = order == modes[i]
        }
        choices.menu.setGroupCheckable(0, true, true)
        choices.setOnMenuItemClickListener { item ->
            selectOrder(modes[item.itemId])
            true
        }
        choices.show()
    }

    private fun showBoundedSortChoices(anchor: View) {
        sortPopup?.let { return }
        val rows = WorkbenchUi.column(activity)
        rows.setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        rows.accessibilityPaneTitle = "应用排序"
        for (mode in AppListOrder.Mode.entries) {
            val selected = mode == order
            val row = WorkbenchUi.menuRow(activity, null, mode.label, false)
            if (selected) {
                row.background = WorkbenchUi.touch(activity, WorkbenchUi.FIELD, 10f)
                row.isSelected = true
                row.addView(
                    WorkbenchUi.icon(activity, WorkbenchIcon.Kind.CHECK, ACCENT),
                    LinearLayout.LayoutParams(dp(18f), dp(18f)),
                )
            }
            row.setOnClickListener {
                dismissSortPopup()
                selectOrder(mode)
            }
            rows.addView(row, LinearLayout.LayoutParams(-1, dp(48f)))
        }
        val width = min(dp(184f), box.width - box.paddingLeft - box.paddingRight)
        val popup = PopupWindow(rows, width, -2, true)
        popup.setBackgroundDrawable(WorkbenchUi.panel(activity, 14f))
        popup.elevation = dp(10f).toFloat()
        popup.isOutsideTouchable = true
        popup.inputMethodMode = PopupWindow.INPUT_METHOD_NEEDED
        popup.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE

        popup.setOnDismissListener { sortPopup = null }
        popup.showAsDropDown(anchor, 0, dp(6f), Gravity.END)
    }

    private fun dismissSortPopup(): Boolean {
        val popup = sortPopup ?: return false
        popup.dismiss()
        return true
    }

    private fun selectOrder(mode: AppListOrder.Mode) {
        order = mode
        gridUsed = false
        recentSource?.let { recent = ArrayList(it.get()) }
        if (order == AppListOrder.Mode.RECENT) loadLegacyRecents()
        orderDirty = true
        updateSortButton()
        applyDirectoryUpdates()
    }

    private fun updateSortButton() {
        sortButton.text = if (bounded) {
            order.label
        } else {
            activity.getString(R.string.app_picker_sort_label, order.label)
        }
        sortButton.contentDescription = "应用排序，" + order.label
    }

    private fun applyWhenIdle() {
        if (!this::box.isInitialized || !isShowing || pointerHeld || listMoving ||
            (pendingDirectory == null && !orderDirty)
        ) {
            return
        }
        box.removeCallbacks(applyPending)
        if (directory?.entries.isNullOrEmpty()) applyDirectoryUpdates() else box.postDelayed(applyPending, 140)
    }

    private fun applyDirectoryUpdates() {
        if (!isShowing || pointerHeld || listMoving) return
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
        filter(gridUsed)
        updateStatus()
    }

    fun refresh() {
        if (!this::selectedTab.isInitialized) return
        selection = ArrayList(host.selected())
        selectedByPackage.clear()
        for (item in selection) {
            val component = ComponentName.unflattenFromString(item.component) ?: continue
            selectedByPackage.putIfAbsent(component.packageName, item)
        }
        val count = selection.size
        val selected = when {
            pinning -> "已固定"
            choosing() -> "已选择"
            else -> "已加入"
        }
        var summary = selected + " " + count + " 个��用"
        if (pinning) {
            summary += " · 点选只固定应用"
        } else if (choosing() && !folder) {
            summary += " · 保存后可一键打开"
        }
        val sub = subtitle
        if (sub != null) {
            sub.text = when {
                replacement != null -> activity.getString(R.string.stage_parallel_picker_target, replacement)
                replacementAny -> activity.getString(R.string.stage_parallel_picker_choose_target)
                else -> summary
            }
        } else if (bounded && (replacement != null || replacementAny)) {
            status.text = if (replacement != null) {
                activity.getString(R.string.stage_parallel_picker_target, replacement)
            } else {
                activity.getString(R.string.stage_parallel_picker_choose_target)
            }
            status.visibility = View.VISIBLE
        }
        selectedTab.text = if (managing) "‹ 全部应用" else selected + " " + count
        libraryAdapter.notifyDataSetChanged()
        selectedAdapter.notifyDataSetChanged()
        updateEmpty()
    }

    fun configurationChanged() {
        dismissSortPopup()
        lastWidth = 0
        lastHeight = 0
        fitVisibleArea()
        catalog.prewarm()
    }

    fun hasAppDirectory(): Boolean = directory?.state == AppCatalog.State.READY

    fun visibleAppCount(): Int = filtered.size

    private fun tab(value: Boolean) {
        managing = value
        title.text = when {
            folder -> if (value) "应用顺序" else "选择应用"
            pinning -> if (value) "固定应用顺序" else "固定应用"
            choosing() -> if (value) "组合顺序" else "选择组合应用"
            else -> if (value) "已加入应用" else "添加应用"
        }
        searchRow.visibility = if (value) View.GONE else View.VISIBLE
        grid.visibility = if (value) View.GONE else View.VISIBLE
        selectedList.visibility = if (value) View.VISIBLE else View.GONE
        if (value) {
            search.clearFocus()
            val input = activity.getSystemService(InputMethodManager::class.java)
            input?.hideSoftInputFromWindow(search.windowToken, 0)
        }
        val caption = when {
            folder -> if (value) "↑↓ 调整文件夹应用顺序" else "已固定的应用将在保存后移入此文件夹"
            pinning -> if (value) "↑↓ 调整固定顺序 · 移除仅取消固定" else ""
            choosing() -> if (value) "点名称设为默认主应用 · ↑↓ 调整顺序" else "点图标选择或取消，选好后保存组合"
            else -> if (value) "点应用切换主窗 · ↑↓ 排序 · 移除只退出工作台" else ""
        }
        hint.text = caption
        updateHintVisibility()
        updateIndex()
        updateStatus()
        refresh()
    }

    private fun updateHintVisibility() {
        hint.visibility = if (!compact && hint.length() != 0) View.VISIBLE else View.GONE
    }

    private fun filter(preservePosition: Boolean) {
        val previous = grid.firstVisiblePosition
        val anchor = if (preservePosition && previous >= 0 && previous < filtered.size) {
            filtered[previous].component
        } else {
            null
        }
        val query = search.text.toString().trim().lowercase(Locale.ROOT)
        filtered.clear()
        var position = 0
        for (entry in ordered) {
            if (entry.searchKey.contains(query)) {
                if (entry.component == anchor) position = filtered.size
                filtered.add(entry)
            }
        }
        libraryAdapter.notifyDataSetChanged()
        grid.setSelection(position)
        updateIndex()
        updateEmpty()
    }

    private fun updateIndex() {
        index.removeAllViews()
        val show = !managing && order == AppListOrder.Mode.NAME && search.length() == 0 &&
            filtered.isNotEmpty()
        index.visibility = if (show) View.VISIBLE else View.GONE
        grid.setPaddingRelative(dp(4f), dp(4f), dp(if (show) 27f else 4f), dp(4f))
        if (!show) return
        val sections = LinkedHashMap<String, Int>()
        for (i in filtered.indices) sections.putIfAbsent(filtered[i].section, i)
        for ((letter, position) in sections) {
            val view = text(letter, 11, INK)
            view.gravity = Gravity.CENTER
            view.contentDescription = "跳转到 $letter"
            index.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
            view.setOnClickListener {
                gridUsed = true
                grid.setSelection(position)
            }
        }
    }

    private fun updateStatus() {
        var message = ""
        var retry = false
        if (!managing) {
            val current = directory
            if (current != null) {
                if (current.state == AppCatalog.State.FAILED && current.entries.isNotEmpty()) {
                    message = "应用目录更新失败 · 重试"
                    retry = true
                } else if (order == AppListOrder.Mode.INSTALLED && catalog.readingInstallDates()) {
                    message = "正在读取安装时间…"
                }
            }
        }
        status.text = message
        status.setOnClickListener(if (retry) View.OnClickListener { catalog.retry() } else null)
        status.isClickable = retry
        status.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun updateEmpty() {
        val none = if (managing) selection.isEmpty() else filtered.isEmpty()
        empty.visibility = if (none) View.VISIBLE else View.GONE
        if (!none) return
        var retry = false
        val current = directory
        val message = when {
            managing -> "还没有应用，去「全部应用」选择"
            current == null || current.state == AppCatalog.State.LOADING -> "正在读取应用…"
            current.state == AppCatalog.State.FAILED -> {
                retry = true
                "无法读取应用 · 点此重试"
            }
            current.indexing && search.length() > 0 -> "正在准备拼音搜索…"
            current.entries.isEmpty() -> "没有可添加的应用"
            else -> "没有找到匹配的应用"
        }
        empty.text = message
        empty.setOnClickListener(if (retry) View.OnClickListener { catalog.retry() } else null)
        empty.isClickable = retry
    }

    private fun refreshVisibleIcon(list: AbsListView?, component: String) {
        if (list == null || list.visibility != View.VISIBLE) return
        for (i in 0 until list.childCount) {
            when (val child = list.getChildAt(i)) {
                is LibraryTile -> if (child.component == component) child.bindIcon()
                is SelectedRow -> if (child.item?.component == component) child.bindIcon()
            }
        }
    }

    private fun renderIcon(image: ImageView, component: String, request: Boolean): Boolean {
        val icon = catalog.icon(component, activity.resources, request)
        if (icon == null) {
            image.setImageResource(android.R.drawable.sym_def_app_icon)
        } else {
            image.setImageDrawable(icon)
        }
        return icon != null
    }

    private fun reportDraw(): Boolean {
        if (!reportedWindow) {
            reportedWindow = true
            trace("window_first_frame")
        }
        if (reportedIcons || managing || grid.childCount == 0) return true
        if (!reportedItems) {
            reportedItems = true
            trace("first_selectable_frame")
        }
        for (i in 0 until grid.childCount) {
            if (!(grid.getChildAt(i) as LibraryTile).hasIcon) return true
        }
        reportedIcons = true
        trace("visible_icons_ready")
        box.viewTreeObserver.removeOnPreDrawListener(timingDraw)
        return true
    }

    private fun trace(phase: String) {
        if (BuildConfig.DEBUG && isShowing) {
            android.util.Log.d("AppPickerTiming", "$phase elapsed_ms=${SystemClock.uptimeMillis() - shownAt}")
        }
    }

    private inner class LibraryAdapter : BaseAdapter() {
        override fun getCount(): Int = filtered.size

        override fun getItem(position: Int): Any = filtered[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convert: View?, parent: ViewGroup?): View {
            val tile = convert as? LibraryTile ?: LibraryTile()
            tile.bind(filtered[position])
            return tile
        }
    }

    private inner class LibraryTile : LinearLayout(activity) {
        private val icon = ImageView(activity)
        private val badge: View
        private val name: TextView
        private val iconBox = FrameLayout(activity)
        @JvmField var component = ""
        private var packageName = ""
        @JvmField var hasIcon = false

        init {
            layoutParams = AbsListView.LayoutParams(-1, tileHeight())
            orientation = VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4f), dp(if (bounded) 3f else 4f), dp(4f), dp(if (bounded) 3f else 4f))
            isFocusable = true
            if (bounded) background = WorkbenchUi.touch(activity, 0, 12f)
            iconBox.addView(icon, FrameLayout.LayoutParams(iconSize(), iconSize(), Gravity.CENTER))
            if (bounded) {
                val check = WorkbenchUi.icon(activity, WorkbenchIcon.Kind.CHECK, WorkbenchUi.ON_ACCENT)
                check.setPadding(dp(2.5f), dp(2.5f), dp(2.5f), dp(2.5f))
                val ring = WorkbenchUi.shape(activity, ACCENT, 9f)
                ring.setStroke(dp(1.5f), 0xff16181d.toInt())
                check.background = ring
                badge = check
            } else {
                val check = text("✓", 12, 0xff16332b.toInt())
                check.gravity = Gravity.CENTER
                check.background = round(ACCENT, 12f)
                badge = check
            }
            val badgeSize = dp(if (bounded) 16f else 20f)
            iconBox.addView(badge, FrameLayout.LayoutParams(badgeSize, badgeSize, Gravity.BOTTOM or Gravity.END))
            addView(iconBox, LinearLayout.LayoutParams(iconBoxSize(), iconBoxSize()))
            name = if (bounded) WorkbenchUi.text(activity, "", 13, INK) else text("", 13, INK)
            name.gravity = Gravity.CENTER
            name.isSingleLine = true
            name.ellipsize = TextUtils.TruncateAt.END
            addView(name, LinearLayout.LayoutParams(-1, dp(if (bounded) 22f else 26f)))
            setOnClickListener { launchOrChoose() }
        }

        fun bind(entry: AppCatalog.Entry) {
            component = entry.component
            packageName = entry.packageName
            name.text = entry.name
            val height = tileHeight()
            if (layoutParams.height != height) {
                (layoutParams as AbsListView.LayoutParams).height = height
                if (bounded) {
                    icon.layoutParams.width = iconSize()
                    icon.layoutParams.height = iconSize()
                    iconBox.layoutParams.width = iconBoxSize()
                    iconBox.layoutParams.height = iconBoxSize()
                    iconBox.requestLayout()
                }
                requestLayout()
            }
            val selected = selectedByPackage[packageName]
            badge.visibility = if (selected == null) View.GONE else View.VISIBLE
            val state = when {
                selected == null -> if (pinning) "固定应用" else if (choosing()) "选择应用" else "添加应用"
                pinning -> "已固定"
                choosing() -> "已选择"
                else -> "已加入"
            }
            contentDescription = entry.name + "，" + state
            bindIcon()
        }

        private fun tileHeight(): Int = dp((if (compact) 77 else if (bounded) 90 else 105).toFloat())

        private fun iconSize(): Int = dp((if (bounded) (if (compact) 40 else 46) else 48).toFloat())

        private fun iconBoxSize(): Int = dp((if (bounded) (if (compact) 46 else 54) else 58).toFloat())

        fun bindIcon() {
            hasIcon = renderIcon(icon, component, !flinging)
        }

        private fun launchOrChoose() {
            if (!isShowing) return
            val selected = selectedByPackage[packageName]
            if (choosing()) {
                if (selected == null) host.add(component) else host.remove(selected.id)
                refresh()
            } else {
                dismiss()
                if (selected == null) host.add(component) else host.select(selected.id)
            }
        }
    }

    private inner class SelectedAdapter : BaseAdapter() {
        override fun getCount(): Int = selection.size

        override fun getItem(position: Int): Any = selection[position]

        override fun getItemId(position: Int): Long = selection[position].id.toLong()

        override fun getView(position: Int, convert: View?, parent: ViewGroup?): View {
            val row = convert as? SelectedRow ?: SelectedRow()
            row.bind(selection[position], position)
            return row
        }
    }

    private inner class SelectedRow : LinearLayout(activity) {
        private val icon = ImageView(activity)
        private val label: TextView
        private val detail: TextView
        private val up: Button
        private val down: Button
        private val remove: Button
        @JvmField var item: Item? = null

        init {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(8f), dp(6f), dp(8f))
            background = if (bounded) {
                WorkbenchUi.shape(activity, WorkbenchUi.FIELD, 12f)
            } else {
                round(TILE, 14f)
            }
            layoutParams = AbsListView.LayoutParams(-1, dp(66f))
            addView(icon, LinearLayout.LayoutParams(dp(34f), dp(34f)))
            val words = LinearLayout(activity)
            words.orientation = LinearLayout.VERTICAL
            words.setPadding(dp(8f), 0, dp(4f), 0)
            label = text("", 14, INK)
            label.isSingleLine = true
            label.ellipsize = TextUtils.TruncateAt.END
            detail = text("", 11, MUTED)
            detail.isSingleLine = true
            detail.ellipsize = TextUtils.TruncateAt.END
            words.addView(label)
            words.addView(detail)
            addView(words, LinearLayout.LayoutParams(0, -2, 1f))
            if (!folder) {
                words.setOnClickListener {
                    host.select(item!!.id)
                    if (choosing()) refresh() else dismiss()
                }
            }
            up = action("↑", INK)
            down = action("↓", INK)
            remove = action("移除", if (bounded) WorkbenchUi.DANGER else 0xffffafa1.toInt())
            if (bounded) {
                up.background = WorkbenchUi.touch(activity, 0, 10f)
                down.background = WorkbenchUi.touch(activity, 0, 10f)
                remove.background = WorkbenchUi.touch(activity, 0, 10f)
            }
            up.setOnClickListener {
                host.move(item!!.id, -1)
                refresh()
            }
            down.setOnClickListener {
                host.move(item!!.id, 1)
                refresh()
            }
            remove.setOnClickListener {
                host.remove(item!!.id)
                refresh()
            }
            addView(up, LinearLayout.LayoutParams(dp(36f), dp(44f)))
            addView(down, LinearLayout.LayoutParams(dp(36f), dp(44f)))
            addView(remove, LinearLayout.LayoutParams(dp(48f), dp(44f)))
        }

        fun bind(value: Item, position: Int) {
            item = value
            label.text = value.name
            detail.text = detailText()
            detail.setTextColor(if (value.primary && !folder) ACCENT else MUTED)
            up.contentDescription = "上移" + value.name
            down.contentDescription = "下移" + value.name
            remove.contentDescription = "移除" + value.name
            up.isEnabled = if (choosing()) position > 0 else value.slot > 1
            down.isEnabled = if (choosing()) {
                position < selection.size - 1
            } else {
                value.slot > 0 && value.slot < value.cardCount - 1
            }
            up.alpha = if (up.isEnabled) 1f else .35f
            down.alpha = if (down.isEnabled) 1f else .35f
            bindIcon()
        }

        private fun detailText(): String {
            val value = item!!
            if (folder) {
                return if (value.failed) "暂不可用 · 位置 " + (value.slot + 1) else "位置 " + (value.slot + 1)
            }
            if (pinning) return "固定应用 " + (value.slot + 1)
            if (choosing()) return if (value.primary) "默认主应用" else "侧栏应用 " + value.slot
            if (value.failed) return "无法打开 · 可移除后重试"
            if (!value.ready) return "正在打开…"
            return if (value.primary) "主卡片" else "侧卡片 " + value.slot
        }

        fun bindIcon() {
            renderIcon(icon, item!!.component, true)
        }
    }

    private fun row(): LinearLayout {
        val layout = LinearLayout(activity)
        layout.gravity = Gravity.CENTER_VERTICAL
        return layout
    }

    private fun action(value: String, color: Int): Button {
        val button = Button(activity)
        button.text = value
        button.setTextColor(color)
        button.textSize = 13f
        button.isAllCaps = false
        button.setPadding(0, 0, 0, 0)
        button.minWidth = 0
        button.minimumWidth = 0
        button.setBackgroundColor(Color.TRANSPARENT)
        return button
    }

    private fun text(value: String, sp: Int, color: Int): TextView {
        val view = TextView(activity)
        view.text = value
        view.textSize = sp.toFloat()
        view.setTextColor(color)
        return view
    }

    private fun dp(value: Float): Int = (value * activity.resources.displayMetrics.density).roundToInt()

    private fun round(color: Int, radius: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    companion object {
        @JvmField val INK = WorkbenchUi.INK
        @JvmField val MUTED = WorkbenchUi.MUTED
        @JvmField val ACCENT = WorkbenchUi.ACCENT
        @JvmField val TILE = Color.rgb(52, 59, 69)
    }
}
