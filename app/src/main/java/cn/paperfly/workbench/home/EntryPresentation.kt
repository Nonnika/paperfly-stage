package cn.paperfly.workbench.home

internal object EntryPresentation {
    @JvmStatic
    fun hideHome(
        autoPending: Boolean,
        fallbackReady: Boolean,
        routingStage: Boolean,
        serviceReady: Boolean,
        activating: Boolean,
    ): Boolean = routingStage || autoPending && (!fallbackReady || serviceReady || activating)
}
