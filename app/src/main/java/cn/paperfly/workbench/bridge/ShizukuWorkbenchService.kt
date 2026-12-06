package cn.paperfly.workbench.bridge

import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.Process
import android.os.UserHandle
import cn.paperfly.workbench.BuildConfig

/** A Shizuku v13+ UserService that hosts the existing live-window Binder. */
class ShizukuWorkbenchService(ownerContext: Context) : WorkbenchService(
    ownerUid(ownerContext), PrivilegedServiceContext.create(false), false,
) {
    // Shizuku creates this package Context after preparing the main Looper and ActivityThread.
    init {
        // Shizuku's starter calls System.exit when its manager Binder dies.
        Runtime.getRuntime().addShutdownHook(Thread(::cleanupLocal, "workbench-shizuku-cleanup"))
    }

    override fun destroy() {
        // Shizuku calls the reserved AIDL transaction under its own privileged UID.
        if (Binder.getCallingUid() == Process.myUid()) stopLocal() else super.destroy()
    }

    companion object {
        private fun ownerUid(context: Context): Int {
            if (BuildConfig.APPLICATION_ID != context.packageName) {
                throw SecurityException("Unexpected Workbench package")
            }
            val uid = context.applicationInfo.uid
            if (UserHandle.getUserHandleForUid(uid) != Process.myUserHandle()) {
                throw SecurityException("Shizuku activation requires the primary Android user")
            }
            if (Process.myUid() == 0 && Build.VERSION.SDK_INT < 34) {
                throw SecurityException("Root activation requires Android 14 or later")
            }
            return uid
        }
    }
}
