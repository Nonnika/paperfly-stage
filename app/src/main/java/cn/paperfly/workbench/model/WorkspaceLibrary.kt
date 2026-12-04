package cn.paperfly.workbench.model

import java.util.LinkedHashMap

/** Auto-saved current draft and explicitly saved recipes have separate ownership. */
class WorkspaceLibrary @JvmOverloads constructor(
    @JvmField val current: WorkspaceDefinition,
    saved: List<WorkspaceDefinition>,
    choices: Map<String, PortraitChoice> = emptyMap(),
    @JvmField val autoImportRecentApps: Boolean = false,
) {
    enum class PortraitChoice { FOLLOW, PORTRAIT }

    @JvmField val saved: List<WorkspaceDefinition>
    @JvmField val portraitChoices: Map<String, PortraitChoice>

    init {
        require(WorkspaceDefinition.CURRENT_ID == current.id) { "Invalid draft ID" }
        val ids = HashSet<String>()
        ids.add(current.id)
        for (definition in saved) require(ids.add(definition.id)) { "Duplicate workspace ID" }
        this.saved = java.util.Collections.unmodifiableList(ArrayList(saved))
        val checked = LinkedHashMap<String, PortraitChoice>()
        for ((packageName, choice) in choices) {
            validatePackageName(packageName)
            checked[packageName] = choice
        }
        this.portraitChoices = java.util.Collections.unmodifiableMap(checked)
    }

    fun shouldAutoImportRecentApps(): Boolean = autoImportRecentApps && current.cards.isEmpty()

    fun withAutoImportRecentApps(enabled: Boolean): WorkspaceLibrary =
        if (autoImportRecentApps == enabled) this
        else WorkspaceLibrary(current, saved, portraitChoices, enabled)

    fun withCurrent(draft: WorkspaceDefinition): WorkspaceLibrary =
        WorkspaceLibrary(draft, saved, portraitChoices, autoImportRecentApps)

    fun withSaved(recipes: List<WorkspaceDefinition>): WorkspaceLibrary =
        WorkspaceLibrary(current, recipes, portraitChoices, autoImportRecentApps)

    /** Choices are shared across the draft and saved recipes. Null restores the undecided state. */
    fun withPortraitChoice(packageName: String, choice: PortraitChoice?): WorkspaceLibrary {
        validatePackageName(packageName)
        if (portraitChoices[packageName] == choice) return this
        val choices = LinkedHashMap(portraitChoices)
        if (choice == null) choices.remove(packageName) else choices[packageName] = choice
        return WorkspaceLibrary(current, saved, choices, autoImportRecentApps)
    }

    override fun equals(other: Any?): Boolean = other is WorkspaceLibrary &&
        current == other.current && saved == other.saved &&
        portraitChoices == other.portraitChoices && autoImportRecentApps == other.autoImportRecentApps

    override fun hashCode(): Int = java.util.Objects.hash(current, saved, portraitChoices, autoImportRecentApps)

    companion object {
        private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*")

        private fun validatePackageName(packageName: String?) {
            require(packageName != null && PACKAGE_NAME.matches(packageName)) { "Invalid package name" }
        }
    }
}
