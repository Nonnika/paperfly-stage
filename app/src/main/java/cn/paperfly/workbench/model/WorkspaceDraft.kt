package cn.paperfly.workbench.model

import java.util.UUID

/** Editable current recipe. Group membership and unavailable applications survive edits and loading. */
class WorkspaceDraft(definition: WorkspaceDefinition) {
    private var definition: WorkspaceDefinition = definition

    fun snapshot(): WorkspaceDefinition = definition

    fun components(): Array<String> =
        definition.cards.flatMap { it.apps }.map { it.component }.toTypedArray()

    fun targets(): Array<AppTarget> = definition.cards.flatMap { it.apps }.toTypedArray()

    fun addInstance(target: AppTarget) {
        for (card in definition.cards) for (app in card.apps) if (app.id == target.id) return
        this.definition = definition.withCards(definition.cards + WorkspaceCard.single(UUID.randomUUID().toString(), target))
    }

    fun removeWindow(id: String) {
        for (card in definition.cards) for (app in card.apps) {
            if (app.id == id) {
                removeTarget(app)
                return
            }
        }
    }

    fun add(component: String) {
        val app = AppTarget(component)
        val cards = ArrayList(definition.cards)
        for ((i, card) in cards.withIndex()) {
            val apps = ArrayList(card.apps)
            for ((j, existing) in apps.withIndex()) {
                if (existing.additionalInstance() || existing.packageName != app.packageName) continue
                if (existing == app) return
                apps[j] = app
                cards[i] = card.withApps(apps, if (card.focusedWindowId == existing.id) app.id else card.focusedWindowId)
                definition = definition.withCards(cards)
                return
            }
        }
        cards.add(WorkspaceCard.single(UUID.randomUUID().toString(), app))
        definition = definition.withCards(cards)
    }

    fun remove(component: String) {
        removeTarget(AppTarget(component))
    }

    private fun removeTarget(app: AppTarget) {
        val cards = ArrayList<WorkspaceCard>()
        for (card in definition.cards) {
            val apps = ArrayList(card.apps)
            if (!apps.remove(app)) {
                cards.add(card)
                continue
            }
            if (apps.isNotEmpty()) {
                cards.add(card.withApps(apps, if (card.focusedWindowId == app.id) apps[0].id else card.focusedWindowId))
            }
        }
        definition = definition.withCards(cards)
    }

    fun replace(value: WorkspaceDefinition) {
        definition = value
    }

    fun style(style: WorkspaceStyle) {
        definition = definition.withStyle(style)
    }

    fun options(options: WorkspaceOptions) {
        if (options != definition.options) definition = definition.withOptions(options)
    }

    fun orderVisible(components: List<String>) {
        val remaining = ArrayList(definition.cards)
        val ordered = ArrayList<WorkspaceCard>()
        for (component in components) {
            val canonical = if (component.contains("/")) AppTarget(component).id else component
            for (i in remaining.indices) {
                if (remaining[i].apps.any { it.id == canonical }) {
                    ordered.add(remaining.removeAt(i))
                    break
                }
            }
        }
        ordered.addAll(remaining)
        if (ordered != definition.cards) definition = definition.withCards(ordered)
    }
}
