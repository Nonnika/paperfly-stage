package cn.paperfly.workbench.data

import cn.paperfly.workbench.model.RecentWorkspace
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import java.io.IOException
import java.util.UUID

/** Synchronous, serialized repository. The Android facade runs all calls on its storage executor. */
class WorkspaceRepository(private val storage: WorkspaceStorage) {
    private val codec = WorkspaceCodec()
    private var library: WorkspaceLibrary? = null
    private var committed: String? = null

    @Synchronized
    @Throws(IOException::class)
    fun load(): WorkspaceLibrary {
        library?.let { return it }
        val existing = storage.read()
        val loaded = if (existing == null) codec.migrateLegacy(storage.legacyComponents()) else codec.decode(existing)
        val encoded = codec.encode(loaded)
        // Commit migrations before publishing the cache.
        if (existing == null || existing != encoded) storage.write(encoded)
        library = loaded
        committed = encoded
        return loaded
    }

    @Synchronized
    @Throws(IOException::class)
    fun saveCurrent(current: WorkspaceDefinition) {
        commit(load().withCurrent(current))
    }

    @Synchronized
    @Throws(IOException::class)
    fun setPortraitChoice(packageName: String, choice: WorkspaceLibrary.PortraitChoice?): WorkspaceLibrary {
        val current = load()
        val updated = try {
            current.withPortraitChoice(packageName, choice)
        } catch (invalid: IllegalArgumentException) {
            throw IOException("应用标识无效", invalid)
        }
        commit(updated)
        return library!!
    }

    @Synchronized
    @Throws(IOException::class)
    fun setAutoImportRecentApps(enabled: Boolean): WorkspaceLibrary {
        commit(load().withAutoImportRecentApps(enabled))
        return library!!
    }

    @Synchronized
    @Throws(IOException::class)
    fun enterRecentIfEnabled(components: List<String>): WorkspaceDefinition {
        val current = load()
        return if (current.shouldAutoImportRecentApps()) enterRecent(components) else current.current
    }

    @Synchronized
    @Throws(IOException::class)
    fun enterRecent(components: List<String>): WorkspaceDefinition {
        val current = RecentWorkspace.merge(load().current, components)
        saveCurrent(current)
        return current
    }

    @Synchronized
    @Throws(IOException::class)
    fun saveAs(current: WorkspaceDefinition, name: String?): WorkspaceDefinition {
        if (name == null || name.trim().isEmpty()) throw IOException("请输入组合名称")
        val saved = current.withOptions(current.options.recipe()).named(UUID.randomUUID().toString(), name.trim())
        val list = ArrayList(load().saved)
        list.add(saved)
        commit(load().withSaved(list))
        return saved
    }

    @Synchronized
    @Throws(IOException::class)
    fun activate(id: String): WorkspaceDefinition {
        val saved = find(id)
        val current = saved.named(WorkspaceDefinition.CURRENT_ID, saved.name)
        saveCurrent(current)
        return current
    }

    @Synchronized
    @Throws(IOException::class)
    fun rename(id: String, name: String?) {
        if (name == null || name.trim().isEmpty()) throw IOException("请输入组合名称")
        val saved = find(id)
        val list = ArrayList(load().saved)
        list[list.indexOf(saved)] = saved.named(saved.id, name.trim())
        commit(load().withSaved(list))
    }

    @Synchronized
    @Throws(IOException::class)
    fun overwrite(id: String, current: WorkspaceDefinition) {
        val saved = find(id)
        val list = ArrayList(load().saved)
        list[list.indexOf(saved)] = current.withOptions(current.options.recipe()).named(saved.id, saved.name)
        commit(load().withSaved(list))
    }

    @Synchronized
    @Throws(IOException::class)
    fun delete(id: String) {
        val saved = find(id)
        val list = ArrayList(load().saved)
        list.remove(saved)
        commit(load().withSaved(list))
    }

    @Throws(IOException::class)
    private fun find(id: String): WorkspaceDefinition =
        load().saved.firstOrNull { it.id == id } ?: throw IOException("这个工作台组合已删除")

    @Throws(IOException::class)
    private fun commit(updated: WorkspaceLibrary) {
        val encoded = codec.encode(updated)
        if (encoded == committed) return
        storage.write(encoded)
        library = updated
        committed = encoded
    }
}
