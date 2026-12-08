package cn.paperfly.workbench.home.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.ui.WorkbenchUi
import java.util.concurrent.Executors
import java.util.function.Consumer

/** Home-only presentation assets. Package reads and icon rasterization stay off the UI thread. */
internal class HomeAppAssets(context: Context) : AutoCloseable {
    class Entry(@JvmField val label: String, @JvmField val icon: Bitmap?)

    private val context: Context = context.applicationContext
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0
    private var closed = false

    fun load(library: WorkspaceLibrary, ready: Consumer<Map<String, Entry>>) {
        val request = ++generation
        worker.execute {
            val result = HashMap<String, Entry>()
            val definitions = ArrayList<WorkspaceDefinition>(library.saved)
            definitions.add(library.current)
            val size = WorkbenchUi.dp(context, 48f)
            val packages = context.packageManager
            for (definition in definitions) {
                for (card in definition.cards) {
                    for (app in card.apps) {
                        if (Thread.currentThread().isInterrupted) return@execute
                        if (result.containsKey(app.component)) continue
                        var label = app.packageName + "（暂不可用）"
                        var bitmap: Bitmap? = null
                        val entry = AppLaunchEntries.find(packages, ComponentName.unflattenFromString(app.component))
                        if (entry != null) {
                            label = AppLaunchEntries.label(packages, entry)
                            try {
                                val icon = entry.loadIcon(packages)
                                if (icon != null) {
                                    val rendered = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                                    icon.setBounds(0, 0, size, size)
                                    icon.draw(Canvas(rendered))
                                    bitmap = rendered
                                }
                            } catch (ignored: RuntimeException) {
                                // Keep the resolved label if the icon cannot be read.
                            }
                        }
                        result[app.component] = Entry(label, bitmap)
                    }
                }
            }
            main.post {
                if (!closed && generation == request) ready.accept(java.util.Collections.unmodifiableMap(result))
            }
        }
    }

    override fun close() {
        closed = true
        generation++
        main.removeCallbacksAndMessages(null)
        worker.shutdownNow()
    }
}
