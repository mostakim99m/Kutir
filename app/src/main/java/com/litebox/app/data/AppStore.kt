package com.litebox.app.data

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray

class AppStore private constructor(context: Context) {

    private val prefs = context.getSharedPreferences("litebox", Context.MODE_PRIVATE)
    val apps = mutableStateListOf<LiteApp>()

    init {
        load()
    }

    private fun load() {
        runCatching {
            val arr = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
            for (i in 0 until arr.length()) apps.add(LiteApp.fromJson(arr.getJSONObject(i)))
        }
    }

    private fun save() {
        val arr = JSONArray()
        apps.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    fun get(id: String): LiteApp? = apps.firstOrNull { it.id == id }

    fun upsert(app: LiteApp) {
        val i = apps.indexOfFirst { it.id == app.id }
        if (i >= 0) apps[i] = app else apps.add(app)
        save()
    }

    fun delete(id: String) {
        apps.removeAll { it.id == id }
        save()
    }

    companion object {
        private const val KEY = "apps"

        @Volatile
        private var instance: AppStore? = null

        fun get(context: Context): AppStore =
            instance ?: synchronized(this) {
                instance ?: AppStore(context.applicationContext).also { instance = it }
            }
    }
}
