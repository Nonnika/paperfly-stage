package cn.paperfly.workbench.stage

import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.SplitWeights
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceDraft
import java.util.UUID
import kotlin.math.abs

/** Session-only window bindings and card-level commands. No Android or rendering dependencies. */
internal class CardSession {
    private var draft: WorkspaceDraft? = null
    private val bindings = LinkedHashMap<Int, String>()
    private var cached: WorkspaceDefinition? = null
    private var revision = 0
    private var cachedRevision = -1
    private val componentCards = HashMap<String, WorkspaceCard>()
    private val activeCache = ArrayList<WorkspaceCard>()

    private fun ensure() {
        val value = draft?.snapshot()
        if (value === cached && revision == cachedRevision) return
        cached = value
        cachedRevision = revision
        componentCards.clear()
        activeCache.clear()
        if (value == null) return
        for (card in value.cards) {
            var available = false
            for (app in card.apps) {
                componentCards[app.id] = card
                if (bindings.containsValue(app.id)) available = true
            }
            if (available) activeCache.add(card)
        }
    }

    fun bind(draft: WorkspaceDraft) {
        this.draft = draft
        bindings.clear()
        revision++
    }

    fun add(id: Int, component: String) {
        bindings[id] = if (component.contains("/")) AppTarget(component).id else component
        revision++
    }

    fun card(id: Int): WorkspaceCard? {
        ensure()
        return componentCards[bindings[id]]
    }

    private fun active(): List<WorkspaceCard> {
        ensure()
        return activeCache
    }

    fun size(): Int = active().size

    fun activeCardIds(): List<String> = active().map { it.id }

    fun slotOf(id: Int): Int {
        val card = card(id) ?: return -1
        return active().indexOf(card)
    }

    fun primaryCard(id: Int): Boolean = slotOf(id) == 0

    fun representative(id: Int): Int {
        val card = card(id) ?: return -1
        for (app in card.apps) for ((key, value) in bindings) if (value == app.id) return key
        return -1
    }

    fun primary(): Int {
        val cards = active()
        if (cards.isEmpty()) return -1
        val card = cards[0]
        for ((key, value) in bindings) if (value == card.focusedWindowId) return key
        for ((key, value) in bindings) if (card.apps.any { it.id == value }) return key
        return -1
    }

    fun select(id: Int): Boolean {
        val currentDraft = draft ?: return false
        val card = card(id) ?: return false
        val cards = ArrayList(currentDraft.snapshot().cards)
        val from = cards.indexOf(card)
        val binding = bindings[id]
        val changed = from != 0 || card.focusedWindowId != binding
        cards[from] = card.withFocus(binding!!)
        if (from != 0) java.util.Collections.swap(cards, 0, from)
        currentDraft.replace(currentDraft.snapshot().withCards(cards))
        return changed
    }

    fun remove(id: Int) {
        val component = bindings.remove(id)
        revision++
        if (component != null) draft?.removeWindow(component)
    }

    fun moveSide(id: Int, delta: Int): Boolean {
        val currentDraft = draft ?: return false
        val card = card(id) ?: return false
        if (abs(delta) != 1) return false
        val cards = ArrayList(currentDraft.snapshot().cards)
        val from = cards.indexOf(card)
        val to = from + delta
        if (from <= 0 || to <= 0 || to >= cards.size) return false
        java.util.Collections.swap(cards, from, to)
        currentDraft.replace(currentDraft.snapshot().withCards(cards))
        return true
    }

    fun mergeIntoPrimary(id: Int, horizontal: Boolean) {
        val currentDraft = draft ?: return
        val other = card(id) ?: return
        val main = card(primary()) ?: return
        if (other.id == main.id) return
        val apps = ArrayList(main.apps)
        apps.addAll(other.apps)
        val cards = ArrayList(currentDraft.snapshot().cards)
        cards.remove(other)
        cards[cards.indexOf(main)] = independent(
            main.withApps(apps, main.focusedWindowId, SplitWeights.join(main.paneWeights, other.paneWeights)),
            horizontal,
        )
        currentDraft.replace(currentDraft.snapshot().withCards(cards))
    }

    fun splitPrimary() {
        val currentDraft = draft ?: return
        val card = card(primary()) ?: return
        if (card.apps.size == 1) return
        val cards = ArrayList(currentDraft.snapshot().cards)
        val at = cards.indexOf(card)
        cards.removeAt(at)
        for ((i, app) in card.apps.withIndex()) {
            cards.add(
                at + i,
                WorkspaceCard.single(if (i == 0) card.id else UUID.randomUUID().toString(), app),
            )
        }
        currentDraft.replace(currentDraft.snapshot().withCards(cards))
    }

    fun splitOptions(firstWeight: Float, axis: Int) {
        val currentDraft = draft ?: return
        val card = card(primary()) ?: return
        val cards = ArrayList(currentDraft.snapshot().cards)
        cards[cards.indexOf(card)] = card.withSplit(firstWeight, axis)
        currentDraft.replace(currentDraft.snapshot().withCards(cards))
    }

    fun splitOptions(weights: List<Float>, axis: Int) {
        val card = card(primary()) ?: return
        replace(card, card.withSplit(weights, axis))
    }

    fun freeform(id: Int, value: Boolean) {
        val card = card(id)
        if (card != null) replace(card, card.withFreeform(value))
    }

    fun place(id: Int, value: WindowPlacement) {
        val card = card(id) ?: return
        replace(card, card.withPlacement(bindings.getValue(id), value))
    }

    private fun replace(before: WorkspaceCard, after: WorkspaceCard) {
        val currentDraft = draft ?: return
        val cards = ArrayList(currentDraft.snapshot().cards)
        val at = cards.indexOf(before)
        if (at >= 0) {
            cards[at] = after
            currentDraft.replace(currentDraft.snapshot().withCards(cards))
        }
    }

    fun detach(id: Int): Boolean {
        val currentDraft = draft ?: return false
        val card = card(id) ?: return false
        if (card.apps.size < 2) return false
        val component = bindings.getValue(id)
        val apps = ArrayList(card.apps)
        val target = apps.first { it.id == component }
        apps.remove(target)
        val cards = ArrayList(currentDraft.snapshot().cards)
        val at = cards.indexOf(card)
        cards[at] = card.withApps(
            apps,
            if (card.focusedWindowId == component) apps[0].id else card.focusedWindowId,
        )
        cards.add(at + 1, WorkspaceCard.single(UUID.randomUUID().toString(), target).withFreeform(card.freeform))
        currentDraft.replace(currentDraft.snapshot().withCards(cards))
        return true
    }

    fun moveMember(id: Int, targetId: Int, horizontal: Boolean) {
        val currentDraft = draft ?: return
        val source = card(id) ?: return
        val target = card(targetId) ?: return
        if (source.id == target.id) return
        val component = bindings.getValue(id)
        val app = source.apps.first { it.id == component }
        val cards = ArrayList(currentDraft.snapshot().cards)
        val remaining = ArrayList(source.apps)
        remaining.remove(app)
        if (remaining.isEmpty()) {
            cards.remove(source)
        } else {
            cards[cards.indexOf(source)] = source.withApps(
                remaining,
                if (source.focusedWindowId == component) remaining[0].id else source.focusedWindowId,
            )
        }
        val joined = ArrayList(target.apps)
        joined.add(app)
        cards[cards.indexOf(target)] = independent(target.withApps(joined, component), horizontal)
        currentDraft.replace(currentDraft.snapshot().withCards(cards))
    }

    /**
     * A merged group must not look or behave like a split: every member gets its own rectangle,
     * chrome and resize grip. The split shares only seed the first placements so the jump from
     * panes to independent windows is invisible.
     */
    private fun independent(card: WorkspaceCard, horizontal: Boolean): WorkspaceCard {
        if (card.freeform) return card
        val sideBySide = card.axis == 1 || (card.axis == 0 && horizontal)
        var result = card.withFreeform(true)
        var before = 0f
        for (app in card.apps) {
            val share = card.paneWeights.getValue(app.id)
            result = result.withPlacement(
                app.id,
                if (sideBySide) WindowPlacement.bounded(before, 0f, share, 1f)
                else WindowPlacement.bounded(0f, before, 1f, share),
            )
            before += share
        }
        return result
    }

    fun ids(): List<Int> = ArrayList(bindings.keys)
}
