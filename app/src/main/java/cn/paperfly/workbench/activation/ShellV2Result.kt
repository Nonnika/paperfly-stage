package cn.paperfly.workbench.activation

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets

/** Bounded ADB shell-v2 result decoder. Raw sessions avoid a terminal hangup killing the helper. */
internal object ShellV2Result {
    @JvmStatic
    @Throws(IOException::class)
    fun read(input: InputStream): String {
        val stream = DataInputStream(input)
        val output = ByteArrayOutputStream()
        while (true) {
            val channel = stream.read()
            if (channel < 0) throw EOFException("启动会话在返回退出状态前断开")
            val header = ByteArray(4)
            stream.readFully(header)
            val size = (header[0].toLong() and 255L) or
                ((header[1].toLong() and 255L) shl 8) or
                ((header[2].toLong() and 255L) shl 16) or
                ((header[3].toLong() and 255L) shl 24)
            if (size > 16384 || output.size() + size > 16384) throw IOException("启动响应过长")
            val payload = ByteArray(size.toInt())
            stream.readFully(payload)
            when (channel) {
                1, 2 -> output.write(payload)
                3 -> {
                    if (payload.size != 1 && payload.size != 4) throw IOException("启动退出状态无效")
                    var code = payload[0].toInt() and 255
                    for (i in 1 until payload.size) code = code or ((payload[i].toInt() and 255) shl (8 * i))
                    if (code != 0) throw IOException("本机启动命令未完成（$code）")
                    return output.toString(StandardCharsets.UTF_8.name())
                }
                else -> throw IOException("启动响应通道无效")
            }
        }
    }
}
