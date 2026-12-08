package cn.paperfly.workbench.home.domain

import cn.paperfly.workbench.home.data.AppCatalog

/** Sorts a directory snapshot once so searching can filter it without sorting again. */
internal object AppListOrder {
    enum class Mode(@JvmField val label: String) {
        RECENT("最近使用"),
        NAME("名称 A–Z"),
        INSTALLED("最近安装"),
    }

    @JvmStatic
    fun sorted(
        entries: List<AppCatalog.Entry>,
        mode: Mode,
        recent: List<String>,
        installed: Map<String, Long>,
    ): List<AppCatalog.Entry> {
        val byName = compareBy<AppCatalog.Entry>({ it.nameKey }, { it.component })
        val order: Comparator<AppCatalog.Entry> = when (mode) {
            Mode.RECENT -> {
                val ranks = HashMap<String, Int>()
                for ((i, component) in recent.withIndex()) {
                    val slash = component.indexOf('/')
                    if (slash > 0) ranks.putIfAbsent(component.substring(0, slash), i)
                }
                compareBy<AppCatalog.Entry> { ranks[it.packageName] ?: Int.MAX_VALUE }.then(byName)
            }
            Mode.INSTALLED -> compareByDescending<AppCatalog.Entry> { installed[it.packageName] ?: 0L }.then(byName)
            Mode.NAME -> byName
        }
        return entries.sortedWith(order)
    }
}
