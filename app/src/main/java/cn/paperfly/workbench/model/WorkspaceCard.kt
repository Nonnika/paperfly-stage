package cn.paperfly.workbench.model

import java.util.LinkedHashMap

/** A card is a group, including the existing one-app case. ID survives reordering/renaming. */
class WorkspaceCard(
    id: String,
    apps: List<AppTarget>,
    @JvmField val focusedWindowId: String,
    weights: Map<String, Float>,
    @JvmField val axis: Int,
    @JvmField val freeform: Boolean,
    placements: Map<String, WindowPlacement>,
) {
    @JvmField val id: String
    @JvmField val apps: List<AppTarget>
    /** Legacy accessor only; schema 8 persists all paneWeights instead. */
    @JvmField val firstWeight: Float
    @JvmField val paneWeights: Map<String, Float>
    @JvmField val weights: List<Float>
    @JvmField val placements: Map<String, WindowPlacement>

    constructor(id: String, apps: List<AppTarget>, focusedWindowId: String) :
        this(id, apps, focusedWindowId, SplitWeights.equal(apps), 0, false, emptyMap())

    constructor(id: String, apps: List<AppTarget>, focusedWindowId: String, firstWeight: Float, axis: Int) :
        this(id, apps, focusedWindowId, firstWeight, axis, false, emptyMap())

    constructor(
        id: String,
        apps: List<AppTarget>,
        focusedWindowId: String,
        firstWeight: Float,
        axis: Int,
        freeform: Boolean,
        placements: Map<String, WindowPlacement>,
    ) : this(id, apps, focusedWindowId, SplitWeights.legacy(apps, firstWeight), axis, freeform, placements)

    init {
        paneWeights = SplitWeights.validate(apps, weights)
        this.weights = java.util.Collections.unmodifiableList(ArrayList(paneWeights.values))
        val positions = LinkedHashMap<String, WindowPlacement>()
        for ((index, app) in apps.withIndex()) {
            positions[app.id] = placements[app.id] ?: WindowPlacement.initial(index, apps.size)
        }
        for (key in placements.keys) {
            require(apps.any { it.id == key }) { "Unknown placed member" }
        }
        this.placements = java.util.Collections.unmodifiableMap(positions)
        require(axis in 0..2) { "Invalid split" }
        firstWeight = if (apps.size == 1) .5f else this.weights[0]
        this.id = requireId(id)
        require(apps.isNotEmpty()) { "Empty card" }
        val packages = HashSet<String>()
        val windowIds = HashSet<String>()
        for (app in apps) {
            require(windowIds.add(app.id)) { "Duplicate app in card" }
            if (!app.additionalInstance()) require(packages.add(app.packageName)) { "Duplicate app in card" }
        }
        require(apps.any { it.id == focusedWindowId }) { "Focused app is not in card" }
        this.apps = java.util.Collections.unmodifiableList(ArrayList(apps))
    }

    fun effectiveFreeform(): Boolean = freeform && apps.size > 1

    fun withFocus(component: String): WorkspaceCard {
        val ordered = LinkedHashMap(placements)
        if (freeform && focusedWindowId != component) {
            val keys = placements.keys.sortedBy { placements[it]!!.order }.toMutableList()
            keys.remove(component)
            keys.add(component)
            for ((index, key) in keys.withIndex()) ordered[key] = placements[key]!!.withOrder(index)
        }
        return WorkspaceCard(id, apps, component, paneWeights, axis, freeform, ordered)
    }

    fun withApps(members: List<AppTarget>, focus: String): WorkspaceCard =
        withApps(members, focus, SplitWeights.reconcile(members, paneWeights))

    fun withApps(members: List<AppTarget>, focus: String, weights: Map<String, Float>): WorkspaceCard {
        val kept = LinkedHashMap<String, WindowPlacement>()
        for (member in members) placements[member.id]?.let { kept[member.id] = it }
        return WorkspaceCard(id, members, focus, weights, axis, freeform, kept)
    }

    fun withFreeform(value: Boolean): WorkspaceCard =
        WorkspaceCard(id, apps, focusedWindowId, paneWeights, axis, value, placements)

    fun withPlacement(component: String, placement: WindowPlacement): WorkspaceCard {
        val changed = LinkedHashMap(placements)
        changed[component] = placement.withOrder(placements.getValue(component).order)
        return WorkspaceCard(id, apps, focusedWindowId, paneWeights, axis, freeform, changed)
    }

    fun withSplit(weight: Float, direction: Int): WorkspaceCard =
        WorkspaceCard(id, apps, focusedWindowId, weight, direction, false, placements)

    fun withSplit(weights: List<Float>, direction: Int): WorkspaceCard =
        WorkspaceCard(id, apps, focusedWindowId, SplitWeights.ordered(apps, weights), direction, false, placements)

    override fun equals(other: Any?): Boolean = other is WorkspaceCard && id == other.id &&
        apps == other.apps && focusedWindowId == other.focusedWindowId &&
        paneWeights == other.paneWeights && axis == other.axis && freeform == other.freeform &&
        placements == other.placements

    override fun hashCode(): Int = id.hashCode()

    companion object {
        @JvmStatic
        fun single(id: String, app: AppTarget): WorkspaceCard =
            WorkspaceCard(id, listOf(app), app.id)

        @JvmStatic
        internal fun requireId(id: String?): String {
            require(id != null && id.trim().isNotEmpty()) { "Empty ID" }
            return id
        }
    }
}
