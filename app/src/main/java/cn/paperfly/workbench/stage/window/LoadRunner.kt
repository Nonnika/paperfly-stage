package cn.paperfly.workbench.stage.window

/** The stage-owned operation that actually opens or rebinds one live display. */
internal fun interface LoadRunner {
    fun open(request: LoadRequest)
}
