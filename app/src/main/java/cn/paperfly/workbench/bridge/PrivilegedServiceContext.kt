package cn.paperfly.workbench.bridge

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process

/** Supplies the identity used by system services in the privileged helper process. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
internal object PrivilegedServiceContext {
    @JvmStatic
    @Throws(ReflectiveOperationException::class, PackageManager.NameNotFoundException::class)
    fun create(initializeActivityThread: Boolean): Context {
        val uid = Process.myUid()
        if (uid != 2000 && uid != 0) throw SecurityException("A privileged helper process is required")
        val threadClass = Class.forName("android.app.ActivityThread")
        val method = if (initializeActivityThread) "systemMain" else "currentActivityThread"
        val thread = threadClass.getMethod(method).invoke(null)
            ?: throw IllegalStateException("Missing helper ActivityThread")
        val system = threadClass.getMethod("getSystemContext").invoke(thread) as Context
        return if (uid == 0) system else system.createPackageContext("com.android.shell", 0)
    }
}
