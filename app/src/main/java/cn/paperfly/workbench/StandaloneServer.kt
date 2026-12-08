package cn.paperfly.workbench

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import cn.paperfly.workbench.bridge.PrivilegedServiceContext
import cn.paperfly.workbench.bridge.StandaloneWatchPolicy
import cn.paperfly.workbench.bridge.WorkbenchService
import java.util.UUID
import kotlin.system.exitProcess

/** Loaded from the installed APK by an authorized ADB shell or Root manager. */
@SuppressLint("PrivateApi", "BlockedPrivateApi")
object StandaloneServer {
    private const val APP = "cn.paperfly.workbench"
    private const val ROOT_TAG = "WorkbenchRoot"
    private const val ROOT_ATTACH_LIMIT_MS = 35000L

    @Suppress("DEPRECATION")
    @JvmStatic
    fun main(args: Array<String>) {
        val uid = Process.myUid()
        val root = uid == 0
        try {
            if ((uid != 2000) && !root) throw SecurityException("Start this helper from an authorized session")
            if (root && ((Build.VERSION.SDK_INT < 34) || (args.size != 1))) {
                throw SecurityException("Root helper requires Android 14 and an in-app activation request")
            }
            val request = if (root) UUID.fromString(args[0]).toString() else null
            val rootDeadline = SystemClock.elapsedRealtime() + ROOT_ATTACH_LIMIT_MS
            // Leave the bootstrap shell's session before starting the helper's worker threads.
            try {
                android.system.Os.setsid()
            } catch (alreadyLeader: android.system.ErrnoException) {
                println("Session detach: " + alreadyLeader.errno)
            }
            Process::class.java.getMethod("setArgV0", String::class.java)
                .invoke(null, if (root) "paperfly_workbench_root" else "paperfly_workbench_server")
            Looper.prepareMainLooper()
            val context = PrivilegedServiceContext.create(initializeActivityThread = true)
            if (!root) ServerValidation.attach(context)
            val initial: android.content.pm.PackageInfo = context.packageManager.getPackageInfo(APP, 0)
            val info: ApplicationInfo = checkNotNull(initial.applicationInfo)
            val service = WorkbenchService(info.uid, context, !root)
            service.recoverLocal()
            val started = "OpenWorkbench " + BuildConfig.VERSION_NAME + " helper UID=" + uid
            if (root) Log.i(ROOT_TAG, started) else println(started)
            Runtime.getRuntime().addShutdownHook(Thread(service::cleanupLocal))
            Thread(
                { watch(context, service, info.uid, initial.lastUpdateTime, uid, request, rootDeadline) },
                "workbench-client-watch",
            ).start()
            Looper.loop()
        } catch (error: Throwable) {
            if (root) Log.e(ROOT_TAG, "Root helper startup failed", error) else error.printStackTrace()
            exitProcess(1)
        }
    }

    private fun watch(
        context: Context,
        service: WorkbenchService,
        ownerUid: Int,
        installedAt: Long,
        uid: Int,
        startRequest: String?,
        rootDeadline: Long,
    ) {
        var request = startRequest
        var deliveredPid = -1
        val policy = StandaloneWatchPolicy()
        while (true) {
            if ((request != null) && (SystemClock.elapsedRealtime() >= rootDeadline)) exitProcess(0)
            var delayMs: Long
            try {
                val pkg = context.packageManager.getPackageInfo(APP, 0)
                val appInfo = checkNotNull(pkg.applicationInfo)
                if ((pkg.longVersionCode != BuildConfig.VERSION_CODE.toLong()) ||
                    (appInfo.uid != ownerUid) || (pkg.lastUpdateTime != installedAt)
                ) {
                    service.cleanupLocal()
                    println("APK updated; activation is required for the new version.")
                    exitProcess(0)
                }
                val pids = Process::class.java.getMethod("getPidsForCommands", Array<String>::class.java)
                    .invoke(null, arrayOf(APP)) as IntArray?
                val pid = if ((pids != null) && (pids.size == 1)) pids[0] else -1
                if (pid < 0) {
                    if (deliveredPid >= 0) service.cleanupLocal()
                    deliveredPid = -1
                } else if ((pid != deliveredPid) && ((appInfo.flags and ApplicationInfo.FLAG_STOPPED) == 0)) {
                    val extras = Bundle()
                    extras.putInt("version", BuildConfig.VERSION_CODE)
                    extras.putBinder("service", service.asBinder())
                    request?.let { extras.putString("root_request", it) }
                    val response = deliver(extras, uid, ownerUid / 100000)
                    if ((response != null) && response.getBoolean("attached")) {
                        deliveredPid = pid
                        request = null
                        if (uid == 0) Log.i(ROOT_TAG, "Attached to app process $pid")
                        else println("Attached to app process $pid")
                    } else if ((response != null) && response.getBoolean("in_use")) {
                        println("Another workbench helper is already attached.")
                        exitProcess(0)
                    } else if ((request != null) && (response != null) && (!response.getBoolean("pending"))) {
                        exitProcess(0)
                    }
                }
                delayMs = policy.onSuccess((pid >= 0) && (pid == deliveredPid))
            } catch (_: PackageManager.NameNotFoundException) {
                exitProcess(0)
            } catch (error: Throwable) {
                delayMs = policy.onFailure()
                if (policy.shouldLogFailure(SystemClock.elapsedRealtime())) {
                    if (uid == 0) {
                        Log.w(ROOT_TAG, "Waiting for app", error)
                    } else {
                        System.err.println(
                            "Waiting for app: " + error.javaClass.simpleName + ": " + error.message,
                        )
                    }
                }
            }
            if (request != null) {
                delayMs = minOf(delayMs, maxOf(1L, rootDeadline - SystemClock.elapsedRealtime()))
            }
            try {
                Thread.sleep(delayMs)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    /** Same external-provider acquisition as Android's shell `content` command. */
    @Throws(Exception::class)
    private fun deliver(extras: Bundle, uid: Int, user: Int): Bundle? {
        val authority = "$APP.bridge"
        val manager = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)
            ?: throw IllegalStateException("ActivityManager unavailable")
        val token: IBinder = android.os.Binder()
        val holder = manager.javaClass.getMethod(
            "getContentProviderExternal", String::class.java, Int::class.javaPrimitiveType,
            IBinder::class.java, String::class.java,
        ).invoke(manager, authority, user, token, "workbench-activation") ?: return null
        return try {
            val provider = holder.javaClass.getField("provider")[holder]
                ?: throw IllegalStateException("Bridge provider unavailable")
            if (Build.VERSION.SDK_INT >= 31) {
                // Match the system content command's attribution for privileged callers.
                val source = AttributionSource.Builder(uid)
                    .setPackageName(if (uid == 0) "root" else "com.android.shell").build()
                provider.javaClass.getMethod(
                    "call", AttributionSource::class.java, String::class.java,
                    String::class.java, String::class.java, Bundle::class.java,
                ).invoke(provider, source, authority, "attach", null, extras) as Bundle?
            } else {
                provider.javaClass.getMethod(
                    "call", String::class.java, String::class.java,
                    String::class.java, String::class.java, String::class.java, Bundle::class.java,
                ).invoke(provider, "com.android.shell", null, authority, "attach", null, extras) as Bundle?
            }
        } finally {
            manager.javaClass.getMethod(
                "removeContentProviderExternalAsUser", String::class.java, IBinder::class.java,
                Int::class.javaPrimitiveType,
            ).invoke(manager, authority, token, user)
        }
    }
}
