package cn.paperfly.workbench.model

/** Serializable workspace recipe; first card is primary. Contains no View, Surface, Binder or task ID. */
class WorkspaceDefinition @JvmOverloads constructor(
    id: String?,
    @JvmField val name: String,
    cards: List<WorkspaceCard>,
    @JvmField val style: WorkspaceStyle,
    @JvmField val options: WorkspaceOptions = WorkspaceOptions.DEFAULT,
) {
    @JvmField val id: String
    @JvmField val cards: List<WorkspaceCard>

    init {
        this.id = WorkspaceCard.requireId(id)
        val ids = HashSet<String>()
        val packages = HashSet<String>()
        val windowIds = HashSet<String>()
        for (card in cards) {
            require(ids.add(card.id)) { "Duplicate card ID" }
            // Each explicit window has one owner; launcher selection still deduplicates default instances.
            for (app in card.apps) {
                require(windowIds.add(app.id)) { "App in multiple cards" }
                if (!app.additionalInstance()) require(packages.add(app.packageName)) { "App in multiple cards" }
            }
        }
        this.cards = java.util.Collections.unmodifiableList(ArrayList(cards))
        require(windowIds.containsAll(options.minimizedWindows)) { "Unknown minimized window" }
    }

    fun withCards(cards: List<WorkspaceCard>): WorkspaceDefinition {
        val ids = HashSet<String>()
        for (card in cards) for (app in card.apps) ids.add(app.id)
        return WorkspaceDefinition(id, name, cards, style, options.retainWindows(ids))
    }

    fun withOptions(options: WorkspaceOptions): WorkspaceDefinition =
        WorkspaceDefinition(id, name, cards, style, options)

    fun withStyle(style: WorkspaceStyle): WorkspaceDefinition =
        WorkspaceDefinition(id, name, cards, style, options)

    fun named(id: String, name: String): WorkspaceDefinition =
        WorkspaceDefinition(id, name, cards, style, options)

    override fun equals(other: Any?): Boolean = other is WorkspaceDefinition && id == other.id &&
        name == other.name && cards == other.cards && style == other.style && options == other.options

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "WorkspaceDefinition($id, '$name', ${cards.size} cards)"

    companion object {
        const val CURRENT_ID = "current"
    }
}
