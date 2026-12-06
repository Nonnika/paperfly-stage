package cn.paperfly.workbench.stage

import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.DockEntry
import cn.paperfly.workbench.model.WorkspaceOptions

/** Stable Dock rows. A shortcut binds one running instance while other instances remain visible. */
internal object DockModel {
    const val PINNED = 0
    const val RUNNING = 1
    const val RECENT = 2

    class Window(id: Int, component: String) {
        @JvmField val id: Int = id
        @JvmField val component: String
        @JvmField val packageName: String

        init {
            val target = AppTarget(component)
            this.component = target.component
            packageName = target.packageName
        }
    }

    class Entry(
        @JvmField val id: Int,
        @JvmField val section: Int,
        @JvmField val key: String,
        @JvmField val component: String?,
        @JvmField val fixed: DockEntry?,
        @JvmField val children: List<Entry>,
    )

    @JvmStatic
    fun entries(pins: List<String>, windows: List<Window>, recent: List<String>): List<Entry> =
        entries(WorkspaceOptions(pins, emptyList(), emptySet(), true, false), windows, recent)

    @JvmStatic
    fun entries(options: WorkspaceOptions, windows: List<Window>, recent: List<String>): List<Entry> {
        val result = ArrayList<Entry>()
        val bound = HashSet<Int>()
        val firstWindow = HashMap<String, Window>()
        for (window in windows) firstWindow.putIfAbsent(window.packageName, window)

        for (fixed in options.dockEntries) {
            if (fixed.isFolder()) {
                val children = fixed.members.map { shortcut(it, null, firstWindow, bound) }
                result.add(Entry(-1, PINNED, fixed.id, null, fixed, java.util.Collections.unmodifiableList(children)))
            } else {
                result.add(shortcut(fixed.component!!, fixed, firstWindow, bound))
            }
        }
        for (window in windows) {
            if (!bound.contains(window.id)) {
                result.add(Entry(window.id, RUNNING, "window:" + window.id, window.component, null, emptyList()))
            }
        }
        val packages = HashSet(firstWindow.keys)
        var count = 0
        for (value in recent) {
            val app = try {
                AppTarget(value)
            } catch (_: IllegalArgumentException) {
                continue
            }
            if (options.dockLocation(app.component) != null || !packages.add(app.packageName)) continue
            result.add(Entry(-1, RECENT, "app:" + app.packageName, app.component, null, emptyList()))
            if (++count == 3) break
        }
        return result
    }

    private fun shortcut(
        component: String,
        fixed: DockEntry?,
        firstWindow: Map<String, Window>,
        bound: MutableSet<Int>,
    ): Entry {
        val app = AppTarget(component)
        val window = firstWindow[app.packageName]
        if (window != null) bound.add(window.id)
        return Entry(
            window?.id ?: -1, PINNED, "app:" + app.packageName,
            app.component, fixed, emptyList(),
        )
    }
}
