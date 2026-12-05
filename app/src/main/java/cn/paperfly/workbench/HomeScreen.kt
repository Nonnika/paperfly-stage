package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import java.util.Collections
import kotlin.math.max
import kotlin.math.min

/** Responsive Aero Frosted home presentation. Actions are delegated; no persistence or live-window operations. */
@SuppressLint("ViewConstructor")
internal class HomeScreen(c: Context, private val actions: Actions) : ScrollView(c), AutoCloseable {
    interface Actions {
        fun resume()
        fun recent()
        fun open(id: String)
        fun create()
        fun manage()
        fun activate()
        fun help()
        fun retry()
    }

    private val center: LinearLayout
    private val box: LinearLayout
    private val assetLoader = HomeAppAssets(c)
    private var assets: Map<String, HomeAppAssets.Entry> = emptyMap()
    private var library: WorkspaceLibrary? = null
    private var authorized = false
    private var loaded = false
    private var launching = false
    private var recentLoading = false
    private var closed = false
    private var error: String? = null
    private var presentation: HomePresentation = HomePresentation.create(false, false, false, false, false, false, null)
    private var status: TextView? = null
    private var resume: Button? = null
    private var recent: Button? = null
    private val configurationActions = ArrayList<View>()
    private val openActions = ArrayList<View>()
    private var lastWidth = 0

    init {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        setBackgroundColor(paper())
        center = column()
        center.gravity = Gravity.CENTER_HORIZONTAL
        addView(center)
        box = column()
        center.addView(box, LinearLayout.LayoutParams(-1, -2))
        render()
    }

    private fun dark(): Boolean = isDark(context)

    private fun paper(): Int = paperColor(context)

    private fun ink(): Int = inkColor(context)

    private fun muted(): Int = if (dark()) 0xff9ca2ac.toInt() else MUTED

    private fun cardBg(): Int = if (dark()) 0xff191c21.toInt() else 0xffffffff.toInt()

    private fun cardBorder(): Int = if (dark()) 0x1effffff else 0x1414161a

    private fun emptyBg(): Int = if (dark()) 0xff15181d.toInt() else 0xffeceef1.toInt()

    private fun accentInk(): Int = if (dark()) 0xfff2f4f7.toInt() else 0xff1e2228.toInt()

    fun library(value: WorkspaceLibrary) {
        library = value
        error = null
        render()
        assetLoader.load(value) { result ->
            assets = result
            render()
        }
    }

    fun error(message: String) {
        error = message
        render()
    }

    fun state(authorized: Boolean, loaded: Boolean, launching: Boolean, recentLoading: Boolean) {
        this.authorized = authorized
        this.loaded = loaded
        this.launching = launching
        this.recentLoading = recentLoading
        updateState()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != lastWidth) {
            lastWidth = w
            post { if (!closed) render() }
        }
    }

    private fun render() {
        val scroll = scrollY
        box.removeAllViews()
        configurationActions.clear()
        openActions.clear()
        setBackgroundColor(paper())
        val width = if (this.width > 0) this.width else resources.displayMetrics.widthPixels
        val panelWidth = min(width, dp(1080f))
        val wide = panelWidth >= dp(840f)
        val small = panelWidth < dp(540f) ||
            resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        (box.layoutParams as LinearLayout.LayoutParams).width = panelWidth
        val padding = if (small) 20 else if (wide) 36 else 28
        box.setPadding(dp(padding.toFloat()), dp(22f), dp(padding.toFloat()), dp(28f))
        header(small)
        val hero = hero(small)
        val heroParams = LinearLayout.LayoutParams(-1, -2)
        heroParams.topMargin = dp(24f)
        box.addView(hero, heroParams)
        sectionHeading(small)
        val current = library
        if (current == null) {
            add(box, text(R.string.home_loading, 14, muted(), false), 24f)
        } else if (current.saved.isEmpty()) {
            add(box, emptySets(small), 18f)
        } else {
            savedSets(panelWidth - dp(2f * padding))
        }
        updateState()
        box.requestLayout()
        post { if (!closed) scrollTo(0, scroll) }
    }

    private fun header(small: Boolean) {
        val header = row()
        val mark = ImageView(context)
        mark.setImageResource(R.drawable.ic_workbench)
        mark.scaleType = ImageView.ScaleType.FIT_CENTER
        mark.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        header.addView(mark, LinearLayout.LayoutParams(dp(46f), dp(46f)))
        val words = column()
        words.addView(text(R.string.home_name, if (small) 21 else 24, ink(), true))
        if (!small) add(words, text(R.string.home_tagline, 12, muted(), false), 5f)
        val wl = LinearLayout.LayoutParams(0, -2, 1f)
        wl.leftMargin = dp(14f)
        header.addView(words, wl)
        val pill = text("", 12, ink(), true)
        pill.gravity = Gravity.CENTER
        pill.setPadding(dp(14f), 0, dp(14f), 0)
        pill.setOnClickListener { actions.activate() }
        pill.isFocusable = true
        header.addView(pill, LinearLayout.LayoutParams(-2, dp(42f)))
        status = pill
        val help = ImageButton(context)
        help.setImageDrawable(WorkbenchIcon(WorkbenchIcon.Kind.MORE, ink()))
        help.setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
        help.background = touch(0, 24f)
        help.contentDescription = s(R.string.home_help)
        help.tooltipText = s(R.string.home_help)
        help.setOnClickListener { actions.help() }
        val hp = LinearLayout.LayoutParams(dp(46f), dp(46f))
        hp.leftMargin = dp(6f)
        header.addView(help, hp)
        box.addView(header)
    }

    private fun hero(small: Boolean): View {
        val hero = column()
        hero.setPadding(dp(26f), dp(26f), dp(26f), dp(26f))
        val background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xff1e2127.toInt(), 0xff171a1f.toInt(), 0xff121418.toInt()),
        )
        background.cornerRadius = dp(26f).toFloat()
        background.setStroke(max(1, dp(.75f)), 0x26ffffff)
        hero.background = background
        hero.elevation = dp(8f).toFloat()

        val current = library?.current
        val empty = current != null && current.cards.isEmpty()
        val connect = presentation.connecting() && error == null
        val content = if (small) column() else row()
        content.gravity = Gravity.CENTER_VERTICAL
        val words = column()
        words.addView(
            text(
                if (connect || empty || error != null) R.string.home_workspace else R.string.home_last,
                12, 0xffb4bac4.toInt(), true,
            ),
        )
        add(
            words,
            text(
                when {
                    connect -> R.string.home_connect_title
                    error != null -> R.string.home_error_title
                    empty -> R.string.home_empty_title
                    else -> R.string.home_continue_title
                },
                if (small) 25 else 28, 0xfff5f6f8.toInt(), true,
            ),
            12f,
        )
        val detail = when {
            connect -> s(R.string.home_activation_detail)
            error != null -> error!!
            current == null -> s(R.string.home_loading)
            empty -> s(
                if (library!!.autoImportRecentApps) R.string.home_empty_auto_import_detail else R.string.home_empty_detail,
            )
            else -> summary(current)
        }
        val description = text(detail, 13, 0xffc8cdd6.toInt(), false)
        description.maxLines = if (error != null) 4 else 2
        description.ellipsize = TextUtils.TruncateAt.END
        description.setLineSpacing(dp(4f).toFloat(), 1f)
        add(words, description, 10f)
        if (presentation.showWorkspace && current != null && !empty) {
            add(words, text(countLabel(current), 11, 0xffdce0e7.toInt(), true), 8f)
        }
        if (small && presentation.showWorkspace && current != null && !empty) {
            add(words, appStrip(current), 16f)
        }

        val entryActions = if (small) column() else row()
        if (small) entryActions.gravity = Gravity.CENTER_HORIZONTAL
        val resumeButton = button(R.string.home_continue, SOFT, WorkbenchUi.ON_ACCENT)
        glyph(resumeButton, WorkbenchIcon.Kind.NEXT, WorkbenchUi.ON_ACCENT)
        resumeButton.setOnClickListener { primaryAction(presentation) }
        resume = resumeButton
        entryActions.addView(
            resumeButton,
            LinearLayout.LayoutParams(if (small) -1 else -2, dp(48f)),
        )
        val recentButton = button(R.string.home_recent_action, 0x1effffff, 0xfff0f5fc.toInt())
        recentButton.gravity = Gravity.CENTER
        recentButton.background = WorkbenchUi.touchBorder(context, 0x1cffffff, 0x28ffffff, 14f)
        glyph(recentButton, WorkbenchIcon.Kind.NEXT, 0xfff0f5fc.toInt())
        recentButton.setOnClickListener { actions.recent() }
        recent = recentButton
        val recentParams = LinearLayout.LayoutParams(-2, dp(48f))
        recentParams.leftMargin = if (small) 0 else dp(10f)
        recentParams.topMargin = if (small) dp(10f) else 0
        entryActions.addView(recentButton, recentParams)
        add(words, entryActions, 22f)

        if (small || !presentation.showWorkspace) {
            content.addView(words, LinearLayout.LayoutParams(-1, -2))
        } else {
            content.addView(words, LinearLayout.LayoutParams(0, -2, 1.08f))
            val preview = HomeWorkspacePreview(context, current, assets)
            val pp = LinearLayout.LayoutParams(0, dp(206f), 1f)
            pp.leftMargin = dp(12f)
            content.addView(preview, pp)
        }
        hero.addView(content, LinearLayout.LayoutParams(-1, -2))
        return hero
    }

    private fun appStrip(definition: WorkspaceDefinition): View {
        val strip = row()
        var count = 0
        for (card in definition.cards) {
            for (app in card.apps) {
                if (count >= 5) continue
                count++
                val icon = appIcon(app, 38)
                icon.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                val ip = LinearLayout.LayoutParams(dp(38f), dp(38f))
                if (count > 1) ip.leftMargin = dp(8f)
                strip.addView(icon, ip)
            }
        }
        return strip
    }

    private fun sectionHeading(small: Boolean) {
        val heading = if (small) column() else row()
        val labels = column()
        labels.addView(text(R.string.home_sets, 21, ink(), true))
        add(labels, text(R.string.home_saved_hint, 12, muted(), false), 5f)
        val controls = row()
        val manage = button(R.string.home_manage, 0, muted())
        manage.setOnClickListener { actions.manage() }
        configurationActions.add(manage)
        controls.addView(manage)
        val currentLibrary = library
        if (currentLibrary != null && currentLibrary.saved.isNotEmpty()) {
            val create = button(R.string.home_new, if (dark()) 0x1effffff else 0xffe4e6eb.toInt(), accentInk())
            glyph(create, WorkbenchIcon.Kind.PLUS, accentInk())
            create.contentDescription = s(R.string.home_new_accessibility)
            create.setOnClickListener { actions.create() }
            configurationActions.add(create)
            controls.addView(create)
        }
        if (small) {
            heading.addView(labels, LinearLayout.LayoutParams(-1, -2))
            controls.gravity = Gravity.END
            add(heading, controls, 10f)
        } else {
            heading.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            heading.addView(controls)
        }
        add(box, heading, 28f)
    }

    private fun emptySets(small: Boolean): View {
        val empty = LinearLayout(context)
        empty.orientation = if (small) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        empty.gravity = Gravity.CENTER_VERTICAL
        empty.setPadding(dp(24f), dp(24f), dp(24f), dp(24f))
        val bg = shape(emptyBg(), 22f)
        bg.setStroke(max(1, dp(1f)), cardBorder())
        empty.background = bg
        val badge = FrameLayout(context)
        badge.background = shape(if (dark()) 0x18ffffff else 0xffe0e3e8.toInt(), 14f)
        badge.addView(
            icon(WorkbenchIcon.Kind.COLLECTION, accentInk()),
            FrameLayout.LayoutParams(dp(24f), dp(24f), Gravity.CENTER),
        )
        empty.addView(badge, LinearLayout.LayoutParams(dp(48f), dp(48f)))
        val words = column()
        words.addView(text(R.string.home_sets_empty, 17, ink(), true))
        val detail = text(R.string.home_sets_detail, 13, muted(), false)
        detail.setLineSpacing(dp(4f).toFloat(), 1f)
        add(words, detail, 6f)
        val wp = LinearLayout.LayoutParams(if (small) -1 else 0, -2, if (small) 0f else 1f)
        wp.leftMargin = if (small) 0 else dp(18f)
        wp.topMargin = if (small) dp(12f) else 0
        empty.addView(words, wp)
        val create = button(R.string.home_new, cardBg(), accentInk())
        glyph(create, WorkbenchIcon.Kind.PLUS, accentInk())
        create.contentDescription = s(R.string.home_new_accessibility)
        create.setOnClickListener { actions.create() }
        configurationActions.add(create)
        val cp = LinearLayout.LayoutParams(-2, dp(48f))
        cp.leftMargin = if (small) 0 else dp(20f)
        cp.topMargin = if (small) dp(16f) else 0
        empty.addView(create, cp)
        return empty
    }

    private fun savedSets(width: Int) {
        val currentLibrary = library ?: return
        val columns = if (width >= dp(900f)) 3 else if (width >= dp(560f)) 2 else 1
        var start = 0
        while (start < currentLibrary.saved.size) {
            val row = LinearLayout(context)
            for (i in 0 until columns) {
                val index = start + i
                val tile = if (index < currentLibrary.saved.size) {
                    setTile(currentLibrary.saved[index])
                } else {
                    View(context)
                }
                val lp = LinearLayout.LayoutParams(0, -2, 1f)
                if (i > 0) lp.leftMargin = dp(16f)
                row.addView(tile, lp)
            }
            add(box, row, 16f)
            start += columns
        }
    }

    private fun setTile(definition: WorkspaceDefinition): View {
        val tile = column()
        tile.setPadding(dp(22f), dp(22f), dp(22f), dp(20f))
        val fill = shape(cardBg(), 22f)
        fill.setStroke(max(1, dp(.75f)), cardBorder())
        tile.background = RippleDrawable(
            ColorStateList.valueOf(if (dark()) 0x22ffffff else 0x142864b8),
            fill, shape(0xffffffff.toInt(), 22f),
        )
        tile.minimumHeight = dp(174f)
        val icons = row()
        var count = 0
        for (card in definition.cards) {
            for (app in card.apps) {
                if (count >= 4) continue
                count++
                val icon = appIcon(app, 36)
                icon.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                val ip = LinearLayout.LayoutParams(dp(36f), dp(36f))
                if (count > 1) ip.leftMargin = dp(10f)
                icons.addView(icon, ip)
            }
        }
        icons.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        icons.addView(
            icon(WorkbenchIcon.Kind.NEXT, muted()),
            LinearLayout.LayoutParams(dp(18f), dp(18f)),
        )
        tile.addView(icons)
        val title = text(definition.name, 18, ink(), true)
        title.maxLines = 2
        title.ellipsize = TextUtils.TruncateAt.END
        add(tile, title, 18f)
        val apps = text(summary(definition), 12, muted(), false)
        apps.maxLines = 2
        apps.ellipsize = TextUtils.TruncateAt.END
        apps.setLineSpacing(dp(3f).toFloat(), 1f)
        add(tile, apps, 7f)
        add(tile, text(countLabel(definition), 11, accentInk(), true), 10f)
        tile.contentDescription = resources.getString(R.string.home_set_open, definition.name, appCount(definition))
        tile.isFocusable = true
        tile.setOnClickListener {
            if (authorized) actions.open(definition.id) else actions.activate()
        }
        openActions.add(tile)
        return tile
    }

    private fun appIcon(app: AppTarget, size: Int): ImageView {
        val view = ImageView(context)
        val asset = assets[app.component]
        if (asset != null && asset.icon != null) {
            view.setImageBitmap(asset.icon)
        } else {
            view.setImageDrawable(WorkbenchIcon(WorkbenchIcon.Kind.APPS, accentInk()))
        }
        return view
    }

    private fun primaryAction(value: HomePresentation) {
        when (value.primary) {
            HomePresentation.Primary.RETRY -> actions.retry()
            HomePresentation.Primary.ACTIVATE -> actions.activate()
            HomePresentation.Primary.OPEN, HomePresentation.Primary.CONTINUE -> actions.resume()
            HomePresentation.Primary.LOADING -> {}
        }
    }

    private fun updateState() {
        val pill = status ?: return
        val currentLibrary = library
        val hasCurrent = currentLibrary != null && currentLibrary.current.cards.isNotEmpty()
        val autoImportRecentApps = currentLibrary != null && currentLibrary.autoImportRecentApps
        val previous = presentation
        presentation = HomePresentation.create(
            authorized, loaded, launching, recentLoading, hasCurrent, autoImportRecentApps, error,
        )
        if (previous.primary != presentation.primary || previous.showWorkspace != presentation.showWorkspace) {
            render()
            return
        }
        pill.setText(if (authorized) R.string.home_ready else R.string.home_inactive)
        val dotColor = if (authorized) {
            if (dark()) WorkbenchUi.SUCCESS else 0xff168a56.toInt()
        } else {
            if (dark()) 0xfff2b45a.toInt() else 0xffb56e18.toInt()
        }
        val pillBg = if (authorized) {
            if (dark()) 0x205ce0a0 else 0x18168a56
        } else {
            if (dark()) 0x20f2b45a else 0x18b56e18
        }
        val pillBorder = if (authorized) {
            if (dark()) 0x445ce0a0 else 0x30168a56
        } else {
            if (dark()) 0x44f2b45a else 0x30b56e18
        }
        pill.setTextColor(dotColor)
        val pillBackground = shape(pillBg, 21f)
        pillBackground.setStroke(max(1, dp(.75f)), pillBorder)
        pill.background = RippleDrawable(
            ColorStateList.valueOf(0x20ffffff), pillBackground, shape(0xffffffff.toInt(), 21f),
        )
        val dot = GradientDrawable()
        dot.shape = GradientDrawable.OVAL
        dot.setColor(dotColor)
        dot.setSize(dp(7f), dp(7f))
        dot.setBounds(0, 0, dp(7f), dp(7f))
        pill.setCompoundDrawablesRelative(dot, null, null, null)
        pill.compoundDrawablePadding = dp(8f)
        val primaryText = when {
            presentation.primaryOpening -> R.string.home_opening
            presentation.primary == HomePresentation.Primary.RETRY -> R.string.home_retry
            presentation.primary == HomePresentation.Primary.ACTIVATE -> R.string.home_activate_enter
            presentation.primary == HomePresentation.Primary.OPEN -> R.string.home_start
            presentation.primary == HomePresentation.Primary.LOADING -> R.string.home_loading
            else -> R.string.home_continue
        }
        resume?.setText(primaryText)
        resume?.contentDescription = resume?.text
        recent?.setText(if (presentation.recentOpening) R.string.home_recent_loading else R.string.home_recent_action)
        recent?.visibility = if (presentation.showRecent) VISIBLE else GONE
        resume?.let { enable(it, presentation.primaryEnabled()) }
        recent?.let { enable(it, presentation.recentEnabled()) }
        for (v in openActions) enable(v, presentation.actionsEnabled)
        for (v in configurationActions) enable(v, presentation.actionsEnabled)
    }

    override fun close() {
        closed = true
        assetLoader.close()
    }

    private fun countLabel(definition: WorkspaceDefinition): String {
        val split = definition.cards.any { it.apps.size > 1 }
        return resources.getString(
            if (split) R.string.home_split_count else R.string.home_apps_count, appCount(definition),
        )
    }

    private fun summary(definition: WorkspaceDefinition): String {
        if (assets.isEmpty() && appCount(definition) > 0) return s(R.string.home_loading_apps)
        val labels = ArrayList<String>()
        for (card in definition.cards) {
            for (app in card.apps) {
                val entry = assets[app.component]
                labels.add(if (entry == null) app.packageName else entry.label)
            }
        }
        return TextUtils.join(" · ", labels)
    }

    private fun enable(v: View, enabled: Boolean) {
        v.isEnabled = enabled
        v.alpha = if (enabled) 1f else .45f
    }

    private fun dp(value: Float): Int = WorkbenchUi.dp(context, value)

    private fun s(id: Int): String = resources.getString(id)

    private fun column(): LinearLayout {
        val v = LinearLayout(context)
        v.orientation = LinearLayout.VERTICAL
        return v
    }

    private fun row(): LinearLayout {
        val v = LinearLayout(context)
        v.gravity = Gravity.CENTER_VERTICAL
        return v
    }

    private fun text(id: Int, sp: Int, color: Int, medium: Boolean): TextView = text(s(id), sp, color, medium)

    private fun text(value: String, sp: Int, color: Int, medium: Boolean): TextView {
        val t = WorkbenchUi.text(context, value, sp, color)
        if (medium) t.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        return t
    }

    private fun shape(color: Int, radius: Float): GradientDrawable = WorkbenchUi.shape(context, color, radius)

    private fun touch(color: Int, radius: Float): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf(if (dark()) 0x20ffffff else 0x18344153),
        shape(color, radius), shape(0xffffffff.toInt(), radius),
    )

    private fun icon(kind: WorkbenchIcon.Kind, color: Int): ImageView = WorkbenchUi.icon(context, kind, color)

    private fun button(id: Int, color: Int, ink: Int): Button {
        val b = WorkbenchUi.button(context, s(id), false)
        b.setTextColor(ink)
        b.background = touch(color, 14f)
        b.textSize = 13f
        return b
    }

    private fun glyph(b: Button, kind: WorkbenchIcon.Kind, color: Int) {
        val icon = WorkbenchIcon(kind, color)
        icon.setBounds(0, 0, dp(17f), dp(17f))
        b.setCompoundDrawablesRelative(null, null, icon, null)
        b.compoundDrawablePadding = dp(8f)
    }

    private fun add(parent: LinearLayout, child: View, top: Float) {
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = dp(top)
        parent.addView(child, lp)
    }

    companion object {
        const val PAPER = 0xfff4f5f7.toInt()
        const val INK = 0xff14161a.toInt()
        const val MUTED = 0xff606670.toInt()
        const val GRAPHITE = 0xff252930.toInt()
        const val SOFT = 0xfff2f4f7.toInt()

        @JvmStatic
        fun isDark(c: Context): Boolean =
            (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

        @JvmStatic
        fun paperColor(c: Context): Int = if (isDark(c)) 0xff101216.toInt() else PAPER

        @JvmStatic
        fun inkColor(c: Context): Int = if (isDark(c)) 0xfff5f6f8.toInt() else INK

        @JvmStatic
        private fun appCount(definition: WorkspaceDefinition): Int =
            definition.cards.sumOf { it.apps.size }
    }
}
