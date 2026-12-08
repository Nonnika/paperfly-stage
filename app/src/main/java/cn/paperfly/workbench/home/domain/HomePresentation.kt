package cn.paperfly.workbench.home.domain

internal class HomePresentation private constructor(
    @JvmField val primary: Primary,
    @JvmField val showWorkspace: Boolean,
    @JvmField val showRecent: Boolean,
    @JvmField val primaryOpening: Boolean,
    @JvmField val recentOpening: Boolean,
    @JvmField val actionsEnabled: Boolean,
) {
    enum class Primary { LOADING, CONTINUE, OPEN, ACTIVATE, RETRY }

    fun primaryEnabled(): Boolean = primary == Primary.RETRY || actionsEnabled

    fun recentEnabled(): Boolean = showRecent && actionsEnabled

    fun connecting(): Boolean = primary == Primary.ACTIVATE

    companion object {
        @JvmStatic
        @JvmOverloads
        fun create(
            authorized: Boolean,
            loaded: Boolean,
            launching: Boolean,
            recentLoading: Boolean,
            hasCurrent: Boolean,
            autoImportRecentApps: Boolean,
            error: String? = null,
        ): HomePresentation {
            val primary = when {
                error != null -> Primary.RETRY
                !loaded -> Primary.LOADING
                !authorized -> Primary.ACTIVATE
                hasCurrent -> Primary.CONTINUE
                else -> Primary.OPEN
            }
            val available = loaded && authorized && error == null
            val actions = loaded && error == null && !launching
            return HomePresentation(
                primary, available, available && (hasCurrent || !autoImportRecentApps),
                launching && !recentLoading, launching && recentLoading, actions,
            )
        }
    }
}
