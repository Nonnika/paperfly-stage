package cn.paperfly.workbench.bridge

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets

/**
 * Parsing and process helpers for the legacy freeform backend.
 *
 * They are extracted from [WorkbenchService] so the AIDL surface stays readable: the service now
 * only forwards calls, while everything that shells out to `am`/`dumpsys` and parses its output
 * lives here.
 */
class TaskRecord(
    @JvmField val id: Int,
    @JvmField val component: String,
    @JvmField val freeform: Boolean,
    @JvmField val visible: Boolean,
    @JvmField val bounds: IntArray?,
)

class CommandResult(
    @JvmField val exit: Int,
    @JvmField val output: String,
    @JvmField val error: String?,
) {
    fun ok(): Boolean = exit == 0 && error == null && !output.contains("Error:") &&
        !output.contains("Exception") && !output.contains("Permission Denial")

    fun describe(): String {
        var message = output.trim()
        if (message.length > 3000) message = message.substring(0, 3000) + "\n[已截断]"
        return (error ?: ("退出码 " + exit)) + if (message.isEmpty()) "（无文本输出）" else "\n$message"
    }
}

class Placement(
    @JvmField val component: String,
    @JvmField val resolvedComponent: String,
    @JvmField val taskId: Int,
    @JvmField val bounds: IntArray,
)

/** Drains a process stream on its own thread so a chatty command can never block the caller. */
class OutputCollector(private val stream: InputStream) : Runnable {
    private val bytes = ByteArrayOutputStream()
    private var truncated = false

    override fun run() {
        val buffer = ByteArray(4096)
        try {
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                synchronized(this) {
                    val keep = minOf(read, OUTPUT_LIMIT - bytes.size())
                    if (keep > 0) bytes.write(buffer, 0, keep)
                    if (keep < read) truncated = true
                }
            }
        } catch (ignored: IOException) {
        }
    }

    @Synchronized
    fun text(): String =
        String(bytes.toByteArray(), StandardCharsets.UTF_8) + if (truncated) "\n[输出超过 64 KiB，已截断]" else ""

    private companion object {
        const val OUTPUT_LIMIT = 65536
    }
}
