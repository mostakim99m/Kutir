package com.kutir.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Entry point for links from other apps (when Kutir is picked to open web links) and for "Share to Kutir".
 * A link of a site that has a lite app opens in that app; any other link goes to a real browser.
 * A shared link opens the home screen, ready to add it as an app.
 */
class LinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val i = intent
        when (i?.action) {
            Intent.ACTION_VIEW -> i.data?.let { route(it) }
            Intent.ACTION_SEND -> {
                val url = Links.firstUrl(i.getStringExtra(Intent.EXTRA_TEXT))
                if (url != null) {
                    startActivity(Intent(this, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_ADD_URL, url)
                        .putExtra(MainActivity.EXTRA_ADD_NAME, i.getStringExtra(Intent.EXTRA_SUBJECT))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                }
            }
        }
        finish()
    }

    private fun route(u: Uri) {
        if (u.scheme != "http" && u.scheme != "https") return
        val app = Links.appFor(this, u)
        if (app != null) {
            startActivity(Links.appIntent(this, app.slot, u.toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            Links.openInBrowser(this, u)
        }
    }
}
