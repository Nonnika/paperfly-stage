package cn.paperfly.workbench.data

import android.content.Context
import android.content.SharedPreferences
import android.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

internal class AndroidWorkspaceStorage(context: Context) : WorkspaceStorage {
    private val path = File(context.filesDir, "workspaces.json")
    private val file = AtomicFile(path)
    private val legacy: SharedPreferences =
        context.getSharedPreferences("workspace", Context.MODE_PRIVATE)

    override fun read(): String? {
        if (!path.exists() && !File(path.path + ".bak").exists()) return null
        return String(file.readFully(), StandardCharsets.UTF_8)
    }

    override fun write(document: String) {
        var stream: FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(document.toByteArray(StandardCharsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Exception) {
            if (stream != null) file.failWrite(stream)
            throw IOException("工作台配置写入失败，先前数据已保留", error)
        }
    }

    override fun legacyComponents(): String = legacy.getString("components", "[]") ?: "[]"
}
