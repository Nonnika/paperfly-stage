package cn.paperfly.workbench.model

import java.util.UUID

/** Persistent workspace preferences and legacy minimized IDs for compatibility. */
class WorkspaceOptions private constructor(
    entries: Collection<DockEntry>,
    recent: List<String>,
    minimized: Set<String>,
    @JvmField val dockVisible: Boolean,
    @JvmField val dockAutoHide: Boolean,
) {
    @JvmField val dockEntries: List<DockEntry>
    /** Standalone pins in their visible order. Folder membership also pins an app, see dockLocation. */
    @JvmField val pinnedApps: List<String>
    @JvmField val recentApps: List<String>
    @JvmField val minimizedWindows: Set<String>
    private val dockLocations: Map<String, DockEntry>

    constructor(pinned: List<String>, recent: List<String>, minimized: Set<String>, visible: Boolean, autoHide: Boolean) :
        this(asDockEntries(pinned), recent, minimized, visible, autoHide)

    init {
        val pins = ArrayList<String>()
        val locations = LinkedHashMap<String, DockEntry>()
        val ids = HashSet<String>()
        for (entry in entries) {
            require(ids.add(entry.id)) { "Invalid Dock entry identity" }
            if (entry.isFolder()) {
                for (member in entry.members) addLocation(locations, member, entry)
            } else {
                pins.add(entry.component!!)
                addLocation(locations, entry.component, entry)
            }
        }
        require(locations.size <= MAX_DOCK_APPS) { "Too many Dock entries" }
        dockEntries = java.util.Collections.unmodifiableList(ArrayList(entries))
        pinnedApps = java.util.Collections.unmodifiableList(pins)
        dockLocations = java.util.Collections.unmodifiableMap(locations)
        recentApps = DockEntry.shortcutComponents(recent, 8)
        require(minimized.size <= 1000 && minimized.none { it.isEmpty() }) { "Invalid minimized windows" }
        minimizedWindows = java.util.Collections.unmodifiableSet(LinkedHashSet(minimized))
    }

    fun dockEntry(id: String): DockEntry? = dockEntries.firstOrNull { it.id == id }

    fun dockLocation(component: String): DockEntry? = dockLocations[AppTarget(component).packageName]

    fun dockAppCount(): Int = dockLocations.size

    fun pin(component: String, value: Boolean): WorkspaceOptions {
        val target = AppTarget(component)
        val current = dockLocations[target.packageName]
        if (value && current != null && current.isFolder()) return this
        if (!value && current == null) return this
        val entries = ArrayList(dockEntries)
        if (current != null) {
            val index = entries.indexOf(current)
            val remaining = withoutPackages(current, setOf(target.packageName))
            if (remaining == null) entries.removeAt(index) else entries[index] = remaining
        }
        if (value) entries.add(DockEntry.app(target.component))
        return withEntries(entries)
    }

    fun movePin(from: Int, delta: Int): WorkspaceOptions {
        val to = from + delta
        if (!canMove(from, to, delta, pinnedApps.size)) return this
        val entries = ArrayList(dockEntries)
        val first = entries.indexOf(dockLocation(pinnedApps[from]))
        val second = entries.indexOf(dockLocation(pinnedApps[to]))
        java.util.Collections.swap(entries, first, second)
        return withEntries(entries)
    }

    fun moveDockEntry(id: String, delta: Int): WorkspaceOptions {
        val from = dockEntries.indexOf(dockEntry(id))
        val to = from + delta
        if (!canMove(from, to, delta, dockEntries.size)) return this
        val entries = ArrayList(dockEntries)
        java.util.Collections.swap(entries, from, to)
        return withEntries(entries)
    }

    fun createDockFolder(name: String, members: List<String>): WorkspaceOptions {
        val folder = DockEntry.folder(UUID.randomUUID().toString(), name, members)
        val moving = packages(folder.members)
        val entries = ArrayList<DockEntry>()
        var inserted = false
        for (entry in dockEntries) {
            val remaining = withoutPackages(entry, moving)
            if (!inserted && !entry.isFolder() && remaining == null) {
                entries.add(folder)
                inserted = true
            }
            if (remaining != null) entries.add(remaining)
        }
        if (!inserted) entries.add(folder)
        return withEntries(entries)
    }

    fun moveToDockFolder(folderId: String, component: String): WorkspaceOptions {
        val folder = dockEntry(folderId)
        if (folder == null || !folder.isFolder() || dockLocation(component) == folder) return this
        return editDockFolder(folderId, folder.name!!, folder.members + component)
    }

    fun editDockFolder(id: String, name: String, members: List<String>): WorkspaceOptions {
        val previous = dockEntry(id)
        if (previous == null || !previous.isFolder()) return this
        if (members.isEmpty()) return dissolveDockFolder(id)
        val folder = DockEntry.folder(id, name, members)
        val moving = packages(folder.members)
        val entries = ArrayList<DockEntry>()
        for (entry in dockEntries) {
            if (entry == previous) {
                entries.add(folder)
                for (member in previous.members) {
                    if (AppTarget(member).packageName !in moving) entries.add(DockEntry.app(member))
                }
            } else {
                val remaining = withoutPackages(entry, moving)
                if (remaining != null) entries.add(remaining)
            }
        }
        return withEntries(entries)
    }

    fun removeFromDockFolder(id: String, component: String): WorkspaceOptions {
        val folder = dockEntry(id)
        if (folder == null || !folder.isFolder() || dockLocation(component) != folder) return this
        val removing = AppTarget(component).packageName
        val members = folder.members.filterNot { AppTarget(it).packageName == removing }
        return editDockFolder(id, folder.name!!, members)
    }

    fun dissolveDockFolder(id: String): WorkspaceOptions {
        val folder = dockEntry(id)
        if (folder == null || !folder.isFolder()) return this
        val entries = ArrayList(dockEntries)
        val index = entries.indexOf(folder)
        entries.removeAt(index)
        entries.addAll(index, asDockEntries(folder.members))
        return withEntries(entries)
    }

    fun withEntries(entries: List<DockEntry>): WorkspaceOptions =
        if (entries == dockEntries) this
        else fromDockEntries(entries, recentApps, minimizedWindows, dockVisible, dockAutoHide)

    fun remember(component: String): WorkspaceOptions {
        val target = AppTarget(component)
        val recent = recentApps.filterNot { AppTarget(it).packageName == target.packageName }.toMutableList()
        recent.add(0, target.component)
        if (recent.size > 8) recent.removeAt(8)
        return if (recent == recentApps) this
        else fromDockEntries(dockEntries, recent, minimizedWindows, dockVisible, dockAutoHide)
    }

    fun minimized(id: String, value: Boolean): WorkspaceOptions {
        if (minimizedWindows.contains(id) == value) return this
        val ids = LinkedHashSet(minimizedWindows)
        if (value) ids.add(id) else ids.remove(id)
        return fromDockEntries(dockEntries, recentApps, ids, dockVisible, dockAutoHide)
    }

    fun retainWindows(valid: Set<String>): WorkspaceOptions {
        val ids = LinkedHashSet(minimizedWindows)
        ids.retainAll(valid)
        return if (ids == minimizedWindows) this
        else fromDockEntries(dockEntries, recentApps, ids, dockVisible, dockAutoHide)
    }

    fun visible(value: Boolean): WorkspaceOptions =
        if (value == dockVisible) this
        else fromDockEntries(dockEntries, recentApps, minimizedWindows, value, dockAutoHide)

    fun autoHide(value: Boolean): WorkspaceOptions =
        if (value == dockAutoHide) this
        else fromDockEntries(dockEntries, recentApps, minimizedWindows, dockVisible, value)

    fun recipe(): WorkspaceOptions = fromDockEntries(dockEntries, emptyList(), emptySet(), dockVisible, dockAutoHide)

    override fun equals(other: Any?): Boolean = other is WorkspaceOptions &&
        dockEntries == other.dockEntries && recentApps == other.recentApps &&
        minimizedWindows == other.minimizedWindows && dockVisible == other.dockVisible &&
        dockAutoHide == other.dockAutoHide

    override fun hashCode(): Int = java.util.Objects.hash(dockEntries, recentApps, minimizedWindows, dockVisible, dockAutoHide)

    companion object {
        const val MAX_DOCK_APPS = 24

        @JvmField
        val DEFAULT: WorkspaceOptions =
            fromDockEntries(emptyList(), emptyList(), emptySet(), true, false)

        @JvmStatic
        fun fromDockEntries(
            entries: List<DockEntry>,
            recent: List<String>,
            minimized: Set<String>,
            visible: Boolean,
            autoHide: Boolean,
        ): WorkspaceOptions = WorkspaceOptions(entries, recent, minimized, visible, autoHide)

        private fun asDockEntries(components: List<String>): List<DockEntry> =
            components.map { DockEntry.app(it) }

        private fun addLocation(locations: MutableMap<String, DockEntry>, component: String?, entry: DockEntry) {
            require(locations.put(AppTarget(component!!).packageName, entry) == null) { "Duplicate Dock application" }
        }

        private fun canMove(from: Int, to: Int, delta: Int, size: Int): Boolean =
            kotlin.math.abs(delta) == 1 && from >= 0 && to >= 0 && from < size && to < size

        private fun packages(components: List<String>): Set<String> =
            components.mapTo(HashSet()) { AppTarget(it).packageName }

        private fun withoutPackages(entry: DockEntry, packages: Set<String>): DockEntry? {
            if (!entry.isFolder()) {
                return if (AppTarget(entry.component!!).packageName in packages) null else entry
            }
            val remaining = entry.members.filterNot { AppTarget(it).packageName in packages }
            return when {
                remaining.size == entry.members.size -> entry
                remaining.isEmpty() -> null
                else -> DockEntry.folder(entry.id, entry.name, remaining)
            }
        }
    }
}
