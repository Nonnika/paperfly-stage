package cn.paperfly.workbench.update

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.function.BooleanSupplier
import java.util.function.LongConsumer

/** Streaming verification also used again before handing an APK to the system installer. */
object UpdateIntegrity {
    @JvmStatic
    @Throws(Exception::class)
    fun copy(
        input: InputStream,
        output: OutputStream,
        expected: Long,
        sha256: String,
        cancelled: BooleanSupplier,
        progress: LongConsumer,
    ) {
        if (expected <= 0 || expected > UpdateRelease.MAX_APK_BYTES) throw IOException("更新包大小无效")
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var total = 0L
        var last = 0L
        progress.accept(0)
        while (true) {
            if (cancelled.asBoolean || Thread.currentThread().isInterrupted) throw IOException("更新操作已取消")
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > expected) throw IOException("更新包大小超出预期")
            digest.update(buffer, 0, count)
            output.write(buffer, 0, count)
            if (total - last >= 262144) {
                last = total
                progress.accept(total)
            }
        }
        if (total != expected) throw IOException("更新包下载不完整，请重试")
        if (!hex(digest.digest()).equals(sha256, ignoreCase = true)) throw IOException("更新包校验失败，请重新下载")
        progress.accept(total)
    }

    @JvmStatic
    fun hex(bytes: ByteArray): String =
        buildString(bytes.size * 2) { for (b in bytes) append(String.format(Locale.ROOT, "%02x", b.toInt() and 255)) }

    @JvmStatic
    fun compatibleSigners(
        installedMultiple: Boolean,
        installed: Set<String>,
        candidateMultiple: Boolean,
        candidate: Set<String>,
        history: Set<String>,
    ): Boolean {
        if (installed.isEmpty() || candidate.isEmpty()) return false
        if (installedMultiple || candidateMultiple) {
            return installedMultiple == candidateMultiple && installed == candidate
        }
        return installed.size == 1 && candidate.size == 1 && history.containsAll(installed)
    }
}
