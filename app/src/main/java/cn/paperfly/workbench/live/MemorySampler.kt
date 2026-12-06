package cn.paperfly.workbench.live

import android.app.ActivityManager
import android.content.Context
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import cn.paperfly.workbench.bridge.WorkbenchService
import java.util.TreeSet

/** Read-only, shell-side PSS sample. Shared PIDs are counted once, never once per window. */
internal object MemorySampler {
    const val HOST = "cn.paperfly.workbench"
    const val HELPER = "@helper"

    @JvmStatic
    fun sample(context: Context, apps: Set<String>): Bundle {
        val result = Bundle()
        val usage = Bundle()
        val begin = SystemClock.elapsedRealtime()
        val wanted = TreeSet(apps)
        wanted.add(HOST)
        for (name in wanted) usage.putLong(name, -1)
        try {
            val am = context.getSystemService(ActivityManager::class.java)
            val system = ActivityManager.MemoryInfo()
            am.getMemoryInfo(system)
            result.putLong("availableKb", system.availMem / 1024)
            result.putLong("deviceKb", system.totalMem / 1024)
            result.putBoolean("lowMemory", system.lowMemory)
            val processes = am.runningAppProcesses
            val owners = LinkedHashMap<Int, String>()
            if (processes != null) {
                for (process in processes) {
                    if (process.uid / 100000 != android.os.Process.myUid() / 100000) continue
                    val names = process.pkgList ?: continue
                    for (candidate in wanted) {
                        if (names.any { it == candidate }) {
                            owners[process.pid] = candidate
                            break
                        }
                    }
                }
            }
            val pids = IntArray(owners.size)
            var index = 0
            for (pid in owners.keys) pids[index++] = pid
            // AMS's public API can reuse old samples for minutes. Ask the system service
            // for its current local PSS instead, without waking each app to dump Java details.
            var infos: Array<Debug.MemoryInfo>? = null
            var cached = false
            val incomplete = HashSet<String>()
            for (i in pids.indices) {
                val name = owners.getValue(pids[i])
                val fresh = WorkbenchService.run(
                    "/system/bin/dumpsys", "-t", "2", "meminfo", "--local", "-s", pids[i].toString(),
                )
                var kb = if (fresh.ok()) PssParser.totalKb(fresh.output) else -1L
                if (kb <= 0) {
                    if (infos == null) infos = am.getProcessMemoryInfo(pids)
                    kb = if (i < infos!!.size) infos!![i].totalPss.toLong() else 0L
                    cached = true
                }
                if (kb <= 0) {
                    incomplete.add(name)
                    continue
                }
                usage.putLong(name, maxOf(0L, usage.getLong(name)) + kb)
            }
            // A shell app_process is not an AMS application process, so sample it directly.
            val helper = Debug.MemoryInfo()
            Debug.getMemoryInfo(helper)
            usage.putLong(HELPER, (if (helper.totalPss > 0) helper.totalPss else -1).toLong())
            var total = 0L
            var complete = incomplete.isEmpty()
            for (name in usage.keySet()) {
                val kb = usage.getLong(name)
                if (kb < 0) complete = false else total += kb
            }
            result.putLong("knownTotalKb", total)
            result.putBoolean("complete", complete)
            result.putBoolean("cached", cached)
            result.putStringArrayList("incomplete", ArrayList(incomplete))
            result.putBoolean("success", true)
        } catch (error: Exception) {
            result.putString("error", error.javaClass.simpleName)
        } catch (error: LinkageError) {
            result.putString("error", error.javaClass.simpleName)
        }
        result.putBundle("usage", usage)
        result.putLong("sampledAt", SystemClock.elapsedRealtime())
        result.putLong("durationMs", SystemClock.elapsedRealtime() - begin)
        return result
    }
}
