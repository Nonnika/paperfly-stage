package cn.paperfly.workbench.stage

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import cn.paperfly.workbench.home.data.AppLaunchEntries
import java.util.concurrent.Executors

/** Package metadata is loaded outside input and rendering. Missing packages retain a usable label. */
internal class DockCatalog(context: Context) : AutoCloseable {
    class Asset @JvmOverloads constructor(
        @JvmField val name: String,
        @JvmField val icon: Drawable?,
        @JvmField val unavailable: Boolean = false,
    )

    private val context: Context = context.applicationContext
    private val reader = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val cache = HashMap<String, Asset>()
    private val pending = HashSet<String>()
    private var closed = false
    private var generation = 0

    fun get(component: String, changed: Runnable): Asset {
        cache[component]?.let { return it }
        val requestGeneration = generation
        if (!closed && pending.add(component)) {
            reader.execute {
                val name = ComponentName.unflattenFromString(component)
                val packages = context.packageManager
                val entry = AppLaunchEntries.find(packages, name)
                val loaded: Asset = if (entry == null) {
                    Asset(if (name == null) component else name.packageName + " · 暂不可用", null, true)
                } else {
                    val icon: Drawable? = try {
                        entry.loadIcon(packages)
                    } catch (ignored: RuntimeException) {
                        // Icons may disappear before a package update is delivered.
                        null
                    }
                    Asset(AppLaunchEntries.label(packages, entry), icon)
                }
                main.post {
                    if (closed || requestGeneration != generation) return@post
                    pending.remove(component)
                    cache[component] = loaded
                    changed.run()
                }
            }
        }
        return Asset(component, null)
    }

    fun invalidate() {
        generation++
        cache.clear()
        pending.clear()
    }

    override fun close() {
        closed = true
        reader.shutdown()
        main.removeCallbacksAndMessages(null)
    }
}
