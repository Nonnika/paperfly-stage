package cn.paperfly.workbench.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import java.io.IOException
import java.util.concurrent.Executors
import java.util.function.Consumer

/** One storage queue per app process. Never shares the input/rendering or PSS sampling queue. */
class WorkspacePersistence private constructor(context: Context) {
    private val storage = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val repository = WorkspaceRepository(AndroidWorkspaceStorage(context))

    fun loadCurrent(loaded: Consumer<WorkspaceDefinition>, failed: Consumer<String>) {
        storage.execute {
            try {
                val current = repository.load().current
                main.post { loaded.accept(current) }
            } catch (error: IOException) {
                main.post { failed.accept(error.message ?: "工作台配置读写失败") }
            }
        }
    }

    fun saveCurrent(current: WorkspaceDefinition, failed: Consumer<String>) {
        storage.execute {
            try {
                repository.saveCurrent(current)
            } catch (error: IOException) {
                main.post { failed.accept(error.message ?: "工作台配置读写失败") }
            }
        }
    }

    private fun <T> submit(operation: () -> T, done: Consumer<T>, failed: Consumer<String>) {
        storage.execute {
            try {
                val value = operation()
                main.post { done.accept(value) }
            } catch (error: IOException) {
                main.post { failed.accept(error.message ?: "工作台配置读写失败") }
            }
        }
    }

    fun library(done: Consumer<WorkspaceLibrary>, failed: Consumer<String>) =
        submit({ repository.load() }, done, failed)

    fun setPortraitChoice(
        packageName: String,
        choice: WorkspaceLibrary.PortraitChoice?,
        done: Consumer<WorkspaceLibrary>,
        failed: Consumer<String>,
    ) = submit({ repository.setPortraitChoice(packageName, choice) }, done, failed)

    fun setAutoImportRecentApps(enabled: Boolean, done: Consumer<WorkspaceLibrary>, failed: Consumer<String>) =
        submit({ repository.setAutoImportRecentApps(enabled) }, done, failed)

    fun saveAs(
        current: WorkspaceDefinition,
        name: String,
        done: Consumer<WorkspaceDefinition>,
        failed: Consumer<String>,
    ) = submit({ repository.saveAs(current, name) }, done, failed)

    fun activate(id: String, done: Consumer<WorkspaceDefinition>, failed: Consumer<String>) =
        submit({ repository.activate(id) }, done, failed)

    fun enterRecent(
        components: List<String>,
        automatic: Boolean,
        done: Consumer<WorkspaceDefinition>,
        failed: Consumer<String>,
    ) {
        val copy = ArrayList(components)
        submit({ if (automatic) repository.enterRecentIfEnabled(copy) else repository.enterRecent(copy) }, done, failed)
    }

    fun rename(id: String, name: String, done: Runnable, failed: Consumer<String>) =
        submit({ repository.rename(id, name); true }, { done.run() }, failed)

    fun overwrite(id: String, current: WorkspaceDefinition, done: Runnable, failed: Consumer<String>) =
        submit({ repository.overwrite(id, current); true }, { done.run() }, failed)

    fun delete(id: String, done: Runnable, failed: Consumer<String>) =
        submit({ repository.delete(id); true }, { done.run() }, failed)

    companion object {
        @Volatile
        private var instance: WorkspacePersistence? = null

        @JvmStatic
        @Synchronized
        fun get(context: Context): WorkspacePersistence =
            instance ?: WorkspacePersistence(context.applicationContext).also { instance = it }
    }
}
