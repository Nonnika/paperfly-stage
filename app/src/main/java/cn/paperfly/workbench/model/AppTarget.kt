package cn.paperfly.workbench.model

/**
 * Persisted launch identity. Android task/display IDs belong only to a live session.
 */
class AppTarget(
    id: String?,
    component: String,
) {
    @JvmField val id: String
    @JvmField val component: String
    @JvmField val packageName: String

    constructor(component: String) : this(null, component)

    init {
        val slash = component.indexOf('/')
        require(
            slash > 0 && slash != component.length - 1 && component.indexOf('/', slash + 1) < 0 &&
                component.none { it.isWhitespace() }
        ) { "Invalid app component" }
        packageName = component.substring(0, slash)
        val activity = component.substring(slash + 1)
        this.component = packageName + "/" + (if (activity.startsWith(".")) packageName + activity else activity)
        this.id = id ?: this.component
        if (this.id != this.component) {
            require(UUID_PATTERN.matches(this.id)) { "Invalid window identity" }
        }
    }

    fun additionalInstance(): Boolean = id != component

    override fun equals(other: Any?): Boolean =
        other is AppTarget && id == other.id && component == other.component

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "AppTarget($id, $component)"

    private companion object {
        val UUID_PATTERN = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    }
}
