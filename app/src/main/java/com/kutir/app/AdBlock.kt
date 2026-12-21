package com.kutir.app

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Layers: built-in list, imported hosts list, user rules.
 * Rule syntax:  example.com  (site + subdomains) | *word* or a/path/ (URL contains) | @@example.com (never block) | # comment
 */
object AdBlock {
    private val builtin = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "googletagservices.com",
        "adservice.google.com", "google-analytics.com", "adnxs.com", "adsrvr.org", "taboola.com",
        "outbrain.com", "criteo.com", "criteo.net", "rubiconproject.com", "pubmatic.com",
        "openx.net", "casalemedia.com", "amazon-adsystem.com", "moatads.com", "scorecardresearch.com",
        "quantserve.com", "hotjar.com", "adform.net", "smartadserver.com", "advertising.com",
        "yieldmo.com", "33across.com", "media.net", "mgid.com", "revcontent.com", "popads.net",
        "propellerads.com", "exoclick.com", "juicyads.com", "adcolony.com", "applovin.com",
        "adsafeprotected.com", "serving-sys.com", "bidswitch.net", "contextweb.com", "lijit.com",
        "sharethrough.com", "teads.tv", "tremorhub.com", "zedo.com", "ads.yahoo.com",
        "adsterra.com", "onesignal.com", "chartbeat.net", "krxd.net", "demdex.net", "bluekai.com"
    )
    private var useBuiltin = true
    private var imported: Set<String> = emptySet()
    private var customDomains = HashSet<String>()
    private var allow = HashSet<String>()
    private var keywords = ArrayList<String>()

    /** Hides ad boxes that stay empty after their network requests are blocked. */
    const val COSMETIC_JS = "(function(){if(document.getElementById('kutir-adhide'))return;" +
        "var s=document.createElement('style');s.id='kutir-adhide';" +
        "s.textContent='ins.adsbygoogle,.adsbygoogle,[id^=\\'google_ads_\\'],[id^=\\'div-gpt-ad\\'],[data-ad-slot],[data-ad-client],' +" +
        "'iframe[src*=\\'doubleclick.net\\'],iframe[src*=\\'googlesyndication\\']{display:none!important}';" +
        "(document.head||document.documentElement).appendChild(s);})()"

    fun listFile(c: Context) = File(c.filesDir, "blocklist.txt")

    fun load(c: Context) {
        val s = Store.settings(c)
        useBuiltin = s.builtin
        val set = HashSet<String>()
        val f = listFile(c)
        if (f.exists()) {
            try { f.forEachLine { l -> if (l.isNotEmpty()) set.add(l) } } catch (_: Exception) {}
        }
        imported = set
        customDomains = HashSet(); allow = HashSet(); keywords = ArrayList()
        for (line in s.rules.lines()) {
            val t = line.trim().lowercase()
            if (t.isEmpty() || t.startsWith("#")) continue
            if (t.startsWith("@@")) {
                allow.add(t.removePrefix("@@").trim())
            } else if (t.contains('*') || t.contains('/')) {
                val k = t.replace("*", "")
                if (k.isNotEmpty()) keywords.add(k)
            } else {
                customDomains.add(t.removePrefix("||").removeSuffix("^"))
            }
        }
    }

    private fun matches(set: Set<String>, host: String): Boolean {
        if (set.isEmpty()) return false
        var h = host
        while (true) {
            if (h in set) return true
            val i = h.indexOf('.')
            if (i < 0) return false
            h = h.substring(i + 1)
        }
    }

    fun isBlocked(u: Uri, firstParty: Boolean = false): Boolean {
        val host = u.host?.lowercase() ?: return false
        if (matches(allow, host)) return false
        if (keywords.isNotEmpty()) {
            val full = u.toString().lowercase()
            if (keywords.any { full.contains(it) }) return true
        }
        if (matches(customDomains, host)) return true
        if (firstParty) return false
        if (useBuiltin && matches(builtin, host)) return true
        return matches(imported, host)
    }

    private val domainRe = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")
    /** Adblock-style options that still mean "block this whole domain". */
    private val wholeDomainOptions = setOf("third-party", "3p", "important", "all", "document", "popup")

    /** One line of a hosts file, a domain list or an Adblock (EasyList) list → a domain to block, or null. */
    internal fun parseHost(raw: String): String? {
        val r = raw.trim()
        if (r.isEmpty() || r.startsWith("!") || r.startsWith("@@") || r.startsWith("[")) return null
        if (r.contains("##") || r.contains("#@") || r.contains("#?") || r.contains("#$")) return null
        val l = r.substringBefore('#').trim().lowercase()
        if (l.isEmpty() || l.contains("domain=")) return null
        val t = l.split(Regex("\\s+"))
        val d = when {
            t.size >= 2 && (t[0] == "0.0.0.0" || t[0] == "127.0.0.1") -> t[1]
            t.size == 1 && l.startsWith("||") -> {
                // ||example.com^ or ||example.com^$third-party; anything narrower (a path, $script…) is skipped
                val body = l.removePrefix("||")
                val host = body.substringBefore('^').substringBefore('$')
                val rest = body.removePrefix(host)
                if (rest.isNotEmpty() && !rest.startsWith("^")) return null
                val opts = rest.removePrefix("^").let { if (it.startsWith("$")) it.substring(1) else if (it.isEmpty()) "" else return null }
                if (opts.isNotEmpty() && opts.split(',').any { it !in wholeDomainOptions }) return null
                host
            }
            t.size == 1 -> l
            else -> return null
        }
        if (!domainRe.matches(d)) return null
        if (d.all { it.isDigit() || it == '.' }) return null
        return d
    }

    /**
     * Downloads several hosts / domain lists and merges them into one file.
     * done(total, failedLists) runs on the main thread.
     */
    @Volatile private var downloading = false

    /** Downloads the chosen lists when they are missing or older than a week (quietly, in the background). */
    fun refreshIfStale(c: Context) {
        val urls = Store.settings(c).listUrl.lines().map { it.trim() }.filter { it.startsWith("http") }
        if (urls.isEmpty() || downloading) return
        val f = listFile(c)
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 7L * 24 * 3600 * 1000) return
        download(c, urls) { _, _ -> }
    }

    fun download(c: Context, urls: List<String>, done: (Int, Int) -> Unit) {
        val app = c.applicationContext
        downloading = true
        Thread {
            val out = HashSet<String>()
            var failed = 0
            for (u in urls) {
                var parsed = 0
                try {
                    val conn = URL(u).openConnection() as HttpURLConnection
                    conn.connectTimeout = 15000
                    conn.readTimeout = 30000
                    conn.inputStream.bufferedReader().useLines { lines ->
                        for (raw in lines) parseHost(raw)?.let { out.add(it); parsed++ }
                    }
                } catch (_: Exception) {}
                if (parsed == 0) failed++
            }
            if (out.isNotEmpty()) listFile(app).writeText(out.joinToString("\n"))
            val total = out.size
            downloading = false
            Handler(Looper.getMainLooper()).post { done(total, failed) }
        }.start()
    }
}
