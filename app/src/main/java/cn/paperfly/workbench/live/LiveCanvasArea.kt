package cn.paperfly.workbench.live

import android.annotation.SuppressLint
import android.graphics.Rect
import android.util.Log
import android.view.SurfaceControl
import java.util.concurrent.Executor

/** A bounded, fullscreen task area inside one engine-owned display. Never registers a global organizer. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal class LiveCanvasArea private constructor(
    private val displayId: Int,
    private val bufferEdge: Int,
) {
    private val organizer: Any
    private val token: Any
    private val organizerType: Class<*>
    private val transactionType: Class<*>
    private val tokenType: Class<*>
    private var attached = false

    init {
        organizerType = Class.forName("android.window.DisplayAreaOrganizer")
        transactionType = Class.forName("android.window.WindowContainerTransaction")
        tokenType = Class.forName("android.window.WindowContainerToken")
        organizer = organizerType.getConstructor(Executor::class.java)
            .newInstance(Executor { it.run() })
        // Use a sibling of DefaultTaskDisplayArea, never an empty nested task area. Some OEMs
        // dereference the top child of nested areas while returning the last task.
        val areaToken: Any
        try {
            val appeared = organizerType
                .getMethod("createTaskDisplayArea", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java)
                .invoke(organizer, displayId, 0, "OpenWorkbench Canvas $displayId")
            val info = appeared.javaClass.getMethod("getDisplayAreaInfo").invoke(appeared)
            areaToken = info.javaClass.getField("token").get(info)
            // WM owns the area surface. We don't animate, snapshot or replace it.
            (appeared.javaClass.getMethod("getLeash").invoke(appeared) as SurfaceControl).release()
        } catch (error: Exception) {
            try {
                organizerType.getMethod("unregisterOrganizer").invoke(organizer)
            } catch (ignored: Exception) {
            }
            throw error
        } catch (error: LinkageError) {
            try {
                organizerType.getMethod("unregisterOrganizer").invoke(organizer)
            } catch (ignored: Exception) {
            }
            throw error
        }
        token = areaToken
    }

    fun bufferEdge(): Int = bufferEdge

    fun resize(width: Int, height: Int, density: Int): Long {
        require(width >= 320 && height >= 320 && width <= bufferEdge && height <= bufferEdge &&
            density >= 100 && density <= 640) { "画布尺寸无效" }
        val transaction = transactionType.getConstructor().newInstance()
        transactionType.getMethod("setBounds", tokenType, Rect::class.java)
            .invoke(transaction, token, Rect(0, 0, width, height))
        transactionType.getMethod("setDensityDpi", tokenType, Int::class.javaPrimitiveType)
            .invoke(transaction, token, density)
        val widthDp = width * 160 / density
        val heightDp = height * 160 / density
        transactionType.getMethod(
            "setScreenSizeDp", tokenType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
        ).invoke(transaction, token, widthDp, heightDp)
        transactionType.getMethod("setSmallestScreenWidthDp", tokenType, Int::class.javaPrimitiveType)
            .invoke(transaction, token, Math.min(widthDp, heightDp))
        transactionType.getMethod("setIgnoreOrientationRequest", tokenType, Boolean::class.javaPrimitiveType)
            .invoke(transaction, token, true)
        val frameAfter = if (attached) LiveCanvasSync.apply(transaction, transactionType) else {
            apply(transaction)
            0L
        }
        Log.i("WorkbenchLive", "CANVAS_AREA display=$displayId ${width}x$height density=$density")
        return frameAfter
    }

    /** Caller has just verified the task's source ownership or its presence on our display. */
    fun attach(taskToken: Any?) {
        val transaction = transactionType.getConstructor().newInstance()
        transactionType.getMethod("reparent", tokenType, tokenType, Boolean::class.javaPrimitiveType)
            .invoke(transaction, taskToken, token, true)
        apply(transaction)
        attached = true
    }

    private fun apply(transaction: Any) {
        organizerType.getMethod("applyTransaction", transactionType).invoke(organizer, transaction)
    }

    /** Call only after task handoff/display release; deleting a populated area can foreground tasks. */
    fun close() {
        try {
            organizerType.getMethod("unregisterOrganizer").invoke(organizer)
        } catch (error: Exception) {
            Log.d("WorkbenchLive", "Canvas area already released display=$displayId")
        } catch (error: LinkageError) {
            Log.d("WorkbenchLive", "Canvas area already released display=$displayId")
        }
    }

    companion object {
        const val BUFFER_EDGE = 1920
        const val MAX_BUFFER_EDGE = 3200

        @JvmStatic
        fun create(displayId: Int, width: Int, height: Int, density: Int): LiveCanvasArea? =
            create(displayId, width, height, density, BUFFER_EDGE)

        @JvmStatic
        fun create(displayId: Int, width: Int, height: Int, density: Int, bufferEdge: Int): LiveCanvasArea? {
            var area: LiveCanvasArea? = null
            return try {
                if (android.os.Build.VERSION.SDK_INT < 31 || bufferEdge < BUFFER_EDGE ||
                    bufferEdge > MAX_BUFFER_EDGE || width > bufferEdge || height > bufferEdge
                ) {
                    return null
                }
                area = LiveCanvasArea(displayId, bufferEdge)
                area.resize(width, height, density)
                area
            } catch (error: Exception) {
                area?.close() // No app has been attached yet.
                Log.w("WorkbenchLive", "Stable canvas unavailable", error)
                null
            } catch (error: LinkageError) {
                area?.close()
                Log.w("WorkbenchLive", "Stable canvas unavailable", error)
                null
            }
        }
    }
}
