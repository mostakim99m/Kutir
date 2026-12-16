package com.litebox.app.data

import org.json.JSONObject
import java.net.URI

data class LiteApp(
    val id: String,
    val name: String,
    val url: String,
    val desktopMode: Boolean = false,
    val forceDark: Boolean = false,
    val blockImages: Boolean = false,
    val fullscreen: Boolean = false,
    val keepScreenOn: Boolean = false,
    val javascript: Boolean = true,
) {
    val host: String
        get() = runCatching { URI(url).host }.getOrNull().orEmpty().removePrefix("www.")

    val faviconUrl: String
        get() = "https://www.google.com/s2/favicons?domain=$host&sz=128"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("url", url)
        put("desktopMode", desktopMode)
        put("forceDark", forceDark)
        put("blockImages", blockImages)
        put("fullscreen", fullscreen)
        put("keepScreenOn", keepScreenOn)
        put("javascript", javascript)
    }

    companion object {
        fun fromJson(o: JSONObject) = LiteApp(
            id = o.getString("id"),
            name = o.getString("name"),
            url = o.getString("url"),
            desktopMode = o.optBoolean("desktopMode", false),
            forceDark = o.optBoolean("forceDark", false),
            blockImages = o.optBoolean("blockImages", false),
            fullscreen = o.optBoolean("fullscreen", false),
            keepScreenOn = o.optBoolean("keepScreenOn", false),
            javascript = o.optBoolean("javascript", true),
        )

        fun normalizeUrl(input: String): String {
            val t = input.trim()
            if (t.isEmpty()) return ""
            return if (t.contains("://")) t else "https://$t"
        }

        fun isValidUrl(url: String): Boolean = runCatching {
            val u = URI(url)
            (u.scheme == "http" || u.scheme == "https") && !u.host.isNullOrBlank()
        }.getOrDefault(false)
    }
}
