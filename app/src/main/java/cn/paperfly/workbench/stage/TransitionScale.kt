package cn.paperfly.workbench.stage

import android.os.SystemClock
import android.util.AtomicFile
import cn.paperfly.workbench.bridge.CommandResult
import cn.paperfly.workbench.bridge.WorkbenchService
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

/** Short transaction-scoped settings with durable recovery records; no permanent preference. */
internal class TransitionScale {
    private val journals = arrayOf(
        AtomicFile(File("/data/local/tmp/paperfly-workbench-animation.txt")),
        AtomicFile(File("/data/local/tmp/paperfly-workbench-animator.txt")),
    )

    @Throws(Exception::class)
    fun begin() {
        restore()
        // Record every original before changing any setting, including the absence of a value.
        for (i in KEYS.indices) {
            val original = read(KEYS[i])
            if ("null" != original && !original.toFloat().isFinite()) {
                throw IllegalStateException("无法读取系统动画倍率")
            }
            val journal = journals[i]
            val out: FileOutputStream = journal.startWrite()
            try {
                android.system.Os.chmod(journal.baseFile.path + ".new", 384)
                out.write(original.toByteArray(StandardCharsets.UTF_8))
                journal.finishWrite(out)
            } catch (error: Exception) {
                journal.failWrite(out)
                throw error
            }
        }
        for (key in KEYS) require(WorkbenchService.run("/system/bin/settings", "put", "global", key, "0"))
        SystemClock.sleep(120) // Let system UI and the window manager observe the scales.
    }

    @Throws(Exception::class)
    fun restore() {
        var failure: Exception? = null
        for (i in KEYS.indices) {
            try {
                restore(KEYS[i], journals[i])
            } catch (error: Exception) {
                if (failure == null) failure = error else failure.addSuppressed(error)
            }
        }
        failure?.let { throw it }
    }

    private fun restore(key: String, journal: AtomicFile) {
        if (!journal.baseFile.exists()) return
        val original = String(journal.readFully(), StandardCharsets.UTF_8).trim()
        if ("null" != original && !original.toFloat().isFinite()) {
            throw IllegalStateException("动画恢复记录无效")
        }
        val current = read(key)
        // Preserve a change made by the user or another application in the meantime.
        if ("null" != current && current.toFloat() == 0f) {
            require(
                if ("null" == original) {
                    WorkbenchService.run("/system/bin/settings", "delete", "global", key)
                } else {
                    WorkbenchService.run("/system/bin/settings", "put", "global", key, original)
                },
            )
        }
        journal.delete()
    }

    private fun read(key: String): String {
        val value = WorkbenchService.run("/system/bin/settings", "get", "global", key)
        require(value)
        return value.output.trim()
    }

    private companion object {
        private val KEYS = arrayOf("transition_animation_scale", "animator_duration_scale")

        private fun require(result: CommandResult) {
            if (!result.ok()) throw IllegalStateException(result.describe())
        }
    }
}
