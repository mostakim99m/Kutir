package com.kutir.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LiteApp(
    val name: String,
    val url: String,
    val slot: Int,
    val dark: Boolean = false,
    val adblock: Boolean = true,
    val desktop: Boolean = false,
    val css: String = "",
    val blockImages: Boolean = false,
    val keepOn: Boolean = false,
    val fullscreen: Boolean = false,
    val pullRefresh: Boolean = true,
    val lock: Boolean = false,
    val chromeUA: Boolean = true
)

const val DEFAULT_LIST_URL = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"

data class Settings(
    val builtin: Boolean = true,
    val listUrl: String = DEFAULT_LIST_URL,
    val rules: String = "",
    val lockMain: Boolean = false
)

/** Shared by all processes through plain files (each Lite App runs in its own process). */
object Store {
    const val MAX = 10
    private fun file(c: Context) = File(c.filesDir, "apps.json")
    private fun settingsFile(c: Context) = File(c.filesDir, "settings.json")

    fun load(c: Context): MutableList<LiteApp> {
        val out = mutableListOf<LiteApp>()
        try {
            val arr = JSONArray(file(c).readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(LiteApp(
                    o.getString("name"), o.getString("url"), o.getInt("slot"),
                    o.optBoolean("dark", false), o.optBoolean("adblock", true),
                    o.optBoolean("desktop", false), o.optString("css", ""),
                    o.optBoolean("blockImages", false), o.optBoolean("keepOn", false),
                    o.optBoolean("fullscreen", false), o.optBoolean("pullRefresh", true),
                    o.optBoolean("lock", false), o.optBoolean("chromeUA", true)
                ))
            }
        } catch (_: Exception) {}
        return out
    }

    fun save(c: Context, list: List<LiteApp>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("name", it.name).put("url", it.url)
                .put("slot", it.slot).put("dark", it.dark).put("adblock", it.adblock)
                .put("desktop", it.desktop).put("css", it.css)
                .put("blockImages", it.blockImages).put("keepOn", it.keepOn)
                .put("fullscreen", it.fullscreen).put("pullRefresh", it.pullRefresh)
                .put("lock", it.lock).put("chromeUA", it.chromeUA))
        }
        val tmp = File(c.filesDir, "apps.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file(c))
    }

    fun find(c: Context, slot: Int) = load(c).firstOrNull { it.slot == slot }
    fun freeSlot(list: List<LiteApp>) = (0 until MAX).firstOrNull { s -> list.none { it.slot == s } }

    fun settings(c: Context): Settings = try {
        val o = JSONObject(settingsFile(c).readText())
        Settings(o.optBoolean("builtin", true), o.optString("listUrl", DEFAULT_LIST_URL),
            o.optString("rules", ""), o.optBoolean("lockMain", false))
    } catch (_: Exception) { Settings() }

    fun saveSettings(c: Context, s: Settings) {
        settingsFile(c).writeText(
            JSONObject().put("builtin", s.builtin).put("listUrl", s.listUrl).put("rules", s.rules)
                .put("lockMain", s.lockMain).toString())
    }

    // After a Lite App is deleted its cookies are wiped the next time that slot starts.
    fun markClear(c: Context, slot: Int) { File(c.filesDir, "clear_$slot").writeText("1") }
    fun takeClear(c: Context, slot: Int): Boolean {
        val f = File(c.filesDir, "clear_$slot")
        return f.exists().also { if (it) f.delete() }
    }
}
