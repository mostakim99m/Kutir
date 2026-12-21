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
        applyTheme(Store.settings(this).theme)
    }
}
