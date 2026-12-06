package cn.paperfly.workbench

import org.json.JSONArray
import org.json.JSONObject

/** Build genuine legacy fields, rather than just changing a new document's version number. */
object LegacyWorkspaceFixture {
    @Throws(Exception::class)
    fun downgrade(root: JSONObject, version: Int): JSONObject {
        root.put("schemaVersion", version)
        if (version < 12) root.remove("autoImportRecentApps")
        if (version < 11) root.remove("portraitChoices")
        convert(root.getJSONObject("current"), version)
        val saved = root.getJSONArray("saved")
        for (i in 0 until saved.length()) convert(saved.getJSONObject(i), version)
        return root
    }

    @Throws(Exception::class)
    private fun convert(definition: JSONObject, version: Int) {
        if (version < 9) {
            val style = definition.getJSONObject("style")
            style.put("compactCards", style.getInt("cardMode") == 1)
            style.remove("cardMode")
        }
        if (version < 7) {
            definition.remove("options")
        } else if (version < 10) {
            val options = definition.getJSONObject("options")
            val entries = options.getJSONArray("dockEntries")
            val pins = JSONArray()
            for (i in 0 until entries.length()) {
                val entry = entries.getJSONObject(i)
                if (entry.getString("kind") == "app") {
                    pins.put(entry.getString("component"))
                } else {
                    val members = entry.getJSONArray("members")
                    for (j in 0 until members.length()) pins.put(members.getString(j))
                }
            }
            options.put("pinnedApps", pins)
            options.remove("dockEntries")
        }
        val cards = definition.getJSONArray("cards")
        for (i in 0 until cards.length()) {
            val card = cards.getJSONObject(i)
            val targets = card.getJSONArray("apps")
            if (version < 8) {
                card.put(
                    "firstWeight",
                    if (targets.length() == 1) 0.5
                    else card.getJSONObject("paneWeights").getDouble(targets.getJSONObject(0).getString("id")),
                )
                card.remove("paneWeights")
            }
            if (version < 6) {
                val old = JSONArray()
                for (j in 0 until targets.length()) old.put(targets.getJSONObject(j).getString("component"))
                card.put("apps", old)
                card.put("focusedComponent", card.getString("focusedWindowId"))
                card.remove("focusedWindowId")
            }
        }
    }
}
