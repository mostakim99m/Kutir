package com.kutir.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LiteApp(
    val name: String,
    val url: String,
    val slot: Int,
    /** 0 = follow Kutir's theme (and the phone), 1 = always dark, 2 = always light. */
    val darkMode: Int = 0,
    val adblock: Boolean = true,
    val desktop: Boolean = false,
    val css: String = "",
    val blockImages: Boolean = false,
    val keepOn: Boolean = false,
    val fullscreen: Boolean = false,
    val pullRefresh: Boolean = true,
    val lock: Boolean = false,
    val chromeUA: Boolean = true,
    val toolbar: Boolean = true,
    val externalLinks: Boolean = true,
    val siteColor: Boolean = true,
    val textZoom: Int = 100,
    val autoHideBar: Boolean = true,
    val js: String = "",
    val folder: String = ""
) {
    fun toJson(): JSONObject = JSONObject().put("name", name).put("url", url).put("slot", slot)
        .put("darkMode", darkMode).put("adblock", adblock).put("desktop", desktop).put("css", css)
        .put("blockImages", blockImages).put("keepOn", keepOn).put("fullscreen", fullscreen)
        .put("pullRefresh", pullRefresh).put("lock", lock).put("chromeUA", chromeUA)
        .put("toolbar", toolbar).put("externalLinks", externalLinks).put("siteColor", siteColor)
        .put("textZoom", textZoom).put("autoHideBar", autoHideBar).put("js", js).put("folder", folder)

    companion object {
        fun fromJson(o: JSONObject) = LiteApp(
            o.getString("name"), o.getString("url"), o.getInt("slot"),
            // older versions had only "dark" (on = always dark, off = light pages even in dark theme)
            if (o.has("darkMode")) o.optInt("darkMode", 0).coerceIn(0, 2) else if (o.optBoolean("dark", false)) 1 else 0,
            o.optBoolean("adblock", true),
            o.optBoolean("desktop", false), o.optString("css", ""),
            o.optBoolean("blockImages", false), o.optBoolean("keepOn", false),
            o.optBoolean("fullscreen", false), o.optBoolean("pullRefresh", true),
            o.optBoolean("lock", false), o.optBoolean("chromeUA", true),
            o.optBoolean("toolbar", true), o.optBoolean("externalLinks", true),
            o.optBoolean("siteColor", true), o.optInt("textZoom", 100).coerceIn(50, 200),
            o.optBoolean("autoHideBar", true), o.optString("js", ""), o.optString("folder", "")
        )
    }
}

const val EASYLIST_URL = "https://easylist.to/easylist/easylist.txt"
const val STEVENBLACK_URL = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
const val DEFAULT_LIST_URL = EASYLIST_URL

data class Settings(
    val builtin: Boolean = true,
    val listUrl: String = DEFAULT_LIST_URL,
    val rules: String = "",
    val lockMain: Boolean = false,
    val grid: Boolean = true,
    /** 0 = follow the phone, 1 = light, 2 = dark. */
    val theme: Int = 0,
    /** Settings every new app starts with (name, url and slot are ignored). */
    val defaults: LiteApp = LiteApp("", "", 0),
    /** Bumped when Kutir changes the default lists, so existing installs get them once. */
    val listsVersion: Int = 1
)

/** Shared by all processes through plain files (each Lite App runs in its own process). */
object Store {
    const val MAX = 30
    private fun file(c: Context) = File(c.filesDir, "apps.json")
    private fun settingsFile(c: Context) = File(c.filesDir, "settings.json")

    fun load(c: Context): MutableList<LiteApp> {
        val out = mutableListOf<LiteApp>()
        try {
            val arr = JSONArray(file(c).readText())
            for (i in 0 until arr.length()) out.add(LiteApp.fromJson(arr.getJSONObject(i)))
        } catch (_: Exception) {}
        return out
    }

    fun save(c: Context, list: List<LiteApp>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val tmp = File(c.filesDir, "apps.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file(c))
    }

    fun update(c: Context, app: LiteApp) {
        val list = load(c)
        val i = list.indexOfFirst { it.slot == app.slot }
        if (i >= 0) { list[i] = app; save(c, list) }
    }

    /** A new app with the user's default settings. */
    fun newApp(c: Context, name: String, url: String, slot: Int) =
        settings(c).defaults.copy(name = name, url = url, slot = slot, css = "", js = "", folder = "")

    fun find(c: Context, slot: Int) = load(c).firstOrNull { it.slot == slot }
    fun freeSlot(list: List<LiteApp>) = (0 until MAX).firstOrNull { s -> list.none { it.slot == s } }

    fun settings(c: Context): Settings = try {
        val o = JSONObject(settingsFile(c).readText())
        Settings(o.optBoolean("builtin", true), o.optString("listUrl", DEFAULT_LIST_URL),
            o.optString("rules", ""), o.optBoolean("lockMain", false), o.optBoolean("grid", true),
            o.optInt("theme", 0),
            o.optJSONObject("defaults")?.let { d ->
                LiteApp.fromJson(d.put("name", "").put("url", "").put("slot", 0)) } ?: LiteApp("", "", 0),
            o.optInt("listsVersion", 0))
    } catch (_: Exception) { Settings() }

    fun settingsJson(c: Context): JSONObject = try { JSONObject(settingsFile(c).readText()) } catch (_: Exception) { JSONObject() }

    fun saveSettings(c: Context, s: Settings) {
        settingsFile(c).writeText(
            JSONObject().put("builtin", s.builtin).put("listUrl", s.listUrl).put("rules", s.rules)
                .put("lockMain", s.lockMain).put("grid", s.grid).put("theme", s.theme)
                .put("defaults", s.defaults.toJson()).put("listsVersion", s.listsVersion).toString())
    }

    // After a Lite App is deleted its cookies are wiped the next time that slot starts.
    fun markClear(c: Context, slot: Int) { File(c.filesDir, "clear_$slot").writeText("1") }
    fun takeClear(c: Context, slot: Int): Boolean {
        val f = File(c.filesDir, "clear_$slot")
        return f.exists().also { if (it) f.delete() }
    }
}
