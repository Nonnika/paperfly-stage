package cn.paperfly.workbench.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import java.util.function.Consumer

/** Observes package availability only; it does not install, enable or remove other apps. */
internal class PackageEvents(context: Context, changed: Consumer<String>) : AutoCloseable {
    private val context: Context = context
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent) {
            intent.data?.let { changed.accept(it.schemeSpecificPart) }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
    }

    override fun close() {
        context.unregisterReceiver(receiver)
    }
}
