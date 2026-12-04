package cn.paperfly.workbench.model

/**
 * An ordered fixed entry in the Dock. A folder contains launch shortcuts, not window identities.
 */
class DockEntry private constructor(
    @JvmField val id: String,
    @JvmField val name: String?,
    @JvmField val component: String?,
    @JvmField val members: List<String>,
) {
    fun isFolder(): Boolean = component == null

    override fun equals(other: Any?): Boolean =
        other is DockEntry && id == other.id && name == other.name &&
            component == other.component && members == other.members

    override fun hashCode(): Int = java.util.Objects.hash(id, name, component, members)

    override fun toString(): String =
        if (isFolder()) "DockEntry(folder $id '$name' $members)" else "DockEntry(app $id $component)"

    companion object {
        private val FOLDER_ID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

        @JvmStatic
        fun app(component: String): DockEntry {
            val target = AppTarget(component)
            return DockEntry(appId(target.packageName), null, target.component, emptyList())
        }

        @JvmStatic
        fun folder(id: String?, name: String?, members: List<String>): DockEntry {
            require(id != null && FOLDER_ID.matches(id)) { "Invalid Dock folder identity" }
            require(name != null && name.isNotBlank()) { "Empty Dock folder name" }
            require(members.isNotEmpty()) { "Empty Dock folder" }
            return DockEntry(id, name.trim(), null, shortcutComponents(members, WorkspaceOptions.MAX_DOCK_APPS))
        }

        internal fun appId(packageName: String): String = "app:$packageName"

        internal fun shortcutComponents(values: List<String>, limit: Int): List<String> {
            require(values.size <= limit) { "Too many Dock entries" }
            val result = ArrayList<String>(values.size)
            val packages = HashSet<String>()
            for (value in values) {
                val target = AppTarget(value)
                require(packages.add(target.packageName)) { "Duplicate Dock application" }
                result.add(target.component)
            }
            return java.util.Collections.unmodifiableList(result)
        }
    }
}
