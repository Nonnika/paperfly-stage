package cn.paperfly.workbench.bridge

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import cn.paperfly.workbench.IWorkbenchService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.Consumer

/** Owns the built-in helper connection and asynchronous calls; listener callbacks always use the main thread. */
class WorkbenchController(context: Context, private val listener: Listener) {
    interface Listener {
        fun onStatus(text: String, authorized: Boolean)
        fun onResult(title: String, detail: String)
    }

    interface StageCallback {
        fun complete(result: Bundle)
    }

    private val applicationContext: Context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)
    @Volatile
    private var service: IWorkbenchService? = null
    @Volatile
    private var closed = false
    private val connectionChanged = Runnable { refresh() }

    init {
        BridgeState.add(connectionChanged)
    }

    fun connect() {
        refresh()
    }

    fun refresh() {
        if (closed) return
        service = BridgeState.service()
        status(if (service == null) "尚未激活，请在首页选择激活方式" else "已激活 · 可以进入工作台", service != null)
    }

    fun diagnose() {
        call("兼容性检测", { remote -> remote.diagnostics() }, basicDiagnostics())
    }

    private fun basicDiagnostics(): String {
        val pm = applicationContext.packageManager
        return "本地设备信息（无需激活）\n设备：" + Build.MANUFACTURER + " / " + Build.MODEL +
            "\nAndroid " + Build.VERSION.RELEASE + " · API " + Build.VERSION.SDK_INT +
            "\n系统声明 freeform：" +
            pm.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT) +
            "\n系统声明副屏 Activity：" +
            pm.hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS) +
            "\n系统未声明某项能力，不代表没有厂商自己的小窗功能。" +
            "\n开发者开关与实际窗口行为需要激活后进一步检测。\n\n"
    }

    fun launch(components: Array<String>, bounds: IntArray) {
        val invalid = WorkbenchService.validate(components, bounds)
        if (invalid != null) {
            result("无法启动", invalid)
            return
        }
        val copiedComponents = components.clone()
        val copiedBounds = bounds.clone()
        call("窗口试开结果", { remote -> remote.launch(copiedComponents, copiedBounds) }, "")
    }

    fun switchStage(
        components: Array<String>,
        index: Int,
        bounds: IntArray,
        hostTask: Int,
        session: IBinder?,
        stableSwitching: Boolean,
        callback: StageCallback,
    ) {
        val current = authorizedService()
        if (current == null || !running.compareAndSet(false, true)) {
            val failed = Bundle()
            failed.putString("detail", if (current == null) "尚未激活，请返回首页选择激活方式。" else "正在切换，请稍候。")
            main.post { if (!closed) callback.complete(failed) }
            return
        }
        val copied = components.clone()
        val rectangle = bounds.clone()
        executor.execute {
            var response: Bundle
            try {
                response = current.switchStage(copied, index, rectangle, hostTask, session, stableSwitching)
            } catch (error: RemoteException) {
                response = Bundle()
                response.putString("detail", usefulMessage(error))
            } catch (error: RuntimeException) {
                response = Bundle()
                response.putString("detail", usefulMessage(error))
            }
            running.set(false)
            val delivered = response
            main.post { if (!closed) callback.complete(delivered) }
        }
    }

    fun endStage(hostTask: Int, returnToHost: Boolean, callback: Consumer<String>) {
        val current = authorizedService()
        executor.execute {
            val report = try {
                if (current == null) "服务已断开，可通过系统窗口控件关闭主窗口。"
                else current.endStage(hostTask, returnToHost)
            } catch (error: RemoteException) {
                usefulMessage(error)
            } catch (error: RuntimeException) {
                usefulMessage(error)
            }
            main.post { if (!closed) callback.accept(report) }
        }
    }

    private fun authorizedService(): IWorkbenchService? =
        if (!closed) service?.takeIf { it.asBinder().pingBinder() } else null

    private fun call(title: String, call: (IWorkbenchService) -> String?, fallback: String) {
        if (closed) return
        val current = authorizedService()
        if (current == null) {
            result(title, fallback + "尚未激活。请返回首页选择激活方式。")
            return
        }
        if (!running.compareAndSet(false, true)) {
            result(title, "上一项操作仍在执行，请稍候。")
            return
        }
        status("正在" + (if (title == "兼容性检测") "检测设备能力" else "请求并核验窗口") + "…", true)
        executor.execute {
            try {
                val detail = call(current)
                result(title, detail ?: "服务没有返回结果；执行状态未知。")
            } catch (error: RemoteException) {
                result(
                    title,
                    fallback + "操作没有完成验证：" + usefulMessage(error) +
                        "\n已经发出的启动请求可能仍然生效，请查看设备画面后再重试。",
                )
            } catch (error: RuntimeException) {
                result(
                    title,
                    fallback + "操作没有完成验证：" + usefulMessage(error) +
                        "\n已经发出的启动请求可能仍然生效，请查看设备画面后再重试。",
                )
            } finally {
                running.set(false)
                refresh()
            }
        }
    }

    private fun status(text: String, authorized: Boolean) {
        main.post { if (!closed) listener.onStatus(text, authorized) }
    }

    private fun result(title: String, detail: String) {
        main.post { if (!closed) listener.onResult(title, detail) }
    }

    fun close() {
        if (closed) return
        closed = true
        service = null
        BridgeState.remove(connectionChanged)
        main.removeCallbacksAndMessages(null)
        executor.shutdown()
    }

    companion object {
        private fun usefulMessage(exception: Throwable): String {
            val message = exception.message
            return if (message.isNullOrEmpty()) exception.javaClass.simpleName else message
        }
    }
}
