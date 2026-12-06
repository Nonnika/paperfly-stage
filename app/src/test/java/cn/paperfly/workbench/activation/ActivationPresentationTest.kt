package cn.paperfly.workbench.activation

import org.junit.Assert.*
import org.junit.Test

class ActivationPresentationTest {
    @Test
    fun connectedPrimaryActionOpensWorkbenchDirectly() {
        assertEquals(
            ActivationPresentation.PrimaryAction.ENTER_WORKBENCH,
            ActivationPresentation.primaryAction(true),
        )
    }

    @Test
    fun disconnectedPrimaryActionStartsConnection() {
        assertEquals(
            ActivationPresentation.PrimaryAction.CONNECT,
            ActivationPresentation.primaryAction(false),
        )
    }
}
