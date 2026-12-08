package cn.paperfly.workbench.home.data

import android.os.Handler
import android.os.Looper
import cn.paperfly.workbench.bridge.BridgeState
import java.util.concurrent.Executors
import java.util.function.Consumer

/** Read-only discovery on its own queue; a stopped entry screen never launches late. */
internal class RecentEntry : AutoCloseable {
    private val reader = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0

    fun load(loaded: Consumer<List<String>>, failed: Consumer<String>) {
        val request = ++generation
        reader.execute {
            try {
                val service = BridgeState.service() ?: throw IllegalStateException("请先激活工作台")
                val result = service.recentApplications()
                if (!result.getBoolean("success")) {
                    throw IllegalStateException(result.getString("detail") ?: "无法读取最近应用")
                }
                val components = result.getStringArrayList("components")
                if (components.isNullOrEmpty()) {
                    throw IllegalStateException("没有可接续的后台应用，可继续上次工作台或手动添加")
                }
                main.post { if (request == generation) loaded.accept(components) }
            } catch (error: Exception) {
                main.post {
                    if (request == generation) failed.accept(error.message ?: "无法读取最近应用")
                }
            }
        }
    }

    fun cancel() {
        generation++
    }

    override fun close() {
        cancel()
        reader.shutdown()
    }
}
