package com.kutir.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Apps, their settings and Kutir's settings in one JSON file. Logins (cookies) are not included. */
object Backup {
    fun export(c: Context): String {
        val apps = JSONArray()
        Store.load(c).forEach { apps.put(it.toJson()) }
        return JSONObject().put("kutir", 1).put("apps", apps).put("settings", Store.settingsJson(c)).toString(2)
    }

    /** Replaces the app list and settings; returns the number of apps, or -1 if this is not a backup. */
    fun import(c: Context, text: String): Int {
        val o = try { JSONObject(text) } catch (_: Exception) { return -1 }
        if (!o.has("kutir") || !o.has("apps")) return -1
        val old = Store.load(c).associateBy { it.slot }
        val arr = o.getJSONArray("apps")
        val list = mutableListOf<LiteApp>()
        for (i in 0 until arr.length()) {
            val a = try { LiteApp.fromJson(arr.getJSONObject(i)) } catch (_: Exception) { continue }
            if (a.slot !in 0 until Store.MAX || list.any { it.slot == a.slot }) continue
            list.add(a)
        }
        // A slot that now holds a different site must not keep the old site's logins or icon.
        for (a in list) {
            val before = old[a.slot]
            if (before == null || !Links.sameSite(android.net.Uri.parse(before.url).host, android.net.Uri.parse(a.url).host)) {
                Store.markClear(c, a.slot); Icons.delete(c, a.slot)
            }
        }
        for (s in old.keys) if (list.none { it.slot == s }) { Store.markClear(c, s); Icons.delete(c, s) }
        Store.save(c, list)
        o.optJSONObject("settings")?.let { s ->
            val cur = Store.settings(c)
            Store.saveSettings(c, cur.copy(
                builtin = s.optBoolean("builtin", cur.builtin), listUrl = s.optString("listUrl", cur.listUrl),
                rules = s.optString("rules", cur.rules), lockMain = s.optBoolean("lockMain", cur.lockMain),
                grid = s.optBoolean("grid", cur.grid), theme = s.optInt("theme", cur.theme),
                defaults = s.optJSONObject("defaults")?.let { d ->
                    LiteApp.fromJson(d.put("name", "").put("url", "").put("slot", 0)) } ?: cur.defaults))
        }
        return list.size
    }
}
