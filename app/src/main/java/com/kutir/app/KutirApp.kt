package com.kutir.app

import android.app.Application
import com.google.android.material.color.DynamicColors

/** Material You: on Android 12+ the app takes its colours from the wallpaper. */
class KutirApp : Application() {
    companion object {
        fun applyTheme(t: Int) = androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(when (t) {
            1 -> androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO
            2 -> androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
            else -> androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        })
    }

    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
        val s = Store.settings(this)
        applyTheme(s.theme)
        // Kutir 2.4 makes EasyList a default list: add it once to existing installs and fetch it.
        if (s.listsVersion < 1) {
            val urls = (listOf(EASYLIST_URL) + s.listUrl.lines().map { it.trim() }.filter { it.startsWith("http") }).distinct()
            Store.saveSettings(this, s.copy(listUrl = urls.joinToString("\n"), listsVersion = 1))
            AdBlock.listFile(this).setLastModified(0)
        }
    }
}
