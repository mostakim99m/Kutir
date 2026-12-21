package com.kutir.app

import android.app.Application
import com.google.android.material.color.DynamicColors

/** Material You: on Android 12+ the app takes its colours from the wallpaper. */
class KutirApp : Application() {
    override fun onCreate() {
        super.onCreate()
        DynamicColors.applyToActivitiesIfAvailable(this)
    }
}
