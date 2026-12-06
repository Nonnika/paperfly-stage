package cn.paperfly.workbench.home.ui

import cn.paperfly.workbench.home.HomeAppAssets
import cn.paperfly.workbench.model.WorkspaceLibrary

internal data class HomeUiState(
    val routing: Boolean = false,
    val waitingRoot: Boolean = false,
    val waitingShizuku: Boolean = false,
    val authorized: Boolean = false,
    val workspaceLoaded: Boolean = false,
    val launching: Boolean = false,
    val recentLoading: Boolean = false,
    val shizukuQuickLabel: String? = null,
    val library: WorkspaceLibrary? = null,
    val assets: Map<String, HomeAppAssets.Entry> = emptyMap(),
    val error: String? = null,
)

internal interface HomeActions {
    fun resume()
    fun recent()
    fun open(id: String)
    fun create()
    fun manage()
    fun activate()
    fun shizukuQuickActivate()
    fun help()
    fun retry()
    fun cancelRoot()
}
