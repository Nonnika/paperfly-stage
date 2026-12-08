package cn.paperfly.workbench.home.domain

/** One automatic entry per launch intent; explicit management visits never bounce back. */
internal class EntryRoute(pending: Boolean) {
    private var pending = pending

    fun launch(showHome: Boolean) {
        pending = !showHome
    }

    fun pending(): Boolean = pending

    fun stayHome() {
        pending = false
    }

    fun take(active: Boolean, authorized: Boolean, loaded: Boolean, busy: Boolean, shortcut: Boolean): Boolean {
        if (!pending || !active || !authorized || !loaded || busy || shortcut) return false
        pending = false
        return true
    }
}
