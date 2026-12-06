package cn.paperfly.workbench.stage

import cn.paperfly.workbench.model.WorkspaceOptions

internal class DockMenuPresentation @JvmOverloads constructor(
    private val options: WorkspaceOptions,
    parallel: Boolean = false,
) {
    @JvmField val dockVisible: Row
    @JvmField val dockAutoHide: Row
    @JvmField val showsAutoHide: Boolean

    init {
        dockVisible = Row(if (parallel) "显示 Dock 应用列表" else "显示 Dock", options.dockVisible)
        dockAutoHide = Row("自动隐藏", options.dockAutoHide)
        showsAutoHide = !parallel
    }

    fun toggleDockVisible(): WorkspaceOptions = options.visible(!options.dockVisible)

    fun toggleDockAutoHide(): WorkspaceOptions = options.autoHide(!options.dockAutoHide)

    class Row(@JvmField val label: String, @JvmField val checked: Boolean)
}
