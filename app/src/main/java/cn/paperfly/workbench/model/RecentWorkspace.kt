package cn.paperfly.workbench.model

/** Recent apps lead the current draft; existing cards (including unavailable apps) remain intact. */
object RecentWorkspace {
    const val ENTRY_LIMIT = 5

    @JvmStatic
    fun merge(previous: WorkspaceDefinition, components: List<String>): WorkspaceDefinition {
        val draft = WorkspaceDraft(previous)
        val order = ArrayList<String>()
        val packages = HashSet<String>()
        for (component in components) {
            if (packages.size >= ENTRY_LIMIT) break
            val app = try {
                AppTarget(component)
            } catch (_: IllegalArgumentException) {
                continue
            }
            if (!packages.add(app.packageName)) continue
            // Preserve the saved identity/entry point of any app already in a card.
            var existing: String? = null
            for (card in previous.cards) for (member in card.apps) {
                if (member.packageName == app.packageName) existing = member.id
            }
            if (existing == null) {
                draft.add(app.component)
                existing = app.component
            }
            order.add(existing)
        }
        if (order.isEmpty()) return previous
        draft.orderVisible(order)
        val cards = ArrayList(draft.snapshot().cards)
        cards[0] = cards[0].withFocus(order[0])
        var options = previous.options
        for (id in order) options = options.minimized(id, false)
        return previous.withCards(cards).withOptions(options)
    }
}
