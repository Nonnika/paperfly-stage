package cn.paperfly.workbench

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.lang.reflect.Method
import java.lang.reflect.Modifier

class LiveWindowActivityApiTest {
    @Test
    @Throws(Exception::class)
    fun touchAndKeyEventSharePerEngineMonitorWithPauseAndSurfaceParking() {
        val type = Class.forName("cn.paperfly.workbench.LiveWindowEngine")
        val motionEvent = Class.forName("android.view.MotionEvent")
        val keyEvent = Class.forName("android.view.KeyEvent")
        assertSynchronizedInstanceMethod(type.getDeclaredMethod("touch", Int::class.javaPrimitiveType, motionEvent))
        assertSynchronizedInstanceMethod(type.getDeclaredMethod("keyEvent", Int::class.javaPrimitiveType, keyEvent))
        assertSynchronizedInstanceMethod(
            type.getDeclaredMethod("setLiveWindowsActive", IntArray::class.java, Boolean::class.javaPrimitiveType),
        )
        assertSynchronizedInstanceMethod(type.getDeclaredMethod("setStagePresented", Boolean::class.javaPrimitiveType))
        assertSynchronizedInstanceMethod(type.getDeclaredMethod("reconcileStage", Boolean::class.javaPrimitiveType))
        assertSynchronizedInstanceMethod(
            type.getDeclaredMethod("rebind", String::class.java, Class.forName("android.view.Surface")),
        )
        assertSynchronizedInstanceMethod(type.getDeclaredMethod("remove", Int::class.javaPrimitiveType))
    }

    @Test
    fun exposesPureJavaCoordinatorContract() {
        try {
            val type = Class.forName("cn.paperfly.workbench.LiveWindowActivity")
            val backend = Class.forName("cn.paperfly.workbench.LiveWindowActivity\$Backend")
            Class.forName("cn.paperfly.workbench.LiveWindowActivity\$Window")
            Class.forName("cn.paperfly.workbench.LiveWindowActivity\$Task")
            val result = Class.forName("cn.paperfly.workbench.LiveWindowActivity\$Result")
            val backendFactory = Class.forName("cn.paperfly.workbench.LiveWindowActivity\$BackendFactory")
            val operation = Class.forName("cn.paperfly.workbench.LiveWindowActivity\$CheckedOperation")
            type.getDeclaredMethod(
                "setActive",
                List::class.java,
                IntArray::class.java,
                Boolean::class.javaPrimitiveType,
                backend,
            )
            type.getDeclaredMethod(
                "runResumed",
                List::class.java,
                IntArray::class.java,
                backendFactory,
                operation,
            )
            result.getDeclaredMethod("resumedDisplays")
        } catch (error: ReflectiveOperationException) {
            fail("侧栏暂停需要纯 Java 状态/校验协调器：$error")
        }
    }

    companion object {
        private fun assertSynchronizedInstanceMethod(method: Method) {
            val modifiers = method.modifiers
            assertTrue(
                "$method must use the per-engine monitor",
                !Modifier.isStatic(modifiers) && Modifier.isSynchronized(modifiers),
            )
        }
    }
}
