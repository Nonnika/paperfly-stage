package cn.paperfly.workbench.data

import cn.paperfly.workbench.model.AppTarget
import cn.paperfly.workbench.model.DockEntry
import cn.paperfly.workbench.model.SplitWeights
import cn.paperfly.workbench.model.WindowPlacement
import cn.paperfly.workbench.model.WorkspaceCard
import cn.paperfly.workbench.model.WorkspaceDefinition
import cn.paperfly.workbench.model.WorkspaceLibrary
import cn.paperfly.workbench.model.WorkspaceOptions
import cn.paperfly.workbench.model.WorkspaceStyle
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

/** Versioned local format. New fields require a schema migration, not silent fallback. */
class WorkspaceCodec {
    @Throws(IOException::class)
    fun decode(json: String): WorkspaceLibrary {
        try {
            val root = JSONObject(json)
            val version = root.getInt("schemaVersion")
            if (version < 1 || version > SCHEMA_VERSION) {
                throw IOException("工作台数据版本不受支持，请使用对应版本的 App")
            }
            val saved = ArrayList<WorkspaceDefinition>()
            val items = root.getJSONArray("saved")
            for (i in 0 until items.length()) saved.add(readDefinition(items.getJSONObject(i), version))
            val choices = if (version >= 11) readPortraitChoices(root.getJSONObject("portraitChoices")) else emptyMap()
            val autoImport: Any = if (version >= 12) root.get("autoImportRecentApps") else false
            if (autoImport !is Boolean) throw IllegalArgumentException("Invalid automatic import setting")
            return WorkspaceLibrary(readDefinition(root.getJSONObject("current"), version), saved, choices, autoImport)
        } catch (error: JSONException) {
            throw IOException("工作台配置无法读取，原文件已保留", error)
        } catch (error: IllegalArgumentException) {
            throw IOException("工作台配置无法读取，原文件已保留", error)
        }
    }

    @Throws(IOException::class)
    fun encode(library: WorkspaceLibrary): String {
        try {
            val saved = JSONArray()
            for (definition in library.saved) saved.put(writeDefinition(definition))
            val choices = JSONObject()
            for ((key, value) in library.portraitChoices) choices.put(key, value.name)
            return JSONObject().put("schemaVersion", SCHEMA_VERSION)
                .put("current", writeDefinition(library.current)).put("saved", saved)
                .put("portraitChoices", choices).put("autoImportRecentApps", library.autoImportRecentApps)
                .toString()
        } catch (error: JSONException) {
            throw IOException("工作台配置无法保存", error)
        }
    }

    @Throws(JSONException::class)
    private fun readPortraitChoices(value: JSONObject): Map<String, WorkspaceLibrary.PortraitChoice> {
        val choices = LinkedHashMap<String, WorkspaceLibrary.PortraitChoice>()
        val keys = value.keys()
        while (keys.hasNext()) {
            val packageName = keys.next()
            choices[packageName] = WorkspaceLibrary.PortraitChoice.valueOf(requiredString(value, packageName))
        }
        return choices
    }

    @Throws(IOException::class)
    fun migrateLegacy(components: String): WorkspaceLibrary {
        try {
            val values = JSONArray(components)
            val cards = ArrayList<WorkspaceCard>()
            val packages = HashSet<String>()
            for (i in 0 until values.length()) {
                if (values.get(i) !is String) continue
                val app = try {
                    AppTarget(values.getString(i))
                } catch (_: IllegalArgumentException) {
                    continue
                }
                if (packages.add(app.packageName)) {
                    cards.add(WorkspaceCard.single(UUID.randomUUID().toString(), app))
                }
            }
            return WorkspaceLibrary(
                WorkspaceDefinition(WorkspaceDefinition.CURRENT_ID, "当前工作台", cards, WorkspaceStyle.DEFAULT),
                emptyList(),
            )
        } catch (error: JSONException) {
            throw IOException("旧工作台列表无法读取，原数据已保留", error)
        }
    }

    @Throws(JSONException::class)
    private fun readDefinition(value: JSONObject, version: Int): WorkspaceDefinition {
        val style = value.getJSONObject("style")
        val cardMode = when {
            version >= 9 -> style.getInt("cardMode")
            version >= 2 && style.getBoolean("compactCards") -> WorkspaceStyle.CARDS_COMPACT
            else -> WorkspaceStyle.CARDS_DEFAULT
        }
        val preferences = WorkspaceStyle(
            style.getInt("backgroundStart"), style.getInt("backgroundMiddle"),
            style.getInt("backgroundEnd"), style.getInt("portraitRailDp"), style.getInt("landscapeRailDp"),
            style.getDouble("maxRailFraction").toFloat(), version >= 2 && style.getBoolean("railRight"), cardMode,
            if (version >= 2) style.getDouble("primaryScale").toFloat() else 1f,
            if (version >= 2) style.getString("backgroundUri") else "",
            if (version >= 3) style.getDouble("aspectRatio").toFloat() else 0f,
            version >= 4 && style.getBoolean("wallpaperBackground"),
        )
        val cards = ArrayList<WorkspaceCard>()
        val items = value.getJSONArray("cards")
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            val apps = ArrayList<AppTarget>()
            val targets = item.getJSONArray("apps")
            for (j in 0 until targets.length()) {
                if (version >= 6) {
                    val target = targets.getJSONObject(j)
                    apps.add(AppTarget(target.getString("id"), target.getString("component")))
                } else {
                    apps.add(AppTarget(targets.getString(j)))
                }
            }
            val placements = LinkedHashMap<String, WindowPlacement>()
            if (version >= 5) {
                val positions = item.getJSONObject("placements")
                val keys = positions.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val p = positions.getJSONObject(key)
                    placements[key] = WindowPlacement(
                        p.getDouble("x").toFloat(), p.getDouble("y").toFloat(),
                        p.getDouble("width").toFloat(), p.getDouble("height").toFloat(),
                        if (version >= 6) p.getInt("order") else 0,
                    )
                }
                if (placements.size != apps.size) throw IllegalArgumentException("Missing window placement")
            }
            val weights: Map<String, Float>
            if (version >= 8) {
                val panes = LinkedHashMap<String, Float>()
                val paneObject = item.getJSONObject("paneWeights")
                val keys = paneObject.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    panes[key] = paneObject.getDouble(key).toFloat()
                }
                weights = panes
            } else {
                weights = SplitWeights.legacy(apps, if (version >= 2) item.getDouble("firstWeight").toFloat() else .5f)
            }
            cards.add(
                WorkspaceCard(
                    item.getString("id"), apps,
                    if (version >= 6) item.getString("focusedWindowId")
                    else AppTarget(item.getString("focusedComponent")).id,
                    weights, if (version >= 2) item.getInt("axis") else 0,
                    version >= 5 && item.getBoolean("freeform"), placements,
                ),
            )
        }
        var options = WorkspaceOptions.DEFAULT
        if (version >= 7) options = readOptions(value.getJSONObject("options"), version)
        return WorkspaceDefinition(value.getString("id"), value.getString("name"), cards, preferences, options)
    }

    @Throws(JSONException::class)
    private fun strings(values: JSONArray): List<String> {
        val result = ArrayList<String>()
        for (i in 0 until values.length()) {
            if (values.get(i) !is String) throw IllegalArgumentException("Expected string")
            result.add(values.getString(i))
        }
        return result
    }

    @Throws(JSONException::class)
    private fun readOptions(options: JSONObject, version: Int): WorkspaceOptions {
        val recent = strings(options.getJSONArray("recentApps"))
        val minimized = strings(options.getJSONArray("minimizedWindows"))
        val minimizedIds = LinkedHashSet(minimized)
        if (minimizedIds.size != minimized.size) throw IllegalArgumentException("Duplicate minimized window")
        val visible = options.getBoolean("dockVisible")
        val autoHide = options.getBoolean("dockAutoHide")
        if (version < 10) {
            return WorkspaceOptions(strings(options.getJSONArray("pinnedApps")), recent, minimizedIds, visible, autoHide)
        }
        val entries = ArrayList<DockEntry>()
        val items = options.getJSONArray("dockEntries")
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            when (requiredString(item, "kind")) {
                "app" -> entries.add(DockEntry.app(requiredString(item, "component")))
                "folder" -> entries.add(
                    DockEntry.folder(
                        requiredString(item, "id"), requiredString(item, "name"),
                        strings(item.getJSONArray("members")),
                    ),
                )
                else -> throw IllegalArgumentException("Invalid Dock entry kind")
            }
        }
        return WorkspaceOptions.fromDockEntries(entries, recent, minimizedIds, visible, autoHide)
    }

    @Throws(JSONException::class)
    private fun requiredString(value: JSONObject, key: String): String {
        val item = value.get(key)
        if (item !is String) throw IllegalArgumentException("Expected string")
        return item
    }

    @Throws(JSONException::class)
    private fun writeOptions(options: WorkspaceOptions): JSONObject {
        val entries = JSONArray()
        for (entry in options.dockEntries) {
            if (entry.isFolder()) {
                entries.put(
                    JSONObject().put("kind", "folder").put("id", entry.id).put("name", entry.name)
                        .put("members", JSONArray(entry.members)),
                )
            } else {
                entries.put(JSONObject().put("kind", "app").put("component", entry.component))
            }
        }
        return JSONObject().put("dockEntries", entries).put("recentApps", JSONArray(options.recentApps))
            .put("minimizedWindows", JSONArray(options.minimizedWindows))
            .put("dockVisible", options.dockVisible).put("dockAutoHide", options.dockAutoHide)
    }

    @Throws(JSONException::class)
    private fun writeDefinition(definition: WorkspaceDefinition): JSONObject {
        val style = definition.style
        val preferences = JSONObject().put("backgroundStart", style.backgroundStart)
            .put("backgroundMiddle", style.backgroundMiddle).put("backgroundEnd", style.backgroundEnd)
            .put("portraitRailDp", style.portraitRailDp).put("landscapeRailDp", style.landscapeRailDp)
            .put("maxRailFraction", style.maxRailFraction.toDouble()).put("railRight", style.railRight)
            .put("cardMode", style.cardMode).put("primaryScale", style.primaryScale.toDouble())
            .put("backgroundUri", style.backgroundUri).put("aspectRatio", style.aspectRatio.toDouble())
            .put("wallpaperBackground", style.wallpaperBackground)
        val cards = JSONArray()
        for (card in definition.cards) {
            val apps = JSONArray()
            for (app in card.apps) apps.put(JSONObject().put("id", app.id).put("component", app.component))
            val positions = JSONObject()
            for ((key, p) in card.placements) {
                positions.put(
                    key,
                    JSONObject().put("x", p.x.toDouble()).put("y", p.y.toDouble())
                        .put("width", p.width.toDouble()).put("height", p.height.toDouble()).put("order", p.order),
                )
            }
            val weights = JSONObject()
            for ((key, weight) in card.paneWeights) weights.put(key, weight.toDouble())
            cards.put(
                JSONObject().put("id", card.id).put("apps", apps)
                    .put("focusedWindowId", card.focusedWindowId).put("paneWeights", weights)
                    .put("axis", card.axis).put("freeform", card.freeform).put("placements", positions),
            )
        }
        return JSONObject().put("id", definition.id).put("name", definition.name).put("cards", cards)
            .put("style", preferences).put("options", writeOptions(definition.options))
    }

    companion object {
        const val SCHEMA_VERSION = 12
    }
}
