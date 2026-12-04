package cn.paperfly.workbench.activation

internal object ActivationPresentation {
    enum class PrimaryAction { CONNECT, ENTER_WORKBENCH }

    @JvmStatic
    fun primaryAction(ready: Boolean): PrimaryAction =
        if (ready) PrimaryAction.ENTER_WORKBENCH else PrimaryAction.CONNECT
}
