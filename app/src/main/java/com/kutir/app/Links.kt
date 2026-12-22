package com.kutir.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent

/** Matching sites to lite apps and handing other links to a real browser (never back to Kutir). */
object Links {
    /** Sign-in pages must stay inside the app, or the login would land in the browser instead. */
    private val authHosts = listOf(
        "accounts.google.com", "accounts.youtube.com", "login.microsoftonline.com", "login.live.com",
        "appleid.apple.com", "github.com/login", "github.com/session", "facebook.com/login",
        "m.facebook.com/login", "api.twitter.com/oauth", "x.com/i/flow", "discord.com/oauth2",
        "auth0.com", "okta.com", "/oauth", "/login", "/signin", "/sso"
    )

    fun baseDomain(h: String?): String {
        val p = (h ?: "").lowercase().removePrefix("www.").split('.')
        return when {
            p.size <= 2 -> p.joinToString(".")
            p[p.size - 1].length == 2 && p[p.size - 2].length <= 3 -> p.takeLast(3).joinToString(".")
            else -> p.takeLast(2).joinToString(".")
        }
    }

    fun sameSite(a: String?, b: String?) =
        !a.isNullOrEmpty() && !b.isNullOrEmpty() && baseDomain(a) == baseDomain(b)

    fun isAuth(u: Uri): Boolean {
        val s = (u.host ?: "") + (u.path ?: "")
        return authHosts.any { s.contains(it, ignoreCase = true) }
    }

    /** The lite app whose site this link belongs to, if any. */
    fun appFor(c: Context, u: Uri): LiteApp? =
        Store.load(c).firstOrNull { sameSite(Uri.parse(it.url).host, u.host) }

    /**
     * A browser other than Kutir that can show the page: the default one if it supports Custom Tabs,
     * else the first that does. Link pickers (e.g. LinkPilot) are default "browsers" without Custom Tabs;
     * handing the link to them would only bring their picker back, so they are skipped when possible.
     */
    private fun browserPackage(c: Context): String? {
        val pm = c.packageManager
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val all = pm.queryIntentActivities(probe, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }.distinct().filter { it != c.packageName }
        try {
            CustomTabsClient.getPackageName(c, all, false)?.let { if (it != c.packageName) return it }
        } catch (_: Exception) { }
        val def = pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        if (def != null && def != c.packageName && def != "android") return def
        return all.firstOrNull()
    }

    /** Files that should be downloaded, not opened as a page, when a link points straight at them. */
    private val fileExt = setOf(
        "apk", "xapk", "zip", "rar", "7z", "tar", "gz", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
        "csv", "txt", "epub", "mp3", "m4a", "wav", "ogg", "flac", "mp4", "mkv", "webm", "avi", "mov",
        "jpg", "jpeg", "png", "gif", "webp", "heic", "exe", "msi", "dmg", "iso", "bin", "torrent"
    )

    fun looksLikeFile(u: Uri): Boolean {
        val last = u.lastPathSegment ?: return false
        val ext = last.substringAfterLast('.', "").lowercase()
        return ext in fileExt
    }

    /**
     * A link to another site: the app made for it if one is installed (Play Store, YouTube, Maps…),
     * otherwise a Custom Tab of a real browser.
     */
    fun openOutside(c: Context, u: Uri, toolbarColor: Int? = null) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            try {
                c.startActivity(Intent(Intent.ACTION_VIEW, u)
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                    .addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER or Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) { /* no app for it: use the browser */ }
        } else if (u.host == "play.google.com" && u.path?.startsWith("/store") == true) {
            try {
                c.startActivity(Intent(Intent.ACTION_VIEW, u).setPackage("com.android.vending")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: Exception) {}
        }
        openInBrowser(c, u, toolbarColor)
    }

    /** Opens a web link in a Custom Tab of a real browser. */
    fun openInBrowser(c: Context, u: Uri, toolbarColor: Int? = null) {
        val pkg = browserPackage(c)
        if (pkg == null) {
            Toast.makeText(c, "No browser found", Toast.LENGTH_SHORT).show(); return
        }
        try {
            val b = CustomTabsIntent.Builder().setShowTitle(true)
            if (toolbarColor != null) {
                b.setDefaultColorSchemeParams(
                    androidx.browser.customtabs.CustomTabColorSchemeParams.Builder()
                        .setToolbarColor(toolbarColor).build())
            }
            val ct = b.build()
            ct.intent.setPackage(pkg)
            if (c !is android.app.Activity) ct.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ct.launchUrl(c, u)
        } catch (_: Exception) {
            try {
                c.startActivity(Intent(Intent.ACTION_VIEW, u).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(c, "No browser found", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** The intent that opens a lite app; the same for home, shortcuts and links, so its task is reused. */
    fun appIntent(c: Context, slot: Int, url: String? = null): Intent =
        Intent(c, WEB_CLASSES[slot]).setAction(Intent.ACTION_VIEW).apply {
            if (url != null) putExtra(EXTRA_URL, url)
        }

    const val EXTRA_URL = "com.kutir.app.URL"

    fun firstUrl(text: String?): String? =
        text?.let { Regex("https?://\\S+").find(it)?.value?.trimEnd('.', ',', ')', '"', '\'') }
}
